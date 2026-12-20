package app.kodopocket.backup

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import app.kodopocket.BuildConfig
import app.kodopocket.data.ImageStore
import app.kodopocket.data.Settings
import app.kodopocket.data.db.CardImageEntity
import app.kodopocket.data.db.CardReminderEntity
import app.kodopocket.data.db.ImportRow
import app.kodopocket.data.db.KodoDatabase
import app.kodopocket.data.toCard
import app.kodopocket.data.toEntity
import app.kodopocket.data.toReminders
import app.kodopocket.domain.Card
import app.kodopocket.domain.PictureSide
import app.kodopocket.reminders.ExpiryReminders
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDate
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Export and import (SPEC §14.2, §14.3) and what the settings show about Auto Backup (§14.1).
 * Files come and go through the system's file picker as `content:` addresses.
 */
class Backups(
    private val context: Context,
    database: KodoDatabase,
    private val images: ImageStore,
    private val settings: Settings,
    private val reminders: ExpiryReminders,
) {
    private val dao = database.cards()
    private val resolver get() = context.contentResolver
    private val importLock = Mutex()
    private val leftoversLock = Mutex()
    private var leftoversGone = false

    /** What goes out: cards only (loyalty and other cards, as under the "Cards" filter), or all. */
    enum class Scope { CARDS, ALL }

    /** How much a scope holds; [bytes] is about the size of the file. */
    data class ScopeSize(val items: Int, val documents: Int, val locked: Int, val bytes: Long)

    data class ExportSizes(val cards: ScopeSize, val all: ScopeSize)

    suspend fun exportSizes(): ExportSizes = withContext(Dispatchers.IO) {
        val cards = dao.allCards().map { it.toCard() }
        val pictureBytes = dao.allImages().groupBy { it.cardId }.mapValues { (_, list) ->
            list.sumOf { images.file(it.fileName).length() }
        }
        fun size(list: List<Card>) = ScopeSize(
            items = list.size,
            documents = list.count { it.kind.isDocument },
            locked = list.count { it.locked },
            // Base64 is a third larger; the rest of a card is under a kilobyte.
            bytes = list.sumOf { (pictureBytes[it.id] ?: 0L) * 4 / 3 + CARD_BYTES } + HEADER_BYTES,
        )
        ExportSizes(size(cards.filter { !it.kind.isDocument }), size(cards))
    }

    /** `KodoPocket-2026-12-18.json`, the name the file picker suggests. */
    fun fileName(): String = "KodoPocket-${LocalDate.now()}.json"

    /**
     * Writes the file the user picked. Returns its size. On failure the half-written file is
     * deleted, where the place it was saved allows it.
     */
    suspend fun export(uri: Uri, scope: Scope, password: CharArray?): Long = withContext(Dispatchers.IO) {
        val job = currentCoroutineContext()[Job]
        val all = dao.allCards().map { it.toCard() }.filter { scope == Scope.ALL || !it.kind.isDocument }
        val pictures = dao.allImages().groupBy { it.cardId }
        val own = dao.allReminders().groupBy { it.cardId }
        val inCalendar = dao.cardsInCalendar().toSet()
        val items = all.map { card ->
            val stored = pictures[card.id].orEmpty().filter { images.file(it.fileName).isFile }
            BackupCard(
                card = card.copy(pictures = stored.size),
                ownReminders = own[card.id].orEmpty().toReminders(),
                inCalendar = card.id in inCalendar,
                pictures = stored.map { BackupPicture(PictureSide.fromName(it.side), it.fileName, it.width, it.height) },
            )
        }
        val writer = BackupWriter(BuildConfig.VERSION_NAME, { name -> images.file(name).inputStream() })
        try {
            val raw = openOutput(uri)
            raw.use {
                val counting = CountingStream(BufferedOutputStream(it, BUFFER), job)
                writer.write(counting, settings.forBackup(), items, password)
                counting.flush()
                counting.count
            }
        } catch (e: Throwable) {
            runCatching { DocumentsContract.deleteDocument(resolver, uri) }
            throw e
        } finally {
            password?.fill(' ')
        }
    }

    /** "wt" empties a file that was there; a few places only know "w". */
    private fun openOutput(uri: Uri): OutputStream =
        runCatching { resolver.openOutputStream(uri, "wt") }.getOrNull()
            ?: resolver.openOutputStream(uri, "w")
            ?: throw FileNotFoundException(uri.toString())

    // Import

    /** The picked file's name and size. */
    data class FileInfo(val name: String?, val size: Long?)

    /**
     * The name as the place the file comes from says. The size is the file's own when it can be
     * opened: the place's own number can be stale (Downloads said under 1 KB for a 5 KB export
     * saved there through the file picker, which was empty when it was made).
     */
    suspend fun fileInfo(uri: Uri): FileInfo = withContext(Dispatchers.IO) {
        val listed = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                FileInfo(cursor.getString(0), if (cursor.isNull(1)) null else cursor.getLong(1))
            }
        }.getOrNull() ?: FileInfo(uri.lastPathSegment, null)
        val actual = runCatching { resolver.openFileDescriptor(uri, "r")?.use { it.statSize } }.getOrNull()?.takeIf { it > 0 }
        listed.copy(size = actual ?: listed.size)
    }

    /** Reads the start of the file: whether it is a backup, and whether it needs a password. */
    suspend fun header(uri: Uri): BackupHeader = withContext(Dispatchers.IO) {
        BackupReader({ open(uri, null) }).header()
    }

    /** A file read for import, its pictures waiting in the ImageStore until [apply] or [discard]. */
    class Staged internal constructor(val content: BackupContent, internal val pictures: Set<String>)

    /**
     * Reads the whole file and checks every card; pictures wait to be used. Throws [BackupProblem]
     * for a file that cannot be imported, [IOException] when it cannot be read.
     */
    suspend fun stage(uri: Uri, password: CharArray?): Staged = withContext(Dispatchers.IO) {
        dropLeftovers()
        val job = currentCoroutineContext()[Job]
        val sink = StagingSink()
        try {
            val content = BackupReader({ open(uri, job) }).read(password, sink)
            Staged(content, sink.kept())
        } catch (e: Throwable) {
            sink.discardAll()
            throw e
        } finally {
            password?.fill(' ')
        }
    }

    /**
     * Once a process, before its first import: pictures a process before it staged and never used
     * (it was closed in the middle of an import). Called at start too, so they do not wait.
     */
    suspend fun dropLeftovers() = leftoversLock.withLock {
        if (!leftoversGone) {
            withContext(Dispatchers.IO) { images.dropImports() }
            leftoversGone = true
        }
    }

    /** What [apply] would do now. */
    suspend fun plan(staged: Staged, mode: ImportMode): ImportPlan = withContext(Dispatchers.IO) {
        ImportPlanner.plan(phoneCards(), staged.content.cards, mode)
    }

    /** How many cards the phone has now. */
    suspend fun phoneCount(): Int = withContext(Dispatchers.IO) { dao.allCards().size }

    private suspend fun phoneCards() = dao.allCards().map { it.toCard() }.map { PhoneCard(it.id, it.kind, it.code, it.updatedAt) }

    /**
     * Imports, all or nothing (SPEC §14.3): new pictures move in, then the database changes in one
     * transaction, then the old pictures go. If anything fails before the database changed, the
     * phone stays as it was. Settings come from the file with "Replace all", or when the phone
     * had no cards (a new phone).
     */
    suspend fun apply(staged: Staged, mode: ImportMode): ImportPlan = withContext(Dispatchers.IO) {
        importLock.withLock {
            reminders.beforeChange()
            val phone = dao.allCards()
            val phoneById = phone.associateBy { it.id }
            val plan = ImportPlanner.plan(phone.map { it.toCard() }.map { PhoneCard(it.id, it.kind, it.code, it.updatedAt) }, staged.content.cards, mode)

            // Where each card goes in the manual order.
            val order = HashMap<String, Int>()
            if (mode == ImportMode.REPLACE) {
                (plan.added.map { it to it.card.id } + plan.updated.map { it.card to it.phoneId })
                    .sortedBy { it.first.card.sortIndex }
                    .forEachIndexed { i, (_, id) -> order[id] = i }
            } else {
                var next = (phone.maxOfOrNull { it.sortIndex } ?: -1) + 1
                plan.added.sortedBy { it.card.sortIndex }.forEach { order[it.card.id] = next++ }
                plan.updated.forEach { order[it.phoneId] = phoneById.getValue(it.phoneId).sortIndex }
            }

            val adopted = mutableListOf<String>()
            val rows = try {
                plan.added.map { row(it, it.card.id, order, null, mode, adopted) } +
                    plan.updated.map { row(it.card, it.phoneId, order, phoneById[it.phoneId]?.toCard(), mode, adopted) }
            } catch (e: Throwable) {
                images.delete(adopted)
                throw e
            }

            val touched = plan.updated.map { it.phoneId }.toSet() + plan.removed
            val oldPictures = dao.allImages().filter { it.cardId in touched }.map { it.fileName }
            val removedEvents = dao.allCalendarEvents().filter { it.cardId in plan.removed }
            try {
                dao.applyImport(plan.removed, rows)
            } catch (e: Throwable) {
                images.delete(adopted)
                throw e
            }

            images.delete(oldPictures)
            staged.pictures.forEach(images::dropWaiting)
            if (mode == ImportMode.REPLACE || phone.isEmpty()) settings.restore(staged.content.settings)
            val wanted = (plan.added.filter { it.inCalendar }.map { it.card.id } + plan.updated.filter { it.card.inCalendar }.map { it.phoneId })
            reminders.imported(changed = plan.updated.map { it.phoneId }, wanted = wanted, removed = plan.removed, removedEvents = removedEvents)
            plan
        }
    }

    private fun row(
        item: BackupCard,
        id: String,
        order: Map<String, Int>,
        phone: Card?,
        mode: ImportMode,
        adopted: MutableList<String>,
    ): ImportRow {
        val pictures = item.pictures.mapIndexed { position, picture ->
            val stored = images.adopt(picture.name)
            adopted += stored.fileName
            CardImageEntity(UUID.randomUUID().toString(), id, picture.side.name, position, stored.fileName, stored.width, stored.height)
        }
        var card = item.card.copy(id = id, sortIndex = order[id] ?: item.card.sortIndex)
        if (phone != null && mode == ImportMode.MERGE) {
            // Uses at the till are not edits: both phones' count.
            card = card.copy(
                useCount = maxOf(phone.useCount, card.useCount),
                lastUsedAt = listOfNotNull(phone.lastUsedAt, card.lastUsedAt).maxOrNull(),
                createdAt = minOf(phone.createdAt, card.createdAt),
            )
        }
        val own = item.ownReminders.map { CardReminderEntity(id, it.amount, it.unit.name) }
        return ImportRow(card.toEntity(), pictures, own)
    }

    /** Leaves an import: its waiting pictures go. */
    fun discard(staged: Staged) {
        staged.pictures.forEach(images::dropWaiting)
    }

    private fun open(uri: Uri, job: Job?): InputStream {
        val input = resolver.openInputStream(uri) ?: throw FileNotFoundException(uri.toString())
        return CancellableStream(BufferedInputStream(input, BUFFER), job)
    }

    /** Pictures of the file go to the ImageStore's waiting place, checked to be pictures. */
    private inner class StagingSink : PictureSink {
        private val stored = mutableSetOf<String>()
        private val discarded = mutableSetOf<String>()

        override fun store(data: InputStream): PictureSink.Stored? {
            val (name, file) = try {
                images.newImportFile()
            } catch (e: IOException) {
                throw PictureStorageException(e)
            }
            var ok = false
            try {
                val out = try {
                    file.outputStream()
                } catch (e: IOException) {
                    throw PictureStorageException(e)
                }
                out.use {
                    val buffer = ByteArray(BUFFER)
                    var total = 0L
                    while (true) {
                        val n = data.read(buffer)
                        if (n < 0) break
                        total += n
                        if (total > MAX_PICTURE_BYTES) return null
                        try {
                            it.write(buffer, 0, n)
                        } catch (e: IOException) {
                            throw PictureStorageException(e)
                        }
                    }
                }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, bounds)
                if (bounds.outWidth !in 1..MAX_PICTURE_SIDE || bounds.outHeight !in 1..MAX_PICTURE_SIDE) return null
                ok = true
                stored += name
                return PictureSink.Stored(name, bounds.outWidth, bounds.outHeight)
            } finally {
                if (!ok) file.delete()
            }
        }

        override fun discard(names: List<String>) {
            discarded += names
            names.forEach(images::dropWaiting)
        }

        fun kept(): Set<String> = stored - discarded

        fun discardAll() = stored.forEach(images::dropWaiting)
    }

    // Auto Backup (SPEC §14.1)

    /** About what Android's Auto Backup takes of the app: the database, pictures and settings. */
    suspend fun autoBackupBytes(): Long = withContext(Dispatchers.IO) {
        val databases = context.getDatabasePath(KodoDatabase.FILE).parentFile
        val files = context.filesDir
        val prefs = File(context.applicationInfo.dataDir, "shared_prefs")
        size(databases) { true } +
            size(files) { !it.startsWith(File(files, "tmp")) } +
            size(prefs) { it.name != "alarms.xml" }
    }

    private fun size(dir: File?, include: (File) -> Boolean): Long =
        dir?.walkTopDown()?.filter { it.isFile && include(it) }?.sumOf { it.length() } ?: 0L

    /** The last Auto Backup run, as the backup agent noted it. */
    suspend fun autoBackupLog(): AutoBackupLog.Entry = withContext(Dispatchers.IO) { AutoBackupLog.read(context) }

    /** Counts what is written, and stops when the export is cancelled. */
    private class CountingStream(out: OutputStream, private val job: Job?) : FilterOutputStream(out) {
        var count = 0L
            private set

        override fun write(b: Int) {
            out.write(b)
            count++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            if (job?.isActive == false) throw CancellationException()
            out.write(b, off, len)
            count += len
        }
    }

    /** Stops reading when the import is left. */
    private class CancellableStream(private val input: InputStream, private val job: Job?) : InputStream() {
        override fun read(): Int = input.read()

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (job?.isActive == false) throw CancellationException()
            return input.read(b, off, len)
        }

        override fun close() = input.close()
    }

    companion object {
        /** Google keeps this much of an app (SPEC §14.1); the agent may know the real figure. */
        const val AUTO_BACKUP_QUOTA = 25L * 1024 * 1024
        const val AUTO_BACKUP_WARNING = 20L * 1024 * 1024
        private const val BUFFER = 64 * 1024
        private const val CARD_BYTES = 900L
        private const val HEADER_BYTES = 600L

        /** The app keeps pictures at 2000 px; more than this is not one of its pictures. */
        private const val MAX_PICTURE_BYTES = 20L * 1024 * 1024
        private const val MAX_PICTURE_SIDE = 8000
    }
}
