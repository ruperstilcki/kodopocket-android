package app.kodopocket.ui.common

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Forms, settings and lists are no wider than this: lines across a tablet are hard to read. */
val READING_WIDTH = 640.dp

/**
 * Content no wider than [READING_WIDTH], in the middle. Put it after `verticalScroll`, so the
 * whole width still scrolls. A phone held upright is narrower and looks the same as without it.
 */
fun Modifier.readingWidth(): Modifier = this
    .fillMaxWidth()
    .wrapContentWidth(Alignment.CenterHorizontally)
    .widthIn(max = READING_WIDTH)
    .fillMaxWidth()

/** Side padding for a lazy list: [base], plus what keeps its items within [READING_WIDTH]. */
@Composable
fun readingSidePadding(base: Dp = 20.dp): Dp {
    val screen = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    return ((screen - READING_WIDTH) / 2).coerceAtLeast(0.dp) + base
}
