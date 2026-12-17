package app.kodopocket.data

import app.kodopocket.data.db.CardEntity
import app.kodopocket.data.db.DeletedCard
import app.kodopocket.data.db.KodoDatabase
import app.kodopocket.domain.Card
import app.kodopocket.domain.CardKind
import app.kodopocket.domain.CodeFormat
import app.kodopocket.domain.RemindersMode
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import java.time.LocalDate
import java.time.LocalTime

/** Cards in the database (SPEC §15). */
class CardRepository(
    database: KodoDatabase,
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

    suspend fun get(id: String): Card? = dao.get(id)?.toCard()

    /** The card as it changes; null once it is deleted. */
    fun observe(id: String): Flow<Card?> = dao.observe(id).map { it?.toCard() }

    /** The card was opened at the till: counts for the "most used" order (SPEC §9). */
    suspend fun markUsed(id: String) = dao.markUsed(id, clock())

    /**
     * Saves a new or changed card. A new card goes to the end of the manual order; both get
     * [Card.updatedAt] set to now, which decides between two versions when importing (SPEC §14.3).
     */
    suspend fun save(card: Card): Card {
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
        dao.upsert(saved.toEntity())
        return saved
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
     * The undo time is over. Nothing outside the database belongs to a card yet; image files
     * (Phase 5) and alarms (Phase 6) will be removed here. Shortcuts follow the list on their own
     * (`SyncShortcuts`), so "Undo" brings a pinned one back.
     */
    @Suppress("UNUSED_PARAMETER")
    fun finishDelete(deleted: DeletedCard) = Unit
}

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
