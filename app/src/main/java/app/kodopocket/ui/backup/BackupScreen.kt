package app.kodopocket.ui.backup

import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.kodopocket.R
import app.kodopocket.backup.AutoBackupLog
import app.kodopocket.backup.Backups
import app.kodopocket.security.AppLock
import app.kodopocket.ui.common.appContainer
import app.kodopocket.ui.common.authenticate
import app.kodopocket.ui.common.formatMoment
import app.kodopocket.ui.common.formatSize
import app.kodopocket.ui.common.readingWidth
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/**
 * Backup (SPEC §14): export to a file of the user's choice, with an optional password, how much
 * Android's Auto Backup takes, and import. As on the approved design.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupScreen(onBack: () -> Unit, onImport: (Uri) -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current as? FragmentActivity
    val container = appContainer()
    val backups = container.backups
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var exportScope by rememberSaveable { mutableStateOf(Backups.Scope.ALL) }
    // Not saveable: a password is not written into the saved state.
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var sizes by remember { mutableStateOf<Backups.ExportSizes?>(null) }
    var autoBytes by remember { mutableLongStateOf(-1L) }
    var log by remember { mutableStateOf<AutoBackupLog.Entry?>(null) }
    val secure = remember { AppLock.phoneIsSecure(context) }

    // Again on return: cards may have changed, a backup may have run.
    LifecycleResumeEffect(Unit) {
        val job = scope.launch {
            sizes = backups.exportSizes()
            autoBytes = backups.autoBackupBytes()
            log = backups.autoBackupLog()
        }
        onPauseOrDispose { job.cancel() }
    }

    val locale = LocalConfiguration.current.locales[0]
    val savedText = stringResource(R.string.export_done)
    val failedText = stringResource(R.string.export_failed)
    val createFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(JSON)) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        exporting = true
        val secret = password.takeIf { it.isNotEmpty() }?.toCharArray()
        // The file is finished even if the screen is left meanwhile.
        val work = container.applicationScope.async { backups.export(uri, exportScope, secret) }
        scope.launch {
            val message = runCatching { work.await() }.fold(
                onSuccess = { bytes ->
                    val name = backups.fileInfo(uri).name ?: backups.fileName()
                    savedText.format(name, formatSize(bytes, locale))
                },
                onFailure = { failedText },
            )
            exporting = false
            password = ""
            again = ""
            snackbar.showSnackbar(message)
        }
    }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImport(uri)
    }

    val chosen = sizes?.let { if (exportScope == Backups.Scope.ALL) it.all else it.cards }
    val unlockTitle = stringResource(R.string.unlock_title)
    val unlockSubtitle = stringResource(R.string.export_unlock)
    val save = {
        val name = backups.fileName()
        val needsUnlock = (chosen?.locked ?: 0) > 0 && secure && !container.lock.unlocked.value
        if (needsUnlock && activity != null) {
            authenticate(activity, unlockTitle, unlockSubtitle, onSuccess = {
                container.lock.unlock()
                createFile.launch(name)
            }, onError = {})
        } else {
            createFile.launch(name)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.backup_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .readingWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Label(stringResource(R.string.export_what))
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val cards = sizes?.cards
                val all = sizes?.all
                ScopeOption(
                    selected = exportScope == Backups.Scope.CARDS,
                    title = stringResource(R.string.export_cards),
                    detail = cards?.let {
                        stringResource(R.string.export_cards_sub, pluralStringResource(R.plurals.backup_cards, it.items, it.items), formatSize(it.bytes))
                    },
                    onClick = { exportScope = Backups.Scope.CARDS },
                )
                ScopeOption(
                    selected = exportScope == Backups.Scope.ALL,
                    title = stringResource(R.string.export_all),
                    detail = all?.let {
                        stringResource(R.string.export_all_sub, pluralStringResource(R.plurals.backup_items, it.items, it.items), formatSize(it.bytes))
                    },
                    onClick = { exportScope = Backups.Scope.ALL },
                )
            }

            Spacer(Modifier.height(2.dp))
            val toggle = @Composable {
                IconButton(onClick = { shown = !shown }) {
                    Icon(
                        if (shown) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = stringResource(if (shown) R.string.password_hide else R.string.password_show),
                    )
                }
            }
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text(stringResource(R.string.export_password)) },
                placeholder = { Text(stringResource(R.string.export_password_none)) },
                singleLine = true,
                visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                trailingIcon = toggle,
                enabled = !exporting,
                modifier = Modifier.fillMaxWidth(),
            )
            val mismatch = password.isNotEmpty() && again != password
            if (password.isNotEmpty()) {
                OutlinedTextField(
                    value = again,
                    onValueChange = { again = it },
                    label = { Text(stringResource(R.string.export_password_again)) },
                    singleLine = true,
                    visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    isError = mismatch && again.isNotEmpty(),
                    supportingText = if (mismatch && again.isNotEmpty()) {
                        { Text(stringResource(R.string.export_password_mismatch)) }
                    } else {
                        null
                    },
                    enabled = !exporting,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            val sensitive = chosen != null && (chosen.documents > 0 || chosen.locked > 0)
            PasswordNote(encrypted = password.isNotEmpty(), sensitive = sensitive)

            Button(
                onClick = save,
                enabled = !exporting && !mismatch && (chosen?.items ?: 0) > 0,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                if (exporting) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.export_saving), fontWeight = FontWeight.Bold)
                } else {
                    Text(stringResource(R.string.export_save), fontWeight = FontWeight.Bold)
                }
            }
            Text(
                stringResource(R.string.export_where, backups.fileName()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(4.dp))
            AutoBackupCard(bytes = autoBytes, log = log, secure = secure)

            OutlinedButton(
                onClick = { pickFile.launch(arrayOf(JSON, "application/octet-stream", "text/*")) },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Icon(Icons.Outlined.Description, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.import_from_file), fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

private const val JSON = "application/json"

@Composable
private fun Label(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
    )
}

@Composable
private fun ScopeOption(selected: Boolean, title: String, detail: String?, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = if (selected) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = selected, onClick = null)
            Spacer(Modifier.width(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                if (detail != null) {
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Green with a password, yellow without one when documents or locked cards go out, plain otherwise. */
@Composable
private fun PasswordNote(encrypted: Boolean, sensitive: Boolean) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val (container, border, content) = when {
        encrypted -> Triple(
            MaterialTheme.colorScheme.primaryContainer,
            if (dark) Color(0xFF2B5C51) else Color(0xFFB5D9CF),
            MaterialTheme.colorScheme.onPrimaryContainer,
        )
        sensitive -> if (dark) {
            Triple(Color(0xFF3A3013), Color(0xFF6B5520), Color(0xFFF2D58A))
        } else {
            Triple(Color(0xFFFFF6DB), Color(0xFFF2D58A), Color(0xFF5C4300))
        }
        else -> Triple(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.colorScheme.onSurface)
    }
    val (title, text) = when {
        encrypted -> R.string.export_note_encrypted_title to R.string.export_note_encrypted
        sensitive -> R.string.export_note_recommended_title to R.string.export_note_recommended
        else -> R.string.export_note_optional_title to R.string.export_note_optional
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = container,
        contentColor = content,
        border = BorderStroke(1.dp, border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Outlined.Shield, contentDescription = null, modifier = Modifier.size(20.dp))
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(stringResource(text), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** How much Auto Backup takes of Google's limit, and when it last ran (SPEC §14.1). */
@Composable
private fun AutoBackupCard(bytes: Long, log: AutoBackupLog.Entry?, secure: Boolean) {
    val quota = log?.quota ?: Backups.AUTO_BACKUP_QUOTA
    val failed = log?.failed == true
    val ranAt = log?.ranAt
    val warning = MaterialTheme.colorScheme.error
    val (status, statusColor) = when {
        !secure -> stringResource(R.string.auto_backup_off) to MaterialTheme.colorScheme.onSurfaceVariant
        failed -> stringResource(R.string.auto_backup_failed) to warning
        ranAt != null -> stringResource(R.string.auto_backup_working) to MaterialTheme.colorScheme.primary
        else -> null to Color.Unspecified
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.auto_backup), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                if (status != null) Text(status, style = MaterialTheme.typography.titleSmall, color = statusColor)
            }
            if (bytes >= 0) {
                val used = formatSize(bytes)
                val limit = formatSize(quota)
                val fraction = (bytes.toFloat() / quota).coerceIn(0f, 1f)
                val near = bytes >= Backups.AUTO_BACKUP_WARNING * quota / Backups.AUTO_BACKUP_QUOTA
                val usedLabel = stringResource(R.string.auto_backup_used, used, limit)
                Box(Modifier.fillMaxWidth()) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        color = if (near) warning else MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        strokeCap = StrokeCap.Round,
                        drawStopIndicator = {},
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .semantics { contentDescription = usedLabel },
                    )
                }
                val last = ranAt?.let {
                    stringResource(R.string.auto_backup_last, formatMoment(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())))
                } ?: stringResource(R.string.auto_backup_never)
                Text(
                    stringResource(R.string.auto_backup_size, used, limit) + " · " + last,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val note = when {
                    !secure -> stringResource(R.string.auto_backup_no_lock)
                    failed -> stringResource(R.string.auto_backup_over, limit)
                    near -> stringResource(R.string.auto_backup_near, limit)
                    ranAt == null -> stringResource(R.string.auto_backup_hint)
                    else -> null
                }
                if (note != null) {
                    Text(
                        note,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (failed || near) warning else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
