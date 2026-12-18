package app.kodopocket.reminders

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.kodopocket.AppLocale
import app.kodopocket.R
import app.kodopocket.domain.Alert
import app.kodopocket.domain.Card
import app.kodopocket.ui.common.formatDate
import app.kodopocket.util.Shortcuts

/**
 * Expiry notifications (SPEC §11.2): only the card's name and date, never a number. One per card: a
 * newer one takes the place of the last. A tap opens the card, with the fingerprint if it is locked.
 */
class ReminderNotifications(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    /** False when the phone does not let the app show them (permission or the app's switch). */
    val allowed: Boolean
        get() = manager.areNotificationsEnabled() && (
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            )

    /** The channel, named in the app's language; again after a language change. */
    fun createChannel() {
        val resources = AppLocale.localized(context).resources
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(resources.getString(R.string.channel_expiry))
                .setDescription(resources.getString(R.string.channel_expiry_hint))
                .build(),
        )
    }

    fun show(alert: Alert, card: Card) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val localized = AppLocale.localized(context)
        val resources = localized.resources
        val date = formatDate(alert.expiry, resources.configuration.locales[0])
        val title = alert.reminder?.let {
            resources.getString(R.string.notify_expires_in, card.title, ReminderTexts.count(resources, it, after = true))
        } ?: resources.getString(R.string.notify_expired, card.title)
        val text = resources.getString(if (alert.reminder != null) R.string.notify_valid_until else R.string.notify_last_day, date)
        val tap = PendingIntent.getActivity(
            context,
            card.id.hashCode(),
            Shortcuts.intent(context, card.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(tap)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setWhen(alert.at.toEpochMilli())
            .setShowWhen(true)
        // A locked card's name stays off the lock screen.
        if (card.locked) {
            builder.setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(
                NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(resources.getString(R.string.notify_public))
                    .build(),
            )
        }
        runCatching { manager.notify(card.id, ID, builder.build()) }
    }

    fun cancel(cardId: String) = manager.cancel(cardId, ID)

    private companion object {
        const val CHANNEL = "expiry"
        const val ID = 1
    }
}
