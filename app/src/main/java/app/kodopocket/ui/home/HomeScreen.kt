package app.kodopocket.ui.home

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kodopocket.R
import app.kodopocket.data.CardRepository
import app.kodopocket.domain.Card
import app.kodopocket.domain.CardFilter
import app.kodopocket.domain.CardKind
import app.kodopocket.domain.CardList
import app.kodopocket.domain.CardOrder
import app.kodopocket.security.AppLock
import app.kodopocket.ui.common.CardTile
import app.kodopocket.ui.common.DeleteCardDialog
import app.kodopocket.ui.common.appContainer
import app.kodopocket.ui.common.cardSubtitle
import app.kodopocket.ui.common.rememberPicturePicker
import app.kodopocket.ui.common.rememberPinCard
import java.text.Collator
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** How long "Undo" stays after a delete (SPEC §8). */
private const val UNDO_MILLIS = 5_000L

/** Gold of the favorites star, as in the design. */
private val FavoriteGold = Color(0xFFE8A400)

/**
 * Home (SPEC §9): favorites in a strip on top, the other cards in a grid, search and filters.
 * Tapping a card opens its code; holding it offers favorite, edit, home screen and delete.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenSettings: () -> Unit,
    onAddManual: () -> Unit,
    onAddDocument: (CardKind) -> Unit,
    onScan: () -> Unit,
    onPicture: (Uri) -> Unit,
    onOpenCard: (String) -> Unit,
    onEditCard: (String) -> Unit,
    onReorder: () -> Unit,
    onImport: (Uri) -> Unit,
) {
    val container = appContainer()
    val repository = container.cards
    val cards by repository.cards.collectAsStateWithLifecycle(initialValue = null)
    val order by container.settings.cardOrder.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(CardFilter.ALL) }
    var addOpen by rememberSaveable { mutableStateOf(false) }
    var kindsOpen by rememberSaveable { mutableStateOf(false) }
    var bankBlocked by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    var actionsId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val pickPicture = rememberPicturePicker(onPicture)
    val pickBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(onImport) }
    val pinCard = rememberPinCard(snackbar)

    UndoDeletes(repository, snackbar)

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
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Rounded.Tune, contentDescription = stringResource(R.string.settings))
                }
            }

            val all = cards ?: return@Column
            if (all.isEmpty()) {
                EmptyState(
                    onAdd = { addOpen = true },
                    onImport = { pickBackup.launch(arrayOf("application/json", "application/octet-stream", "text/*")) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
                return@Column
            }

            // A phone on its side has little height: search and filters share a row and scroll away
            // with the cards, so more than a strip of them shows.
            val short = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } < SHORT_SCREEN.dp
            if (!short) {
                SearchField(query, onChange = { query = it })
                FilterChips(filter, onPick = { filter = it })
            }
            CardGrid(
                cards = all,
                filter = filter,
                query = query,
                order = order,
                onOrder = { picked ->
                    container.settings.setCardOrder(picked)
                    if (picked == CardOrder.MANUAL) onReorder()
                },
                onOpen = onOpenCard,
                onActions = { actionsId = it },
                header = if (short) ({
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { SearchField(query, onChange = { query = it }) }
                        Box(Modifier.weight(1f)) { FilterChips(filter, onPick = { filter = it }) }
                    }
                }) else null,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
        }
    }

    if (addOpen) {
        AddSheet(
            onDismiss = { addOpen = false },
            onPick = { method ->
                addOpen = false
                when (method) {
                    AddMethod.MANUAL -> onAddManual()
                    AddMethod.SCAN -> onScan()
                    AddMethod.IMAGE -> pickPicture()
                    AddMethod.DOCUMENT -> kindsOpen = true
                }
            },
        )
    }

    if (kindsOpen) {
        KindSheet(
            onDismiss = { kindsOpen = false },
            onPick = { kind ->
                kindsOpen = false
                // A bank card needs the phone's screen lock behind it (SPEC §5.1).
                if (kind == CardKind.BANK_CARD && !AppLock.phoneIsSecure(context)) bankBlocked = true else onAddDocument(kind)
            },
        )
    }

    if (bankBlocked) {
        AlertDialog(
            onDismissRequest = { bankBlocked = false },
            title = { Text(stringResource(R.string.bank_needs_lock_title)) },
            text = { Text(stringResource(R.string.bank_needs_lock)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        bankBlocked = false
                        runCatching { context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
                    },
                ) { Text(stringResource(R.string.camera_settings)) }
            },
            dismissButton = { TextButton(onClick = { bankBlocked = false }) { Text(stringResource(R.string.ok)) } },
        )
    }

    cards?.firstOrNull { it.id == actionsId }?.let { card ->
        CardActionsSheet(
            card = card,
            onDismiss = { actionsId = null },
            onToggleFavorite = {
                actionsId = null
                scope.launch { repository.setFavorite(card.id, !card.favorite) }
            },
            onEdit = {
                actionsId = null
                onEditCard(card.id)
            },
            onPin = pinCard?.let { pin ->
                {
                    actionsId = null
                    pin(card)
                }
            },
            onDelete = {
                actionsId = null
                deleteId = card.id
            },
        )
    }

    cards?.firstOrNull { it.id == deleteId }?.let { card ->
        DeleteCardDialog(
            cardId = card.id,
            title = card.title,
            onConfirm = { removeEvents ->
                deleteId = null
                scope.launch { repository.delete(card.id, removeEvents) }
            },
            onDismiss = { deleteId = null },
        )
    }
}

/**
 * Shows "Deleted: …  Undo" for every card deleted here or in its form. Without "Undo" within five
 * seconds (or when the next delete comes) the delete is final.
 */
