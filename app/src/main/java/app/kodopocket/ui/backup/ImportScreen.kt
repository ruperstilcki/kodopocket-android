package app.kodopocket.ui.backup

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import app.kodopocket.R
import app.kodopocket.backup.BackupHeader
import app.kodopocket.backup.BackupProblem
import app.kodopocket.backup.Backups
import app.kodopocket.backup.ImportMode
import app.kodopocket.backup.ImportPlan
import app.kodopocket.backup.PictureStorageException
import app.kodopocket.backup.SkipReason
import app.kodopocket.backup.SkippedCard
import app.kodopocket.ui.common.appContainer
import app.kodopocket.ui.common.formatDate
import app.kodopocket.ui.common.formatSize
import app.kodopocket.ui.common.readingWidth
import app.kodopocket.ui.edit.codeErrorText
import java.io.IOException
import java.time.ZoneId
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

private enum class Trouble { NOT_BACKUP, NEWER, DAMAGED, UNREADABLE, NO_SPACE }

private sealed interface Step {
    data object Reading : Step
    data class Problem(val trouble: Trouble) : Step
    data class Password(val wrong: Boolean = false, val checking: Boolean = false) : Step
    data object Checking : Step
    data class Preview(val staged: Backups.Staged, val merge: ImportPlan, val phoneCards: Int) : Step
    data object Applying : Step
    data class Done(val mode: ImportMode, val plan: ImportPlan) : Step
    data object Failed : Step
}

private fun trouble(e: Throwable): Trouble = when (e) {
    is BackupProblem.NotBackup -> Trouble.NOT_BACKUP
    is BackupProblem.Newer -> Trouble.NEWER
    is BackupProblem.Damaged -> Trouble.DAMAGED
    is PictureStorageException -> Trouble.NO_SPACE
    else -> Trouble.UNREADABLE
}

