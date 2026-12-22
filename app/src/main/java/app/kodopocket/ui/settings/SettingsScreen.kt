package app.kodopocket.ui.settings

import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kodopocket.AppLocale
import app.kodopocket.BuildConfig
import app.kodopocket.KodoPocketApp
import app.kodopocket.R
import app.kodopocket.backup.Backups
import app.kodopocket.data.ThemeMode
import app.kodopocket.ui.common.formatSize
import app.kodopocket.ui.common.readingWidth

/** Settings (SPEC §16). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onDefaultReminders: () -> Unit,
    onCalendarEvents: () -> Unit,
    onBackup: () -> Unit,
    onHelp: () -> Unit,
    onLicenses: () -> Unit,
) {
    val context = LocalContext.current
    val settings = (context.applicationContext as KodoPocketApp).container.settings
    val theme by settings.theme.collectAsStateWithLifecycle()
    val fullBrightness by settings.fullBrightness.collectAsStateWithLifecycle()
    val language = remember { AppLocale.current(context) }
    var languageOpen by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .readingWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SectionTitle(R.string.section_look)
            ThemePicker(selected = theme, onPick = settings::setTheme)

            Group {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.language)) },
                    supportingContent = { Text(languageName(language)) },
                    trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable { languageOpen = true },
                )
            }

            SectionTitle(R.string.section_code)
            Group {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.full_brightness)) },
                    supportingContent = { Text(stringResource(R.string.full_brightness_hint)) },
                    trailingContent = { Switch(checked = fullBrightness, onCheckedChange = null) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.toggleable(
                        value = fullBrightness,
                        onValueChange = settings::setFullBrightness,
                        role = Role.Switch,
                    ),
                )
            }

            SectionTitle(R.string.section_quick)
            QuickAccessSettings(snackbar)

            SectionTitle(R.string.section_reminders)
            ReminderSettings(onDefaultReminders, onCalendarEvents)

            SectionTitle(R.string.section_data)
            Group {
                val backups = (context.applicationContext as KodoPocketApp).container.backups
                // How much Auto Backup takes, and of how much.
                val usage by produceState<Pair<Long, Long>?>(null) {
                    value = backups.autoBackupBytes() to (backups.autoBackupLog().quota ?: Backups.AUTO_BACKUP_QUOTA)
                }
                ListItem(
                    headlineContent = { Text(stringResource(R.string.backup_row)) },
                    supportingContent = usage?.let { (used, quota) ->
                        { Text(stringResource(R.string.backup_row_size, formatSize(used), formatSize(quota))) }
                    },
                    trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(onClick = onBackup),
                )
            }

            SectionTitle(R.string.section_about)
            Group {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.help_title)) },
                    supportingContent = { Text(stringResource(R.string.help_row_sub)) },
                    trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(onClick = onHelp),
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.licenses_title)) },
                    trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(onClick = onLicenses),
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.about_version, BuildConfig.VERSION_NAME)) },
                    supportingContent = { Text(stringResource(R.string.about_promise)) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                )
            }
        }
    }

    if (languageOpen) {
        LanguageDialog(
            current = language,
            onPick = { tag ->
                languageOpen = false
                if (tag != language) AppLocale.set(context as Activity, settings, tag)
            },
            onDismiss = { languageOpen = false },
        )
    }
}

@Composable
internal fun SectionTitle(text: Int) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 8.dp),
    )
}

@Composable
internal fun Group(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column { content() }
    }
}

/** Three cards with a small two-tone preview, as on the approved design. */
@Composable
private fun ThemePicker(selected: ThemeMode, onPick: (ThemeMode) -> Unit) {
    val light = Color(0xFFF4F5F7)
    val lightCard = Color(0xFFFFFFFF)
    val dark = Color(0xFF0F1114)
    val darkCard = Color(0xFF1A1D22)
    Row(
        Modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        listOf(
            Triple(ThemeMode.SYSTEM, R.string.theme_system, light to dark),
            Triple(ThemeMode.LIGHT, R.string.theme_light, light to lightCard),
            Triple(ThemeMode.DARK, R.string.theme_dark, dark to darkCard),
        ).forEach { (mode, label, colors) ->
            val isSelected = mode == selected
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = if (isSelected) {
                    BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                } else {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 104.dp)
                    .selectable(selected = isSelected, onClick = { onPick(mode) }, role = Role.RadioButton),
            ) {
                Column(
                    Modifier.padding(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        Modifier
                            .size(width = 64.dp, height = 44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)),
                    ) {
                        Box(Modifier.weight(1f).fillMaxSize().background(colors.first))
                        Box(Modifier.weight(1f).fillMaxSize().background(colors.second))
                    }
                    // One word, shrunk only as far as it must to fit with large text in the phone's settings.
                    val style = MaterialTheme.typography.titleSmall
                    Text(
                        stringResource(label),
                        style = style,
                        maxLines = 1,
                        autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = style.fontSize),
                    )
                }
            }
        }
    }
}

@Composable
private fun languageName(tag: String): String = when (tag) {
    AppLocale.ENGLISH -> stringResource(R.string.language_english)
    AppLocale.SERBIAN_CYRILLIC -> stringResource(R.string.language_serbian_cyrillic)
    AppLocale.SERBIAN_LATIN -> stringResource(R.string.language_serbian_latin)
    else -> stringResource(R.string.language_system)
}

@Composable
private fun LanguageDialog(current: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.language)) },
        text = {
            Column(Modifier.selectableGroup()) {
                AppLocale.choices.forEach { tag ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .selectable(selected = tag == current, onClick = { onPick(tag) }, role = Role.RadioButton),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = tag == current, onClick = null)
                        Text(languageName(tag), modifier = Modifier.padding(start = 12.dp))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
