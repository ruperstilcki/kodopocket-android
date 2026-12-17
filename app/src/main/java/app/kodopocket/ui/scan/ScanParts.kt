package app.kodopocket.ui.scan

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kodopocket.R
import app.kodopocket.domain.Code
import app.kodopocket.scan.FoundCode

// What the camera scanner and the picture screen share: the dark look of the design, the layout,
// the outlines of found codes and the choice between several.

/** The scanner's night, as in the design; the camera or the picture covers it. */
internal val Night = Color(0xFF1B1E23)

/** Outline of a found code. */
internal val Seen = Color(0xFF3DDC97)
internal val Teal = Color(0xFF0A6B5C)
internal val Ink = Color(0xFF111418)
internal val Mist = Color(0xFFC9CDD3)

/** How long "EAN-13 · opening the form…" stays before the form opens. */
internal const val FOUND_PAUSE_MILLIS = 450L

/** Choices shown at once; more codes than this in view is a page of them, not a card. */
internal const val MAX_CHOICES = 4

/** Lower than this, sideways: the hints and buttons go to a column on the right. */
private val WIDE_MAX_HEIGHT = 480.dp
internal val SIDE_PANEL = 380.dp

/** Sideways on a phone: too low for the hints under the camera or the picture. */
internal fun isWide(width: Dp, height: Dp): Boolean = width > height && height < WIDE_MAX_HEIGHT

/**
 * Top bar, the middle, what goes under it and the buttons at the bottom. On a phone held sideways
 * the hints and buttons go to a column on the right.
 */
@Composable
internal fun ScanLayout(
    title: String,
    onClose: () -> Unit,
    middle: @Composable BoxScope.() -> Unit,
    buttons: @Composable FlowRowScope.() -> Unit,
    action: @Composable () -> Unit = {},
    below: @Composable ColumnScope.() -> Unit = {},
) {
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding(),
    ) {
        if (isWide(maxWidth, maxHeight)) {
            Row(Modifier.fillMaxSize()) {
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    TopRow(title, onClose, action)
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                        content = middle,
                    )
                }
                Column(
                    Modifier
                        .width(SIDE_PANEL)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    below()
                    BottomButtons(buttons)
                }
            }
        } else {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                TopRow(title, onClose, action)
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                    content = middle,
                )
                below()
                BottomButtons(buttons)
            }
        }
    }
}

@Composable
private fun TopRow(title: String, onClose: () -> Unit, action: @Composable () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .padding(top = 8.dp)
            .height(52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.close))
        }
        Text(
            title,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { action() }
    }
}

/** Two buttons side by side, as in the design; one above the other when their words do not fit. */
@Composable
private fun BottomButtons(buttons: @Composable FlowRowScope.() -> Unit) {
    FlowRow(
        Modifier
            .padding(horizontal = 20.dp)
            .padding(top = 20.dp, bottom = 16.dp)
            .widthIn(max = 480.dp)
            .fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        maxItemsInEachRow = 2,
        content = buttons,
    )
}

/** A button at the bottom: outlined, or white for the one thing to do next ([primary]). */
@Composable
internal fun FlowRowScope.BarButton(icon: ImageVector, text: String, onClick: () -> Unit, primary: Boolean = false) {
    val modifier = Modifier
        .weight(1f)
        .heightIn(min = 52.dp)
    val padding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
    val content: @Composable () -> Unit = {
        Icon(icon, contentDescription = null, Modifier.size(20.dp))
        Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
    }
    if (primary) {
        Button(
            onClick = onClick,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Ink),
            contentPadding = padding,
            modifier = modifier,
        ) { content() }
    } else {
        OutlinedButton(
            onClick = onClick,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.45f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
            contentPadding = padding,
            modifier = modifier,
        ) { content() }
    }
}

/** What is needed or why something is not there, with the one thing to do about it. */
@Composable
internal fun Message(
    icon: @Composable () -> Unit,
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    action: Int? = null,
    onAction: () -> Unit = {},
) {
    Column(
        modifier.padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        icon()
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(text, fontSize = 15.sp, color = Mist, textAlign = TextAlign.Center)
        if (action != null) {
            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Ink),
                modifier = Modifier.padding(top = 8.dp),
            ) {
                Text(stringResource(action), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** "EAN-13 · opening the form…" once a code is taken. */
@Composable
internal fun FoundPill(code: Code) {
    Row(
        Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White)
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Rounded.Check, contentDescription = null, tint = Teal, modifier = Modifier.size(18.dp))
        Text(
            stringResource(R.string.scan_found, code.format.label),
            color = Ink,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** A title and a line under it, or the codes to pick from when there are several ([pick] above them). */
@Composable
internal fun Hint(
    title: String,
    text: String?,
    pick: String,
    choices: List<Code> = emptyList(),
    onPick: (Code) -> Unit = {},
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (choices.size > 1) {
            Text(pick, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            FlowRow(
                Modifier.padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                choices.take(MAX_CHOICES).forEach { code ->
                    Surface(
                        onClick = { onPick(code) },
                        shape = RoundedCornerShape(20.dp),
                        color = Color.White.copy(alpha = 0.14f),
                        contentColor = Color.White,
                        border = BorderStroke(1.dp, Seen),
                    ) {
                        Text(
                            "${code.format.label} · ${short(code.value)}",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        } else {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            text?.let { Text(it, fontSize = 14.sp, color = Mist, textAlign = TextAlign.Center) }
        }
    }
}

/**
 * Outlines of [codes], their corners turned into this canvas's pixels by [place]. While [picking]
 * between several they are filled lightly as well; once one is [taken], only its outline stays.
 */
internal fun DrawScope.drawCodes(
    codes: List<FoundCode>,
    taken: Code?,
    picking: Boolean = codes.size > 1,
    place: (Offset) -> Offset = { it },
) {
    val stroke = Stroke(3.dp.toPx(), join = StrokeJoin.Round)
    for (found in codes.filter { taken == null || it.code == taken }) {
        val corners = found.corners.map(place)
        val outline = Path().apply {
            moveTo(corners.first().x, corners.first().y)
            corners.drop(1).forEach { lineTo(it.x, it.y) }
            close()
        }
        if (picking && taken == null) drawPath(outline, Seen.copy(alpha = 0.22f))
        drawPath(outline, Seen, style = stroke)
    }
}

/** A long value cut in the middle, so each choice still shows how it starts and ends. */
private fun short(value: String): String =
    if (value.length <= 18) value else value.take(8) + "…" + value.takeLast(6)