/**
 * Import from a file (SPEC §14.3): the file is checked whole, with its password if it has one,
 * then shown — new, already there, left out — and merged or put in place of everything.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportScreen(uri: String, onBack: () -> Unit, onDone: () -> Unit) {
    val container = appContainer()
    val backups = container.backups
    val scope = rememberCoroutineScope()
    var fileUri by rememberSaveable { mutableStateOf(uri) }
    var step by remember { mutableStateOf<Step>(Step.Reading) }
    var info by remember { mutableStateOf<Backups.FileInfo?>(null) }
    var header by remember { mutableStateOf<BackupHeader?>(null) }
    var mode by rememberSaveable { mutableStateOf(ImportMode.MERGE) }
    var confirmReplace by remember { mutableStateOf(false) }

    // Pictures read from the file wait until they are used; leaving drops them.
    val staged = remember { arrayOfNulls<Backups.Staged>(1) }
    DisposableEffect(Unit) {
        onDispose { staged[0]?.let(backups::discard) }
    }

    fun stage(password: CharArray?) {
        step = if (password != null) Step.Password(checking = true) else Step.Checking
        scope.launch {
            step = try {
                val read = backups.stage(fileUri.toUri(), password)
                staged[0] = read
                Step.Preview(read, backups.plan(read, ImportMode.MERGE), backups.phoneCount())
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackupProblem.WrongPassword) {
                Step.Password(wrong = true)
            } catch (e: BackupProblem.PasswordNeeded) {
                Step.Password()
            } catch (e: IOException) {
                Step.Problem(trouble(e))
            } catch (e: SecurityException) {
                Step.Problem(Trouble.UNREADABLE)
            }
        }
    }

    LaunchedEffect(fileUri) {
        step = Step.Reading
        staged[0]?.let(backups::discard)
        staged[0] = null
        val address = fileUri.toUri()
        info = backups.fileInfo(address)
        val start = try {
            backups.header(address)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            step = Step.Problem(trouble(e))
            return@LaunchedEffect
        }
        header = start
        if (start.encrypted) step = Step.Password() else stage(null)
    }

    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked: Uri? ->
        if (picked != null) fileUri = picked.toString()
    }
    val pickOther = { pickFile.launch(arrayOf("application/json", "application/octet-stream", "text/*")) }

    fun apply(preview: Step.Preview) {
        step = Step.Applying
        // Finished even if the screen is left meanwhile.
        val work = container.applicationScope.async { backups.apply(preview.staged, mode) }
        scope.launch {
            step = runCatching { work.await() }.fold(
                onSuccess = { plan ->
                    staged[0] = null
                    Step.Done(mode, plan)
                },
                onFailure = { Step.Failed },
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.import_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = step != Step.Applying) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding(),
        ) {
            when (val current = step) {
                Step.Reading -> Waiting(stringResource(R.string.import_reading))
                Step.Checking -> Waiting(stringResource(R.string.import_checking))
                Step.Applying -> Waiting(stringResource(R.string.import_applying))
                is Step.Problem -> Message(
                    icon = Icons.Rounded.ErrorOutline,
                    tint = MaterialTheme.colorScheme.error,
                    title = stringResource(problemTitle(current.trouble)),
                    text = problemText(current.trouble, backups.fileName()),
                    primary = stringResource(R.string.import_pick_other) to pickOther,
                    secondary = stringResource(R.string.back) to onBack,
                )
                Step.Failed -> Message(
                    icon = Icons.Rounded.ErrorOutline,
                    tint = MaterialTheme.colorScheme.error,
                    title = stringResource(R.string.import_failed_title),
                    text = stringResource(R.string.import_failed),
                    primary = stringResource(R.string.back) to onBack,
                )
                is Step.Password -> PasswordStep(current, info, onOpen = { stage(it) })
                is Step.Preview -> PreviewStep(
                    preview = current,
                    info = info,
                    header = header,
                    mode = mode,
                    onMode = { mode = it },
                    onCancel = onBack,
                    onImport = {
                        if (mode == ImportMode.REPLACE && current.phoneCards > 0) confirmReplace = true else apply(current)
                    },
                )
                is Step.Done -> Message(
                    icon = Icons.Rounded.CheckCircle,
                    tint = MaterialTheme.colorScheme.primary,
                    title = stringResource(if (current.mode == ImportMode.REPLACE) R.string.import_done_replace_title else R.string.import_done_merge_title),
                    text = if (current.mode == ImportMode.REPLACE) {
                        stringResource(R.string.import_done_replace, current.plan.added.size + current.plan.updated.size)
                    } else {
                        stringResource(R.string.import_done_merge, current.plan.added.size, current.plan.updated.size, current.plan.kept.size)
                    },
                    primary = stringResource(R.string.done) to onDone,
                )
            }
        }
    }

    val preview = step as? Step.Preview
    if (confirmReplace && preview != null) {
        AlertDialog(
            onDismissRequest = { confirmReplace = false },
            title = { Text(stringResource(R.string.import_replace_confirm_title)) },
            text = { Text(stringResource(R.string.import_replace_confirm, preview.phoneCards, preview.staged.content.cards.size)) },
            confirmButton = {
                Button(
                    onClick = {
                        confirmReplace = false
                        apply(preview)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                ) { Text(stringResource(R.string.import_replace)) }
            },
            dismissButton = { TextButton(onClick = { confirmReplace = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private fun problemTitle(trouble: Trouble): Int = when (trouble) {
    Trouble.NOT_BACKUP -> R.string.import_not_backup_title
    Trouble.NEWER -> R.string.import_newer_title
    Trouble.DAMAGED -> R.string.import_damaged_title
    Trouble.UNREADABLE -> R.string.import_unreadable_title
    Trouble.NO_SPACE -> R.string.import_no_space_title
}

@Composable
private fun problemText(trouble: Trouble, example: String): String = when (trouble) {
    Trouble.NOT_BACKUP -> stringResource(R.string.import_not_backup, example)
    Trouble.NEWER -> stringResource(R.string.import_newer)
    Trouble.DAMAGED -> stringResource(R.string.import_damaged)
    Trouble.UNREADABLE -> stringResource(R.string.import_unreadable)
    Trouble.NO_SPACE -> stringResource(R.string.import_no_space)
}

@Composable
private fun Waiting(text: String) {
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator()
        Spacer(Modifier.height(16.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Message(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    title: String,
    text: String,
    primary: Pair<String, () -> Unit>,
    secondary: Pair<String, () -> Unit>? = null,
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .readingWidth()
            .padding(horizontal = 32.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(56.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Button(onClick = primary.second, shape = RoundedCornerShape(14.dp)) { Text(primary.first) }
        if (secondary != null) TextButton(onClick = secondary.second) { Text(secondary.first) }
    }
}

@Composable
private fun PasswordStep(step: Step.Password, info: Backups.FileInfo?, onOpen: (CharArray) -> Unit) {
    // Not saveable: a password is not written into the saved state.
    var password by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf(false) }
    val open = { if (password.isNotEmpty() && !step.checking) onOpen(password.toCharArray()) }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .readingWidth()
            .padding(horizontal = 24.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(72.dp)
                .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(36.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Text(stringResource(R.string.import_password_title), style = MaterialTheme.typography.titleLarge)
        info?.name?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Text(
            stringResource(R.string.import_password_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text(stringResource(R.string.import_password)) },
            singleLine = true,
            isError = step.wrong,
            supportingText = if (step.wrong) {
                { Text(stringResource(R.string.import_wrong_password)) }
            } else {
                null
            },
            visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { open() }),
            trailingIcon = {
                IconButton(onClick = { shown = !shown }) {
                    Icon(
                        if (shown) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = stringResource(if (shown) R.string.password_hide else R.string.password_show),
                    )
                }
            },
            enabled = !step.checking,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = open,
            enabled = password.isNotEmpty() && !step.checking,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
        ) {
            if (step.checking) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.import_checking), fontWeight = FontWeight.Bold)
            } else {
                Text(stringResource(R.string.import_open), fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun PreviewStep(
    preview: Step.Preview,
    info: Backups.FileInfo?,
    header: BackupHeader?,
    mode: ImportMode,
    onMode: (ImportMode) -> Unit,
    onCancel: () -> Unit,
    onImport: () -> Unit,
) {
    val content = preview.staged.content
    val documents = content.cards.count { it.card.kind.isDocument }
    val cards = content.cards.size - documents
    val hasPictures = content.cards.any { it.pictures.isNotEmpty() }
    val replace = mode == ImportMode.REPLACE
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .readingWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FileCard(info, header)

            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp)) {
                    Text(
                        stringResource(R.string.import_check_title),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 10.dp),
                    )
                    CheckLine(true, stringResource(R.string.import_check_version, header?.version ?: 1))
                    CheckLine(
                        true,
                        stringResource(
                            if (hasPictures) R.string.import_check_content_pictures else R.string.import_check_content,
                            pluralStringResource(R.plurals.backup_cards, cards, cards),
                            pluralStringResource(R.plurals.backup_documents, documents, documents),
                        ),
                    )
                    content.skipped.take(MAX_SKIPPED_SHOWN).forEach { CheckLine(false, skippedText(it)) }
                    if (content.skipped.size > MAX_SKIPPED_SHOWN) CheckLine(false, "…")
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val merge = preview.merge
                Stat(merge.added.size, pluralStringResource(R.plurals.import_new, merge.added.size), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                val existing = pluralStringResource(R.plurals.import_existing, merge.existing) +
                    if (merge.updated.isNotEmpty()) ", " + pluralStringResource(R.plurals.import_newer, merge.updated.size, merge.updated.size) else ""
                Stat(merge.existing, existing, MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                Stat(
                    content.skipped.size,
                    pluralStringResource(R.plurals.import_invalid, content.skipped.size),
                    if (content.skipped.isEmpty()) MaterialTheme.colorScheme.onSurface else WARNING,
                    Modifier.weight(1f),
                )
            }

            if (content.cards.isEmpty()) {
                Text(stringResource(R.string.import_nothing), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ModeOption(mode == ImportMode.MERGE, stringResource(R.string.import_merge), stringResource(R.string.import_merge_text), danger = false) {
                        onMode(ImportMode.MERGE)
                    }
                    ModeOption(replace, stringResource(R.string.import_replace), stringResource(R.string.import_replace_text), danger = true) {
                        onMode(ImportMode.REPLACE)
                    }
                }
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextButton(onClick = onCancel, modifier = Modifier
                .weight(1f)
                .height(52.dp)) {
                Text(stringResource(R.string.cancel), fontSize = 16.sp)
            }
            Button(
                onClick = onImport,
                enabled = content.cards.isNotEmpty(),
                shape = RoundedCornerShape(14.dp),
                colors = if (replace) {
                    ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)
                } else {
                    ButtonDefaults.buttonColors()
                },
                modifier = Modifier
                    .weight(2f)
                    .height(52.dp),
            ) {
                Text(stringResource(if (replace) R.string.import_replace else R.string.import_go), fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
    }
}

private const val MAX_SKIPPED_SHOWN = 6

/** The design's amber, readable on both themes. */
private val WARNING = Color(0xFFC77700)