@Composable
private fun UndoDeletes(repository: CardRepository, snackbar: SnackbarHostState) {
    val resources = LocalResources.current
    LaunchedEffect(repository) {
        repository.deleted.collectLatest { deleted ->
            var restored = false
            try {
                val result = withTimeoutOrNull(UNDO_MILLIS) {
                    snackbar.showSnackbar(
                        message = resources.getString(R.string.deleted, deleted.card.title),
                        actionLabel = resources.getString(R.string.undo),
                        duration = SnackbarDuration.Indefinite,
                    )
                }
                if (result == SnackbarResult.ActionPerformed) {
                    repository.restore(deleted)
                    restored = true
                }
            } finally {
                if (!restored) repository.finishDelete(deleted)
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onChange,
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
}

@Composable
private fun FilterChips(filter: CardFilter, onPick: (CardFilter) -> Unit) {
    Row(
        Modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CardFilter.entries.forEach { item ->
            FilterChip(
                selected = filter == item,
                onClick = { onPick(item) },
                label = { Text(stringResource(filterLabel(item))) },
            )
        }
    }
}

private fun filterLabel(filter: CardFilter): Int = when (filter) {
    CardFilter.ALL -> R.string.filter_all
    CardFilter.CARDS -> R.string.filter_cards
    CardFilter.DOCUMENTS -> R.string.filter_documents
    CardFilter.FAVORITES -> R.string.filter_favorites
}

private fun orderLabel(order: CardOrder): Int = when (order) {
    CardOrder.MOST_USED -> R.string.sort_most_used
    CardOrder.NAME -> R.string.sort_name
    CardOrder.MANUAL -> R.string.sort_manual
}

/**
 * The favorites strip and the grid. With no search and no filter, favorites are in the strip and
 * the grid holds the rest; otherwise the grid holds every match. A column for every 190 dp of
 * width: two on phones, four on a phone on its side or a tablet, up to six. [header] scrolls with
 * the cards.
 */
@Composable
private fun CardGrid(
    cards: List<Card>,
    filter: CardFilter,
    query: String,
    order: CardOrder,
    onOrder: (CardOrder) -> Unit,
    onOpen: (String) -> Unit,
    onActions: (String) -> Unit,
    modifier: Modifier = Modifier,
    header: (@Composable () -> Unit)? = null,
) {
    val locale = LocalConfiguration.current.locales[0]
    val names = remember(locale) { Collator.getInstance(locale) }
    val sorted = remember(cards, order, names) { CardList.sort(cards, order, names) }
    val showStrip = filter == CardFilter.ALL && query.isBlank() && sorted.any { it.favorite }
    val favorites = if (showStrip) sorted.filter { it.favorite } else emptyList()
    val gridCards = if (showStrip) sorted.filterNot { it.favorite } else CardList.filter(sorted, filter, query)
    val listTitle = when {
        showStrip -> R.string.other_cards
        query.isNotBlank() -> R.string.search_results
        filter == CardFilter.ALL -> R.string.all_cards
        else -> filterLabel(filter)
    }

    // A new filter or search starts at the top. Without this the grid stays on the card it showed,
    // and coming back from "Favorites" to "All" hides the strip above it. Coming back from the
    // form keeps the place, so the check is against what was last shown, not a fresh start.
    val gridState = rememberLazyGridState()
    val shown = "$filter|$query"
    var shownFor by rememberSaveable { mutableStateOf(shown) }
    LaunchedEffect(shown) {
        if (shownFor != shown) {
            shownFor = shown
            gridState.scrollToItem(0)
        }
    }

    BoxWithConstraints(modifier) {
        val columns = (maxWidth / COLUMN_DP.dp).toInt().coerceIn(2, 6)
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = gridState,
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 96.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (header != null) {
                fullWidthItem("search") { Box(Modifier.bleed(20.dp)) { header() } }
            }
            if (showStrip) {
                fullWidthItem("favorites-header") {
                    SectionHeader(
                        title = stringResource(R.string.filter_favorites),
                        star = true,
                        // With every card a favorite there is no second header, so the order is here.
                        order = if (gridCards.isEmpty()) order else null,
                        onOrder = onOrder,
                    )
                }
                fullWidthItem("favorites") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.bleed(20.dp),
                    ) {
                        items(favorites, key = { it.id }) { card ->
                            CardTile(
                                card = card,
                                large = true,
                                onClick = { onOpen(card.id) },
                                onLongClick = { onActions(card.id) },
                                modifier = Modifier
                                    .width(220.dp)
                                    .animateItem(),
                            )
                        }
                    }
                }
            }
            if (gridCards.isNotEmpty() || !showStrip) {
                fullWidthItem("list-header") {
                    SectionHeader(title = stringResource(listTitle), order = order, onOrder = onOrder)
                }
            }
            items(gridCards, key = { it.id }) { card ->
                CardTile(
                    card = card,
                    onClick = { onOpen(card.id) },
                    onLongClick = { onActions(card.id) },
                    modifier = Modifier.animateItem(),
                )
            }
            if (gridCards.isEmpty() && !showStrip) {
                fullWidthItem("nothing") {
                    Text(
                        when {
                            query.isNotBlank() -> stringResource(R.string.no_results, query.trim())
                            filter == CardFilter.FAVORITES -> stringResource(R.string.no_favorites)
                            filter == CardFilter.DOCUMENTS -> stringResource(R.string.no_documents)
                            else -> stringResource(R.string.empty_title)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 32.dp),
                    )
                }
            }
        }
    }
}

