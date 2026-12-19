package app.kodopocket.ui.settings

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import app.kodopocket.R
import app.kodopocket.about.OpenSourceLicenses
import app.kodopocket.ui.common.readingSidePadding
import app.kodopocket.ui.common.readingWidth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Every library in the app with its license (SPEC §16), from the list the build makes: open source
 * licenses with their full text, Google's terms as a link, and the parts inside Google's libraries.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val licenses by produceState<OpenSourceLicenses?>(null) {
        value = withContext(Dispatchers.IO) { OpenSourceLicenses.read(context) }
    }
    // The license text on screen, by its title and index; none while the list is shown.
    var openTitle by rememberSaveable { mutableStateOf<String?>(null) }
    var openText by rememberSaveable { mutableIntStateOf(0) }
    val open = { title: String, text: Int -> openTitle = title; openText = text }
    BackHandler(enabled = openTitle != null) { openTitle = null }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(openTitle ?: stringResource(R.string.licenses_title), maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = {
                    IconButton(onClick = { if (openTitle != null) openTitle = null else onBack() }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        val all = licenses ?: return@Scaffold
        if (openTitle != null) {
            SelectionContainer(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .readingWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
            ) {
                Text(OpenSourceLicenses.reflow(all.texts[openText]), style = MaterialTheme.typography.bodySmall)
            }
            return@Scaffold
        }

        val side = readingSidePadding()
        LazyColumn(
            contentPadding = PaddingValues(
                start = side,
                end = side,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "intro") {
                Text(
                    stringResource(R.string.licenses_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            all.byLicense.forEach { (license, groups) ->
                item(key = "license:$license") {
                    val first = groups.first()
                    LicenseHeader(
                        name = license,
                        action = if (first.text != null) R.string.licenses_text else R.string.licenses_terms,
                        external = first.text == null,
                        onClick = {
                            val text = first.text
                            if (text != null) {
                                open(license, text)
                            } else {
                                first.url?.let { url ->
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
                                }
                            }
                        },
                    )
                }
                items(groups, key = { "group:$license:${it.group}" }) { group ->
                    Column(Modifier.padding(start = 4.dp, top = 2.dp, bottom = 6.dp)) {
                        Text(group.group, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            group.modules.joinToString(", "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item(key = "notices") {
                Column(Modifier.padding(top = 16.dp, bottom = 4.dp)) {
                    Text(
                        stringResource(R.string.licenses_notices),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        stringResource(R.string.licenses_notices_sub),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(all.notices, key = { "notice:${it.name}" }) { notice ->
                Text(
                    notice.name,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { open(notice.name, notice.text) }
                        .padding(horizontal = 4.dp, vertical = 14.dp),
                )
            }
        }
    }
}

/** A license's name, and a button for its text (or, for Google's terms, their page). */
@Composable
private fun LicenseHeader(name: String, action: Int, external: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            name,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        TextButton(onClick = onClick) {
            Icon(
                if (external) Icons.AutoMirrored.Rounded.OpenInNew else Icons.Rounded.Description,
                contentDescription = null,
                modifier = Modifier.padding(end = 6.dp),
            )
            Text(stringResource(action))
        }
    }
}
