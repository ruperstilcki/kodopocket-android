package app.kodopocket.backup

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.app.backup.FullBackupDataOutput
import android.content.Context
import android.os.Build
import android.os.ParcelFileDescriptor
import app.kodopocket.AppLocale
import java.io.File

/**
 * Android's Auto Backup (SPEC §14.1) with the files the backup rules name, as without an agent. The
 * agent only notes when a backup ran and whether it was over Google's limit, for the settings, and
 * after a restore puts the app's language back.
 * Android may run it with the app in a reduced mode, so it uses nothing of the app's container.
 */
class KodoBackupAgent : BackupAgent() {

    override fun onFullBackup(data: FullBackupDataOutput) {
        super.onFullBackup(data)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            AutoBackupLog.ran(this, data.quota)
            return
        }
        val flags = data.transportFlags
        // Moving to a new phone is not a backup, and without end-to-end encryption the backup rules
        // leave nothing in it (Android then turns the empty backup down).
        val transfer = flags and FLAG_DEVICE_TO_DEVICE_TRANSFER != 0
        val encrypted = flags and FLAG_CLIENT_SIDE_ENCRYPTION_ENABLED != 0
        if (!transfer && encrypted) AutoBackupLog.ran(this, data.quota)
    }

    override fun onRestoreFinished() {
        AppLocale.restored(this)
    }

    override fun onQuotaExceeded(backupDataBytes: Long, quotaBytes: Long) {
        AutoBackupLog.overQuota(this, backupDataBytes, quotaBytes)
    }

    // Key-value backup is not used (fullBackupOnly in the manifest).
    override fun onBackup(oldState: ParcelFileDescriptor?, data: BackupDataOutput?, newState: ParcelFileDescriptor?) = Unit

    override fun onRestore(data: BackupDataInput?, appVersionCode: Int, newState: ParcelFileDescriptor?) = Unit
}

/** When Auto Backup last ran, in a file of this phone's own that is never backed up. */
object AutoBackupLog {
    /** [ranAt] the last run; [overQuotaAt] when one was too large, with its size and the limit. */
    data class Entry(val ranAt: Long?, val quota: Long?, val overQuotaAt: Long?, val overQuotaBytes: Long?) {
        /** The last run did not save anything because the app was over the limit. */
        val failed: Boolean get() = overQuotaAt != null && (ranAt == null || overQuotaAt >= ranAt)
    }

    private const val FILE = "auto-backup"

    fun read(context: Context): Entry {
        val values = runCatching { file(context).readLines() }.getOrDefault(emptyList())
            .mapNotNull { line -> line.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1].toLongOrNull() } }
            .toMap()
        return Entry(values["ran"], values["quota"]?.takeIf { it > 0 }, values["over"], values["overBytes"])
    }

    @Synchronized
    fun ran(context: Context, quota: Long) {
        val old = read(context)
        write(context, old.copy(ranAt = System.currentTimeMillis(), quota = quota.takeIf { it > 0 } ?: old.quota))
    }

    @Synchronized
    fun overQuota(context: Context, bytes: Long, quota: Long) {
        val old = read(context)
        write(context, old.copy(overQuotaAt = System.currentTimeMillis(), overQuotaBytes = bytes, quota = quota.takeIf { it > 0 } ?: old.quota))
    }

    private fun write(context: Context, entry: Entry) {
        val text = listOfNotNull(
            entry.ranAt?.let { "ran=$it" },
            entry.quota?.let { "quota=$it" },
            entry.overQuotaAt?.let { "over=$it" },
            entry.overQuotaBytes?.let { "overBytes=$it" },
        ).joinToString("\n")
        runCatching { file(context).writeText(text) }
    }

    /** `no_backup/`, which Auto Backup never takes. */
    private fun file(context: Context) = File(context.noBackupFilesDir, FILE)
}
