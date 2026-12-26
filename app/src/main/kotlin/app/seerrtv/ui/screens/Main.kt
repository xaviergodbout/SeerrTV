@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package app.seerrtv.ui.screens

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import app.seerrtv.data.MediaType
import app.seerrtv.data.Session
import app.seerrtv.platform.OnBack
import app.seerrtv.platform.enterAt
import app.seerrtv.ui.AppState
import app.seerrtv.ui.StackEntry
import app.seerrtv.ui.components.Focusable
import app.seerrtv.ui.components.Icon
import app.seerrtv.ui.components.Text
import app.seerrtv.ui.theme.Icons
import app.seerrtv.ui.theme.Palette
import app.seerrtv.ui.theme.Shapes
import app.seerrtv.ui.theme.Space
import app.seerrtv.ui.theme.Type
import app.seerrtv.ui.theme.easedStops

enum class Tab(val label: String, val icon: ImageVector) {
    SEARCH("Search", Icons.Search),
    HOME("Home", Icons.House),
    MOVIES("Movies", Icons.Film),
    SERIES("Series", Icons.Tv),
    REQUESTS("Requests", Icons.Inbox),
    SETTINGS("Settings", Icons.Settings),
}

/** The side menu of one screen. */
class MenuState {
    /** Whether the menu holds focus, and whether the viewer has pressed a direction since this screen was shown. */
    var hasFocus by mutableStateOf(false)
    var moved by mutableStateOf(false)

    /**
     * True while the viewer is in the menu, so that a screen that finishes loading doesn't pull focus away. Android also
     * puts focus in the menu by itself whenever the focused item disappears, and that doesn't count.
     */
    val open: Boolean get() = hasFocus && moved
}

class MainState {
    var tab by mutableStateOf(Tab.HOME)
    val menu = MenuState()

    fun show(tab: Tab) {
        menu.moved = false
        this.tab = tab
    }
}

/** The tabs under every other screen. */
fun AppState.mainState(): MainState = stack.first().remember("main") { MainState() }

private val Directions = setOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight)

@Composable
fun MainScreen(app: AppState, session: Session, entry: StackEntry) {
    val state = app.mainState()
    OnBack(state.tab != Tab.HOME) { state.show(Tab.HOME) }
    WithMenu(state.menu, state.tab, state::show) {
        val tab = state.tab
        val place = entry.child(tab.name)
        val allowed = { !state.menu.open }
        androidx.compose.runtime.key(tab) {
            when (tab) {
                Tab.HOME -> HomeTab(app, session, place, allowed)
                Tab.SEARCH -> SearchTab(app, session, place, allowed)
                Tab.MOVIES -> LibraryTab(app, session, place, MediaType.MOVIE, allowed)
                Tab.SERIES -> LibraryTab(app, session, place, MediaType.TV, allowed)
                Tab.REQUESTS -> RequestsTab(app, session, place, allowed)
                Tab.SETTINGS -> SettingsTab(app, session, place, allowed)
            }
        }
    }
}

/**
 * A screen with the side menu at its left, which Left from the first item opens. The screen keeps [Space.Rail] free for
 * it. While the screen isn't [ready], it has nothing to move to, so directions do nothing.
 */
@Composable
fun WithMenu(menu: MenuState, tab: Tab, onPick: (Tab) -> Unit, ready: Boolean = true, content: @Composable BoxScope.() -> Unit) {
    // Coming back from another screen starts afresh.
    DisposableEffect(menu) { onDispose { menu.moved = false } }
    Box(
        Modifier.fillMaxSize().onPreviewKeyEvent {
            val direction = it.key in Directions
            if (direction && ready && it.type == KeyEventType.KeyDown) menu.moved = true
            direction && !ready
        },
    ) {
        content()
        Menu(menu, tab, onPick)
    }
}

private val MenuShade = Brush.horizontalGradient(*easedStops(0.4f, Palette.Ink.copy(alpha = 0.98f), 1f, Palette.Ink.copy(alpha = 0f)))

@Composable
private fun Menu(menu: MenuState, current: Tab, onPick: (Tab) -> Unit) {
    val open = menu.open
    val width = animateDpAsState(if (open) 216.dp else Space.Rail, tween(150))
    val entrance = remember { FocusRequester() }
    if (open) {
        Box(
            Modifier.width(420.dp).fillMaxHeight()
                .background(MenuShade),
        )
    }
    Column(
        // Read while measuring, so that opening the menu doesn't build it again on every frame.
        Modifier.layout { measurable, constraints ->
            val px = width.value.roundToPx()
            val placeable = measurable.measure(constraints.copy(minWidth = px, maxWidth = px))
            layout(px, placeable.height) { placeable.place(0, 0) }
        }.fillMaxHeight()
            .onFocusChanged { menu.hasFocus = it.hasFocus }
            .enterAt(entrance)
            .focusGroup()
            .padding(horizontal = 14.dp, vertical = 28.dp),
        Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Tab.values().forEach { tab ->
            val selected = tab == current
            Focusable(
                // OK does nothing when focus only landed here by itself, such as while a page loads.
                { if (open) onPick(tab) },
                (if (selected) Modifier.focusRequester(entrance) else Modifier).fillMaxWidth(),
                lift = 1f, ring = false,
            ) { hasFocus ->
                val focused = hasFocus && open
                Row(
                    Modifier.fillMaxWidth().height(44.dp).clip(Shapes.Card)
                        .background(if (focused) Palette.Ivory else if (selected && open) Palette.Raised else Color.Transparent)
                        .padding(start = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(tab.icon, if (focused) Palette.Ink else if (selected) Palette.Ivory else Palette.Faint, 20.dp)
                    if (open) {
                        Spacer(Modifier.width(16.dp))
                        Text(tab.label, Type.Label, color = if (focused) Palette.Ink else if (selected) Palette.Ivory else Palette.Soft, maxLines = 1)
                    }
                }
            }
        }
    }
}
