package app.kodopocket.data

import app.kodopocket.data.db.CardEntity
import app.kodopocket.data.db.CardImageEntity
import app.kodopocket.data.db.CardRow
import app.kodopocket.data.db.DeletedCard
import app.kodopocket.data.db.KodoDatabase
import app.kodopocket.domain.Card
import app.kodopocket.domain.CardKind
import app.kodopocket.domain.CodeFormat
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

    /** The card's picture file (Phase 4: one, the front), or null. */
    suspend fun pictureFile(id: String): File? {
        val image = dao.images(id).firstOrNull() ?: return null
        return withContext(Dispatchers.IO) { runCatching { images.file(image.fileName) }.getOrNull()?.takeIf { it.isFile } }
    }

    /** The card was opened at the till: counts for the "most used" order (SPEC §9). */
    suspend fun markUsed(id: String) = dao.markUsed(id, clock())

    /**
     * Saves a new or changed card. A new card goes to the end of the manual order; both get
     * [Card.updatedAt] set to now, which decides between two versions when importing (SPEC §14.3).
     */
    suspend fun save(card: Card, picture: PictureChange = PictureChange.Keep): Card {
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
        val old = if (picture == PictureChange.Keep) emptyList() else dao.images(card.id)
        val stored = (picture as? PictureChange.Set)?.let { withContext(Dispatchers.IO) { images.adopt(it.waitingName) } }
        val rows = when (picture) {
            PictureChange.Keep -> null
            PictureChange.Remove -> emptyList()
            is PictureChange.Set -> listOf(
                CardImageEntity(
                    id = UUID.randomUUID().toString(),
                    cardId = card.id,
                    side = "FRONT",
                    position = 0,
                    fileName = stored!!.fileName,
                    width = stored.width,
                    height = stored.height,
                ),
            )
        }
        try {
            dao.save(saved.toEntity(), rows)
        } catch (e: Exception) {
            stored?.let { withContext(Dispatchers.IO) { images.delete(listOf(it.fileName)) } }
            throw e
        }
        withContext(Dispatchers.IO) { images.delete(old.map { it.fileName }) }
        return saved.copy(hasPicture = rows?.isNotEmpty() ?: saved.hasPicture)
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

/** What saving a card does to its picture. */
sealed interface PictureChange {
    data object Keep : PictureChange

    /** The picture waiting in ImageStore under [waitingName] becomes the card's picture. */
    data class Set(val waitingName: String) : PictureChange
    data object Remove : PictureChange
}

internal fun CardRow.toCard() = card.toCard().copy(hasPicture = pictures > 0)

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