@Composable
private fun FileCard(info: Backups.FileInfo?, header: BackupHeader?) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Description, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Spacer(Modifier.width(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(info?.name.orEmpty(), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val parts = listOfNotNull(
                    info?.size?.let { formatSize(it) },
                    header?.exportedAt?.let { stringResource(R.string.import_exported, formatDate(it.atZone(ZoneId.systemDefault()).toLocalDate())) },
                    if (header?.encrypted == true) stringResource(R.string.import_password_ok) else null,
                )
                Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun CheckLine(ok: Boolean, text: String) {
    Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(
            if (ok) Icons.Rounded.Check else Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = if (ok) MaterialTheme.colorScheme.primary else WARNING,
            modifier = Modifier
                .size(18.dp)
                .padding(top = 1.dp),
        )
        Text(text, style = MaterialTheme.typography.bodyMedium, color = if (ok) MaterialTheme.colorScheme.onSurface else WARNING)
    }
}

@Composable
private fun Stat(number: Int, label: String, color: Color, modifier: Modifier) {
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(number.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = color)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ModeOption(selected: Boolean, title: String, text: String, danger: Boolean, onClick: () -> Unit) {
    val accent = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = if (selected) BorderStroke(2.dp, accent) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
            RadioButton(selected = selected, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = accent))
            Spacer(Modifier.width(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = if (danger) accent else MaterialTheme.colorScheme.onSurface)
                Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun skippedText(card: SkippedCard): String {
    val reason = when (card.reason) {
        SkipReason.MISSING_FIELD -> stringResource(R.string.skip_missing)
        SkipReason.UNKNOWN_KIND -> stringResource(R.string.skip_kind)
        SkipReason.BAD_CODE -> {
            val format = card.codeFormat
            val error = card.codeError
            if (format != null && error != null) {
                stringResource(R.string.skip_code_detail, format.label, codeErrorText(error, format))
            } else {
                stringResource(R.string.skip_code)
            }
        }
        SkipReason.BAD_PICTURE -> stringResource(R.string.skip_picture)
        SkipReason.DUPLICATE_ID -> stringResource(R.string.skip_duplicate)
        SkipReason.BAD_VALUE -> stringResource(R.string.skip_value)
    }
    return card.title?.let { stringResource(R.string.import_skipped, it, reason) } ?: stringResource(R.string.import_skipped_untitled, reason)
}