/** Below this height (a phone on its side) search and filters scroll away with the cards. */
private const val SHORT_SCREEN = 480

/** Width per column of cards. */
private const val COLUMN_DP = 190

private fun LazyGridScope.fullWidthItem(key: String, content: @Composable LazyGridItemScope.() -> Unit) =
    item(key = key, span = { GridItemSpan(maxLineSpan) }, content = content)

/** Lets a child reach past its parent's side padding, so the strip scrolls from edge to edge. */
private fun Modifier.bleed(horizontal: Dp) = layout { measurable, constraints ->
    val extra = (horizontal * 2).roundToPx()
    val width = constraints.maxWidth + extra
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
}

/** "Favorites" or "All cards", with the order menu on the right when [order] is given. */
@Composable
private fun SectionHeader(
    title: String,
    order: CardOrder?,
    onOrder: (CardOrder) -> Unit,
    star: Boolean = false,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (star) {
            Icon(Icons.Rounded.Star, contentDescription = null, tint = FavoriteGold, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        if (order != null) OrderMenu(order, onOrder)
    }
}

@Composable
private fun OrderMenu(order: CardOrder, onOrder: (CardOrder) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val current = stringResource(orderLabel(order))
    val description = stringResource(R.string.sort_by, current)
    Box {
        TextButton(
            onClick = { open = true },
            modifier = Modifier.semantics { contentDescription = description },
        ) {
            Text(current)
            Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            CardOrder.entries.forEach { item ->
                DropdownMenuItem(
                    text = {
                        Text(stringResource(if (item == CardOrder.MANUAL) R.string.sort_manual_menu else orderLabel(item)))
                    },
                    leadingIcon = {
                        if (item == order) Icon(Icons.Rounded.Check, contentDescription = null)
                        else Spacer(Modifier.size(24.dp))
                    },
                    onClick = {
                        open = false
                        onOrder(item)
                    },
                )
            }
        }
    }
}

/** What holding a card offers (SPEC §9). "Add to home screen" joins in Phase 2. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CardActionsSheet(
    card: Card,
    onDismiss: () -> Unit,
    onToggleFavorite: () -> Unit,
    onEdit: () -> Unit,
    onPin: (() -> Unit)?,
    onDelete: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(bottom = 16.dp)) {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                Text(card.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    cardSubtitle(card),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val itemColors = ListItemDefaults.colors(containerColor = Color.Transparent)
            ListItem(
                headlineContent = {
                    Text(stringResource(if (card.favorite) R.string.favorite_remove else R.string.favorite_add))
                },
                leadingContent = {
                    Icon(
                        if (card.favorite) Icons.Rounded.StarBorder else Icons.Rounded.Star,
                        contentDescription = null,
                        tint = FavoriteGold,
                    )
                },
                colors = itemColors,
                modifier = Modifier.clickable(onClick = onToggleFavorite),
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.edit)) },
                leadingContent = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                colors = itemColors,
                modifier = Modifier.clickable(onClick = onEdit),
            )
            onPin?.let {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.pin)) },
                    leadingContent = { Icon(Icons.AutoMirrored.Rounded.AddToHomeScreen, contentDescription = null) },
                    colors = itemColors,
                    modifier = Modifier.clickable(onClick = it),
                )
            }
            ListItem(
                headlineContent = { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) },
                leadingContent = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                colors = itemColors,
                modifier = Modifier.clickable(onClick = onDelete),
            )
        }
    }
}

@Composable
private fun EmptyState(onAdd: () -> Unit, onImport: () -> Unit, modifier: Modifier = Modifier) {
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
        // A new phone: the cards are in a backup file (SPEC §14.3).
        TextButton(onClick = onImport) { Text(stringResource(R.string.import_backup)) }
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
