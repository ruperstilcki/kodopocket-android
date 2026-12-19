package app.kodopocket.ui.common

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kodopocket.AppContainer
import app.kodopocket.KodoPocketApp
import app.kodopocket.R
import app.kodopocket.domain.Card
import app.kodopocket.domain.CardKind
import app.kodopocket.domain.CardLook
import kotlin.math.roundToInt

/** The app's dependencies, from any screen. */
@Composable
fun appContainer(): AppContainer = (LocalContext.current.applicationContext as KodoPocketApp).container

/** Proportions of a real card, ID-1: 85.6 × 54 mm (SPEC §9). */
const val CARD_RATIO = 85.6f / 54f

/** Text and badge colors that read well on a card's own color. */
data class CardColors(val background: Color, val content: Color, val badge: Color, val outline: Color?)

/** The outline appears when the card is close to the screen's background (SPEC §8). */
@Composable
fun cardColors(color: Int): CardColors {
    val dark = CardLook.usesDarkText(color)
    val screen = MaterialTheme.colorScheme.background.toArgb()
    return CardColors(
        background = Color(color),
        content = if (dark) Color(0xFF111418) else Color.White,
        badge = if (dark) Color.Black.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.22f),
        outline = if (CardLook.needsOutline(color, screen)) MaterialTheme.colorScheme.outline else null,
    )
}

@Composable
fun kindLabel(kind: CardKind): String = stringResource(
    when (kind) {
        CardKind.LOYALTY -> R.string.kind_loyalty
        CardKind.ID_CARD -> R.string.kind_id_card
        CardKind.PASSPORT -> R.string.kind_passport
        CardKind.DRIVING_LICENSE -> R.string.kind_driving_license
        CardKind.BANK_CARD -> R.string.kind_bank_card
        CardKind.HEALTH_CARD -> R.string.kind_health_card
        CardKind.OTHER -> R.string.kind_other
    },
)

/**
 * The second line of a tile: the code format of a card ("Picture" when kept as one), the kind of a
 * document, or its holder when the name already says the kind. Never anything of a locked card.
 */
@Composable
fun cardSubtitle(card: Card): String = when {
    card.kind.isDocument -> kindLabel(card.kind).let { kind ->
        card.holderName?.takeIf { !card.locked && card.title == kind } ?: kind
    }
    card.codeFormat != null && !card.codeValue.isNullOrEmpty() -> card.codeFormat.label
    card.hasPicture -> stringResource(R.string.card_picture)
    else -> kindLabel(card.kind)
}

/**
 * A card in the list (SPEC §9): its color, initials, name and format; a lock when it is locked. No
 * number and no picture, so the list shows nothing private. [large] is the favorites strip.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CardTile(
    card: Card,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    large: Boolean = false,
) {
    val colors = cardColors(card.color)
    val shape = RoundedCornerShape(if (large) 16.dp else 14.dp)
    Column(
        modifier
            .cardProportions()
            .clip(shape)
            .background(colors.background)
            .then(if (colors.outline != null) Modifier.border(1.dp, colors.outline, shape) else Modifier)
            .combinedClickable(
                onClickLabel = stringResource(R.string.edit),
                onLongClickLabel = stringResource(R.string.more_options),
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(if (large) 14.dp else 12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                Modifier
                    .size(if (large) 36.dp else 30.dp)
                    .clip(CircleShape)
                    .background(colors.badge)
                    .clearAndSetSemantics { },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    CardLook.initials(card.title),
                    color = colors.content,
                    fontSize = fixedSp(if (large) 13.dp else 12.dp),
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.weight(1f))
            if (card.locked) {
                Icon(
                    Icons.Rounded.Lock,
                    contentDescription = stringResource(R.string.locked),
                    tint = colors.content,
                    modifier = Modifier.size(if (large) 20.dp else 18.dp),
                )
            }
        }
        Column {
            Text(
                card.title,
                color = colors.content,
                style = if (large) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                cardSubtitle(card),
                color = colors.content,
                style = if (large) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The card's color with its initials, as on the tile, for a row in a list. */
@Composable
fun CardBadge(card: Card) {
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
            Text(CardLook.initials(card.title), color = colors.content, fontSize = fixedSp(9.dp), fontWeight = FontWeight.Bold)
        }
    }
}

/**
 * The shape of a real card, or taller when its text needs it: with large text in the phone's
 * settings the name and format no longer fit in a card's proportions, and are not cut off.
 */
private fun Modifier.cardProportions(): Modifier = layout { measurable, constraints ->
    val width = if (constraints.hasBoundedWidth) constraints.maxWidth else measurable.maxIntrinsicWidth(constraints.maxHeight)
    val card = (width / CARD_RATIO).roundToInt().coerceIn(constraints.minHeight, constraints.maxHeight)
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width, minHeight = card))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/**
 * A font size that stays [size] whatever the text size in the phone's settings: for initials in a
 * badge of fixed size, which only repeat the name next to them.
 */
@Composable
private fun fixedSp(size: Dp) = with(LocalDensity.current) { size.toSp() }
