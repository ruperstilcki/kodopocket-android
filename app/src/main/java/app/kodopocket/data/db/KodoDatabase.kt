package app.kodopocket.data.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * One card or document (SPEC §15). Enums and dates are stored as text (enum names, ISO dates), the
 * same as in backups, so the database is readable and stable when enums gain values.
 */
@Entity(tableName = "cards")
data class CardEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val title: String,
    val color: Int,
    val codeFormat: String?,
    val codeValue: String?,
    val displayNumber: String?,
    val holderName: String?,
    val documentNumber: String?,
    val securityCode: String?,
    val issuer: String?,
    val expiryDate: String?,
    val expiryTime: String?,
    val remindersMode: String,
    val note: String?,
    val favorite: Boolean,
    val locked: Boolean,
    val sortIndex: Int,
    val useCount: Int,
    val lastUsedAt: Long?,
    val createdAt: Long,
    val updatedAt: Long,
)

/** A picture of a card side or a passport page, in files/images/ (Phase 5). */
@Entity(
    tableName = "card_images",
    foreignKeys = [ForeignKey(CardEntity::class, ["id"], ["cardId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("cardId")],
)
data class CardImageEntity(
    @PrimaryKey val id: String,
    val cardId: String,
    /** FRONT, BACK or PAGE. */
    val side: String,
    val position: Int,
    val fileName: String,
    val width: Int,
    val height: Int,
)

/** One of a card's own reminders, used when its remindersMode is CUSTOM (Phase 6). */
@Entity(
    tableName = "card_reminders",
    primaryKeys = ["cardId", "amount", "unit"],
    foreignKeys = [ForeignKey(CardEntity::class, ["id"], ["cardId"], onDelete = ForeignKey.CASCADE)],
)
data class CardReminderEntity(
    val cardId: String,
    val amount: Int,
    /** HOURS, DAYS, WEEKS or MONTHS. */
    val unit: String,
)

/** An event the app made in the phone's calendar for a card (Phase 6). */
@Entity(
    tableName = "calendar_events",
    primaryKeys = ["cardId", "eventId"],
    foreignKeys = [ForeignKey(CardEntity::class, ["id"], ["cardId"], onDelete = ForeignKey.CASCADE)],
)
data class CalendarEventEntity(
    val cardId: String,
    val calendarId: Long,
    val eventId: Long,
    /** EXPIRY or EARLY_REMINDER. */
    val role: String,
)

/** The number of pictures of each card, as the column `pictures`. */
private const val PICTURES = "(SELECT COUNT(*) FROM card_images WHERE card_images.cardId = cards.id) AS pictures"

/** A deleted card with everything that hung on it, kept for "Undo" (SPEC §8). */
data class DeletedCard(
    val card: CardEntity,
    val images: List<CardImageEntity>,
    val reminders: List<CardReminderEntity>,
    val calendarEvents: List<CalendarEventEntity>,
    /** Its calendar events go too once "Undo" is over (SPEC §11.4); asked when deleting. */
    val removeEvents: Boolean = false,
)

/** A card as an import writes it, with its pictures and own reminders (SPEC §14.3). */
data class ImportRow(val card: CardEntity, val images: List<CardImageEntity>, val reminders: List<CardReminderEntity>)

/** A card and how many pictures it has, for the list and the till screen. */
data class CardRow(@Embedded val card: CardEntity, val pictures: Int)

@Dao
interface CardDao {
    @Query("SELECT cards.*, $PICTURES FROM cards")
    fun observeAll(): Flow<List<CardRow>>

    @Query("SELECT * FROM cards WHERE id = :id")
    suspend fun get(id: String): CardEntity?

    @Query("SELECT cards.*, $PICTURES FROM cards WHERE id = :id")
    suspend fun getRow(id: String): CardRow?

    @Query("SELECT cards.*, $PICTURES FROM cards WHERE id = :id")
    fun observe(id: String): Flow<CardRow?>

    /** One more use at the till (SPEC §6.3). Not an edit, so [CardEntity.updatedAt] stays. */
    @Query("UPDATE cards SET useCount = useCount + 1, lastUsedAt = :now WHERE id = :id")
    suspend fun markUsed(id: String, now: Long)

    @Upsert
    suspend fun upsert(card: CardEntity)

    @Query("SELECT COALESCE(MAX(sortIndex), -1) FROM cards")
    suspend fun maxSortIndex(): Int

    @Query("UPDATE cards SET favorite = :favorite, updatedAt = :now WHERE id = :id")
    suspend fun setFavorite(id: String, favorite: Boolean, now: Long)

    @Query("UPDATE cards SET sortIndex = :index WHERE id = :id")
    suspend fun setSortIndex(id: String, index: Int)

    /** The manual order (SPEC §9): [ids] from first to last. */
    @Transaction
    suspend fun reorder(ids: List<String>) {
        ids.forEachIndexed { index, id -> setSortIndex(id, index) }
    }

    @Query("SELECT * FROM card_images WHERE cardId = :cardId ORDER BY position")
    suspend fun images(cardId: String): List<CardImageEntity>

    @Query("SELECT * FROM card_reminders WHERE cardId = :cardId")
    suspend fun reminders(cardId: String): List<CardReminderEntity>

    @Query("SELECT * FROM calendar_events WHERE cardId = :cardId")
    suspend fun calendarEvents(cardId: String): List<CalendarEventEntity>

    /** Cards with an expiry date, for reminders. */
    @Query("SELECT * FROM cards WHERE expiryDate IS NOT NULL")
    suspend fun expiring(): List<CardEntity>

    @Query("SELECT * FROM card_reminders")
    suspend fun allReminders(): List<CardReminderEntity>

    /** Cards that have events in the calendar. */
    @Query("SELECT DISTINCT cardId FROM calendar_events")
    suspend fun cardsInCalendar(): List<String>

    @Query("SELECT DISTINCT cardId FROM calendar_events")
    fun observeCardsInCalendar(): Flow<List<String>>

    @Query("SELECT COUNT(*) > 0 FROM calendar_events WHERE cardId = :cardId")
    fun observeInCalendar(cardId: String): Flow<Boolean>

    @Query("SELECT * FROM card_reminders WHERE cardId = :cardId")
    fun observeReminders(cardId: String): Flow<List<CardReminderEntity>>

    @Query("DELETE FROM card_reminders WHERE cardId = :cardId")
    suspend fun deleteReminders(cardId: String)

    @Query("DELETE FROM calendar_events WHERE cardId = :cardId")
    suspend fun deleteCalendarEvents(cardId: String)

    @Query("DELETE FROM calendar_events WHERE cardId = :cardId AND eventId IN (:eventIds)")
    suspend fun deleteCalendarEvents(cardId: String, eventIds: List<Long>)

    @Query("SELECT * FROM calendar_events")
    suspend fun allCalendarEvents(): List<CalendarEventEntity>

    // Backup (SPEC §14)

    @Query("SELECT * FROM cards ORDER BY sortIndex")
    suspend fun allCards(): List<CardEntity>

    @Query("SELECT * FROM card_images ORDER BY cardId, position")
    suspend fun allImages(): List<CardImageEntity>

    @Query("DELETE FROM cards WHERE id IN (:ids)")
    suspend fun deleteCards(ids: List<String>)

    /** An import, all or nothing: [removed] cards go (with all that hangs on them), [rows] are written. */
    @Transaction
    suspend fun applyImport(removed: List<String>, rows: List<ImportRow>) {
        removed.chunked(500).forEach { deleteCards(it) }
        rows.forEach { row ->
            upsert(row.card)
            deleteImages(row.card.id)
            insertImages(row.images)
            deleteReminders(row.card.id)
            insertReminders(row.reminders)
        }
    }

    /** The card's reminder settings and own list, together. */
    @Transaction
    suspend fun saveReminders(card: CardEntity, reminders: List<CardReminderEntity>) {
        upsert(card)
        deleteReminders(card.id)
        insertReminders(reminders)
    }

    /** The card's calendar events, in place of the old ones. */
    @Transaction
    suspend fun replaceCalendarEvents(cardId: String, events: List<CalendarEventEntity>) {
        deleteCalendarEvents(cardId)
        insertCalendarEvents(events)
    }

    @Insert
    suspend fun insertImages(images: List<CardImageEntity>)

    @Query("DELETE FROM card_images WHERE cardId = :cardId")
    suspend fun deleteImages(cardId: String)

    @Query("SELECT fileName FROM card_images")
    suspend fun imageFiles(): List<String>

    /** Saves the card and, unless [images] is null, puts these pictures in place of its old ones. */
    @Transaction
    suspend fun save(card: CardEntity, images: List<CardImageEntity>?) {
        upsert(card)
        if (images != null) {
            deleteImages(card.id)
            insertImages(images)
        }
    }

    @Insert
    suspend fun insertReminders(reminders: List<CardReminderEntity>)

    @Insert
    suspend fun insertCalendarEvents(events: List<CalendarEventEntity>)

    @Query("DELETE FROM cards WHERE id = :id")
    suspend fun delete(id: String): Int

    /** Deletes the card (its images, reminders and events go with it) and returns what was there. */
    @Transaction
    suspend fun deleteAndKeep(id: String): DeletedCard? {
        val card = get(id) ?: return null
        val deleted = DeletedCard(card, images(id), reminders(id), calendarEvents(id))
        delete(id)
        return deleted
    }

    /** Puts a deleted card back, all or nothing. */
    @Transaction
    suspend fun restore(deleted: DeletedCard) {
        upsert(deleted.card)
        insertImages(deleted.images)
        insertReminders(deleted.reminders)
        insertCalendarEvents(deleted.calendarEvents)
    }
}

@Database(
    entities = [CardEntity::class, CardImageEntity::class, CardReminderEntity::class, CalendarEventEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class KodoDatabase : RoomDatabase() {
    abstract fun cards(): CardDao

    companion object {
        /** In `databases/`, which Auto Backup includes (SPEC §14.1). */
        const val FILE = "kodopocket.db"
    }
}
