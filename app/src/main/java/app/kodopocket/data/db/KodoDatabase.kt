package app.kodopocket.data.db

import androidx.room.Dao
import androidx.room.Database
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

/** A deleted card with everything that hung on it, kept for "Undo" (SPEC §8). */
data class DeletedCard(
    val card: CardEntity,
    val images: List<CardImageEntity>,
    val reminders: List<CardReminderEntity>,
    val calendarEvents: List<CalendarEventEntity>,
)

@Dao
interface CardDao {
    @Query("SELECT * FROM cards")
    fun observeAll(): Flow<List<CardEntity>>

    @Query("SELECT * FROM cards WHERE id = :id")
    suspend fun get(id: String): CardEntity?

    @Query("SELECT * FROM cards WHERE id = :id")
    fun observe(id: String): Flow<CardEntity?>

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

    @Insert
    suspend fun insertImages(images: List<CardImageEntity>)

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
