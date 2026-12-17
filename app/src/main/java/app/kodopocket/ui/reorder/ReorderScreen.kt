package app.kodopocket.ui.reorder

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kodopocket.R
import app.kodopocket.domain.Card
import app.kodopocket.domain.CardList
import app.kodopocket.domain.CardLook
import app.kodopocket.domain.CardOrder
import app.kodopocket.ui.common.appContainer
import app.kodopocket.ui.common.cardColors
import app.kodopocket.ui.common.cardSubtitle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * Manual order of the list (SPEC §9): drag a card by its handle. Screen readers get "Move up" and
 * "Move down" actions instead. Every change is saved at once.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReorderScreen(onBack: () -> Unit) {
    val container = appContainer()
    val repository = container.cards
    var cards by remember { mutableStateOf<List<Card>?>(null) }

    LaunchedEffect(Unit) {
        val all = repository.cards.first()
        cards = CardList.sort(all, CardOrder.MANUAL, compareBy { it })
    }

    // Saved in the app scope, so leaving the screen right after a move does not lose it.
    fun save(list: List<Card>) {
        cards = list
        container.applicationScope.launch { repository.reorder(list.map { it.id }) }
    }

    fun move(from: Int, to: Int) {
        val list = cards ?: return
        if (to !in list.indices) return
        save(list.toMutableList().apply { add(to, removeAt(from)) })
    }

    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        // During a drag only the screen changes; the order is saved when the card is let go.
        val list = cards ?: return@rememberReorderableLazyListState
        val fromIndex = list.indexOfFirst { it.id == from.key }
        val toIndex = list.indexOfFirst { it.id == to.key }
        if (fromIndex >= 0 && toIndex >= 0) cards = list.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.reorder_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        val list = cards ?: return@Scaffold
        val moveUp = stringResource(R.string.move_up)
        val moveDown = stringResource(R.string.move_down)
        val dragLabel = stringResource(R.string.reorder_drag)
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "hint") {
                Text(
                    stringResource(R.string.reorder_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            itemsIndexed(list, key = { _, card -> card.id }) { index, card ->
                ReorderableItem(reorderState, key = card.id) { dragging ->
                    Card(
                        elevation = CardDefaults.cardElevation(defaultElevation = if (dragging) 8.dp else 0.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                        modifier = Modifier.semantics {
                            customActions = listOfNotNull(
                                if (index > 0) CustomAccessibilityAction(moveUp) { move(index, index - 1); true } else null,
                                if (index < list.lastIndex) CustomAccessibilityAction(moveDown) { move(index, index + 1); true } else null,
                            )
                        },
                    ) {
                        ListItem(
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            leadingContent = { Badge(card) },
                            headlineContent = { Text(card.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = { Text(cardSubtitle(card)) },
                            trailingContent = {
                                Box(
                                    Modifier
                                        .size(48.dp)
                                        .draggableHandle(onDragStopped = { cards?.let(::save) }),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Rounded.DragHandle, contentDescription = dragLabel)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

/** The card's color with its initials, as on the tile. */
@Composable
private fun Badge(card: Card) {
    val colors = cardColors(card.color)
    Box(
        Modifier
            .size(width = 48.dp, height = 30.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(colors.background),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(colors.badge),
            contentAlignment = Alignment.Center,
        ) {
            Text(CardLook.initials(card.title), color = colors.content, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        }
    }
}
