package app.seerrtv.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.seerrtv.platform.PivotScroll
import app.seerrtv.platform.restoreFocus
import app.seerrtv.ui.theme.Palette
import app.seerrtv.ui.theme.Type

object RowSize {
    val HeaderHeight = 36.dp
    val Gap = 14.dp
    val Bottom = 20.dp
    val PosterWidth = 118.dp
    val PosterHeight = 177.dp
}

/*
 * Lists keep a little more than the screen shows ready on both sides, so that a move doesn't have to build cards first.
 */
object CacheWindows {
    val Row = LazyLayoutCacheWindow(ahead = 400.dp, behind = 270.dp)
    val Column = LazyLayoutCacheWindow(ahead = 300.dp, behind = 250.dp)
    val Grid = LazyLayoutCacheWindow(ahead = 420.dp, behind = 220.dp)
}

/** A titled row of cards. The focused card always rests at the left, under the title. */
@Composable
fun CardRow(
    title: String,
    state: LazyListState,
    modifier: Modifier = Modifier,
    edge: androidx.compose.ui.unit.Dp = 20.dp,
    onNearEnd: suspend () -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    var active by remember { mutableStateOf(false) }
    val edgePx = with(LocalDensity.current) { edge.toPx() }
    LaunchedEffect(state) {
        snapshotFlow {
            val layout = state.layoutInfo
            // With the count, so that a page that brought only a few cards is followed by the next one.
            val near = layout.totalItemsCount > 0 && (layout.visibleItemsInfo.lastOrNull()?.index ?: 0) >= layout.totalItemsCount - 6
            if (near) layout.totalItemsCount else 0
        }.collect { if (it > 0) onNearEnd() }
    }
    Column(modifier.fillMaxWidth().onFocusChanged { active = it.hasFocus }.padding(bottom = RowSize.Bottom)) {
        Text(
            title, Type.Heading, Modifier.height(RowSize.HeaderHeight).padding(start = edge, top = 4.dp),
            color = if (active) Palette.Ivory else Palette.Soft, maxLines = 1,
        )
        PivotScroll({ edgePx }) {
            LazyRow(
                Modifier.fillMaxWidth().restoreFocus(),
                state,
                contentPadding = PaddingValues(start = edge, end = 48.dp),
                horizontalArrangement = Arrangement.spacedBy(RowSize.Gap),
                cacheWindow = CacheWindows.Row,
                content = content,
            )
        }
    }
}
