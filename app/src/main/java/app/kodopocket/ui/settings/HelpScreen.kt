package app.kodopocket.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddCard
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PointOfSale
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kodopocket.R
import app.kodopocket.ui.common.readingWidth

/** One topic of the help: its icon, title and a few short tips. */
private class Topic(val icon: ImageVector, val title: Int, val tips: List<Int>)

private val topics = listOf(
    Topic(Icons.Rounded.PointOfSale, R.string.help_till_title, listOf(R.string.help_till_1, R.string.help_till_2, R.string.help_till_3, R.string.help_till_4)),
    Topic(Icons.Rounded.AddCard, R.string.help_add_title, listOf(R.string.help_add_1, R.string.help_add_2, R.string.help_add_3, R.string.help_add_4)),
    Topic(Icons.Rounded.Lock, R.string.help_documents_title, listOf(R.string.help_documents_1, R.string.help_documents_2, R.string.help_documents_3)),
    Topic(Icons.Rounded.NotificationsActive, R.string.help_reminders_title, listOf(R.string.help_reminders_1, R.string.help_reminders_2)),
    Topic(Icons.Rounded.Backup, R.string.help_backup_title, listOf(R.string.help_backup_1, R.string.help_backup_2, R.string.help_backup_3)),
)

/** Short tips (SPEC §16), among them that a screenshot of a code that changes fails at the till (SPEC §7.2). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.help_title)) },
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
                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            topics.forEach { topic -> TopicPanel(topic) }
        }
    }
}

@Composable
private fun TopicPanel(topic: Topic) {
    Group {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(topic.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    stringResource(topic.title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() },
                )
            }
            topic.tips.forEach { tip ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    // A dot drawn, not "•": a screen reader would read that out before every tip.
                    val line = with(LocalDensity.current) { MaterialTheme.typography.bodyMedium.lineHeight.toDp() }
                    Box(Modifier.padding(top = line / 2 - 2.5.dp).size(5.dp).background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape))
                    Text(stringResource(tip), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
