package app.kodopocket.data

import app.kodopocket.data.db.CardEntity
import app.kodopocket.data.db.CardImageEntity
import app.kodopocket.data.db.CardRow
import app.kodopocket.data.db.DeletedCard
import app.kodopocket.data.db.KodoDatabase
import app.kodopocket.domain.Card
import app.kodopocket.domain.CardKind
import app.kodopocket.domain.CodeFormat
import app.kodopocket.domain.PictureSide
import app.kodopocket.domain.RemindersMode
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Cards in the database (SPEC §15). */
class CardRepository(
    database: KodoDatabase,
    private val images: ImageStore,
    /** For removing files once "Undo" is over, which must not wait for the home screen. */
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao = database.cards()

    val cards: Flow<List<Card>> = dao.observeAll().map { rows -> rows.map { it.toCard() } }

    private val deletions = Channel<DeletedCard>(Channel.BUFFERED)

    /**
     * Cards just deleted, for the home screen's "Undo" (SPEC §8). Delivered once, also when the card
     * was deleted on another screen; the home screen answers with [restore] or [finishDelete].
     */
    val deleted: Flow<DeletedCard> = deletions.receiveAsFlow()

    suspend fun get(id: String): Card? = dao.getRow(id)?.toCard()

    /** The card as it changes; null once it is deleted. */
    fun observe(id: String): Flow<Card?> = dao.observe(id).map { it?.toCard() }

    /** The card's pictures in order: front and back, or a passport's pages. */
    suspend fun pictures(id: String): List<CardPicture> = dao.images(id).map {
        CardPicture(PictureSide.fromName(it.side), it.fileName, it.width, it.height)
    }

    /** The file of a stored picture, or null when it is missing. Blocking. */
    fun pictureFile(fileName: String): File? = runCatching { images.file(fileName) }.getOrNull()?.takeIf { it.isFile }

    /** The front picture's file (the one a card kept as a picture shows at the till), or null. */
    suspend fun frontPicture(id: String): File? {
        val list = dao.images(id)
        val front = list.firstOrNull { it.side == PictureSide.FRONT.name } ?: list.firstOrNull() ?: return null
        return withContext(Dispatchers.IO) { pictureFile(front.fileName) }
    }

    /** The card was opened at the till: counts for the "most used" order (SPEC §9). */
    suspend fun markUsed(id: String) = dao.markUsed(id, clock())

    /**
     * Saves a new or changed card. A new card goes to the end of the manual order; both get
     * [Card.updatedAt] set to now, which decides between two versions when importing (SPEC §14.3).
     * [pictures], unless null, become the card's pictures: waiting ones move in, stored ones that
     * are left out are deleted, all with the card in one transaction.
     */
    suspend fun save(card: Card, pictures: List<PictureSlot>? = null): Card {
        val now = clock()
        val existing = dao.get(card.id)
        val saved = if (existing == null) {
            card.copy(sortIndex = dao.maxSortIndex() + 1, createdAt = now, updatedAt = now)
        } else {
            card.copy(
                sortIndex = existing.sortIndex,
                useCount = existing.useCount,
                lastUsedAt = existing.lastUsedAt,
                createdAt = existing.createdAt,
                updatedAt = now,
            )
        }
        if (pictures == null) {
            dao.upsert(saved.toEntity())
            return saved
        }
        val old = dao.images(card.id)
        val oldByName = old.associateBy { it.fileName }
        val adopted = mutableListOf<String>()
        val rows = try {
            withContext(Dispatchers.IO) {
                pictures.mapIndexedNotNull { position, slot ->
                    val image = if (slot.waiting) {
                        images.adopt(slot.name).also { adopted += it.fileName }
                    } else {
                        // Only the card's own pictures can stay; anything else is not its to keep.
                        oldByName[slot.name]?.let { StoredImage(it.fileName, it.width, it.height) } ?: return@mapIndexedNotNull null
                    }
                    CardImageEntity(UUID.randomUUID().toString(), card.id, slot.side.name, position, image.fileName, image.width, image.height)
                }
            }.also { dao.save(saved.toEntity(), it) }
        } catch (e: Exception) {
            withContext(Dispatchers.IO) { images.delete(adopted) }
            throw e
        }
        val kept = rows.map { it.fileName }.toSet()
        withContext(Dispatchers.IO) { images.delete(old.map { it.fileName }.filter { it !in kept }) }
        return saved.copy(pictures = rows.size)
    }

    suspend fun setFavorite(id: String, favorite: Boolean) = dao.setFavorite(id, favorite, clock())

    /** The manual order, first to last (SPEC §9). */
    suspend fun reorder(ids: List<String>) = dao.reorder(ids)

    /** Deletes the card and offers "Undo" on the home screen. */
    suspend fun delete(id: String) {
        dao.deleteAndKeep(id)?.let { deletions.send(it) }
    }

    suspend fun restore(deleted: DeletedCard) = dao.restore(deleted)

    /**
     * The undo time is over: the card's pictures go too (alarms in Phase 6). Shortcuts follow the
     * list on their own (`SyncShortcuts`), so "Undo" brings a pinned one back.
     */
    fun finishDelete(deleted: DeletedCard) {
        if (deleted.images.isEmpty()) return
        scope.launch(Dispatchers.IO) { images.delete(deleted.images.map { it.fileName }) }
    }

    /** At start: pictures that no card has any more, and waiting ones left behind (ImageStore.sweep). */
    suspend fun sweepPictures() {
        val kept = dao.imageFiles().toSet()
        withContext(Dispatchers.IO) { images.sweep(kept) }
    }
}

/** A stored picture of a card: a side, or a passport page. */
data class CardPicture(val side: PictureSide, val fileName: String, val width: Int, val height: Int)

/**
 * A picture as the form saves it: one of the card's stored pictures, or one [waiting] in the
 * ImageStore that becomes the card's own. The list's order is the pictures' order.
 */
data class PictureSlot(val side: PictureSide, val name: String, val waiting: Boolean)

internal fun CardRow.toCard() = card.toCard().copy(pictures = pictures)

internal fun CardEntity.toCard() = Card(
    id = id,
    kind = CardKind.fromName(kind),
    title = title,
    color = color,
    codeFormat = CodeFormat.fromName(codeFormat),
    codeValue = codeValue,
    displayNumber = displayNumber,
    holderName = holderName,
    documentNumber = documentNumber,
    securityCode = securityCode,
    issuer = issuer,
    expiryDate = expiryDate?.let(LocalDate::parse),
    expiryTime = expiryTime?.let(LocalTime::parse),
    remindersMode = RemindersMode.fromName(remindersMode),
    note = note,
    favorite = favorite,
    locked = locked,
    sortIndex = sortIndex,
    useCount = useCount,
    lastUsedAt = lastUsedAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

internal fun Card.toEntity() = CardEntity(
    id = id,
    kind = kind.name,
    title = title,
    color = color,
    codeFormat = codeFormat?.name,
    codeValue = codeValue,
    displayNumber = displayNumber,
    holderName = holderName,
    documentNumber = documentNumber,
    securityCode = securityCode,
    issuer = issuer,
    expiryDate = expiryDate?.toString(),
    expiryTime = expiryTime?.toString(),
    remindersMode = remindersMode.name,
    note = note,
    favorite = favorite,
    // A bank card is always locked (SPEC §5).
    locked = locked || kind == CardKind.BANK_CARD,
    sortIndex = sortIndex,
    useCount = useCount,
    lastUsedAt = lastUsedAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
)
