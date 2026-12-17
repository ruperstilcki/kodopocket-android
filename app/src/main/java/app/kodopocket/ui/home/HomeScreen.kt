package app.kodopocket.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kodopocket.R
import kotlinx.coroutines.launch

/** What the chips above the list show (SPEC §9). */
enum class HomeFilter { ALL, CARDS, DOCUMENTS, FAVORITES }

/**
 * Home (SPEC §9). In Phase 0 the list is always empty; cards, the favorites strip and the grid come
 * in Phase 1.
 */
@Composable
fun HomeScreen(onOpenSettings: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(HomeFilter.ALL) }
    var addOpen by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val comingSoon = stringResource(R.string.coming_soon)

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { addOpen = true },
                shape = RoundedCornerShape(18.dp),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.add))
            }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Rounded.Tune, contentDescription = stringResource(R.string.settings))
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.search_hint)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
            )

            Row(
                Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterLabel.entries.forEach { item ->
                    FilterChip(
                        selected = filter == item.filter,
                        onClick = { filter = item.filter },
                        label = { Text(stringResource(item.label)) },
                    )
                }
            }

            EmptyState(
                onAdd = { addOpen = true },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
        }
    }

    if (addOpen) {
        AddSheet(
            onDismiss = { addOpen = false },
            onPick = {
                addOpen = false
                scope.launch { snackbar.showSnackbar(comingSoon) }
            },
        )
    }
}

private enum class FilterLabel(val filter: HomeFilter, val label: Int) {
    ALL(HomeFilter.ALL, R.string.filter_all),
    CARDS(HomeFilter.CARDS, R.string.filter_cards),
    DOCUMENTS(HomeFilter.DOCUMENTS, R.string.filter_documents),
    FAVORITES(HomeFilter.FAVORITES, R.string.filter_favorites),
}

@Composable
private fun EmptyState(onAdd: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CardWithBarcode(
            color = MaterialTheme.colorScheme.primary,
            bars = MaterialTheme.colorScheme.onPrimary,
        )
        Spacer(Modifier.height(24.dp))
        Text(stringResource(R.string.empty_title), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.empty_text),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onAdd) { Text(stringResource(R.string.add_first)) }
        // Room for the floating button, so the two never overlap on small screens.
        Spacer(Modifier.height(56.dp))
    }
}

/** The app icon's picture: a card with a barcode, drawn instead of shipped as an image. */
@Composable
private fun CardWithBarcode(color: Color, bars: Color) {
    Box(
        Modifier
            .size(width = 128.dp, height = 81.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(color),
    ) {
        Canvas(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 22.dp, vertical = 20.dp),
        ) {
            // A short barcode-like pattern; 1 = bar, 0 = gap. Neighbouring 1s are one wide bar, drawn
            // as one rectangle, so no hairline shows between them.
            val pattern = "1011001101001110101100111010011"
            val unit = size.width / pattern.length
            Regex("1+").findAll(pattern).forEach { run ->
                drawRect(
                    bars,
                    topLeft = Offset(run.range.first * unit, 0f),
                    size = Size(run.value.length * unit, size.height),
                )
            }
        }
    }
}
