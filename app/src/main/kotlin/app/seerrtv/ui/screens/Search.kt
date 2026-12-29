@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package app.seerrtv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.seerrtv.data.MediaItem
import app.seerrtv.data.MediaType
import app.seerrtv.data.PagedList
import app.seerrtv.data.PersonItem
import app.seerrtv.data.SearchResult
import app.seerrtv.data.Session
import app.seerrtv.data.toMediaItem
import app.seerrtv.platform.PivotScroll
import app.seerrtv.platform.restoreFocus
import app.seerrtv.ui.AppState
import app.seerrtv.ui.Screen
import app.seerrtv.ui.StackEntry
import app.seerrtv.ui.components.CacheWindows
import app.seerrtv.ui.components.Focusable
import app.seerrtv.ui.components.Icon
import app.seerrtv.ui.components.MediaCard
import app.seerrtv.ui.components.Notice
import app.seerrtv.ui.components.PersonCard
import app.seerrtv.ui.components.Spinner
import app.seerrtv.ui.components.Text
import app.seerrtv.ui.components.TextInput
import app.seerrtv.ui.components.rememberReturnFocus
import app.seerrtv.ui.theme.Icons
import app.seerrtv.ui.theme.Palette
import app.seerrtv.ui.theme.Shapes
import app.seerrtv.ui.theme.Space
import app.seerrtv.ui.theme.Type
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class SearchState(private val session: Session) {
    var query by mutableStateOf("")
    var results by mutableStateOf(listFor(""))
        private set
    var grid by mutableStateOf(LazyGridState())
        private set

    /** The query that [results] answers. */
    var answered by mutableStateOf("")
        private set

    suspend fun follow() = snapshotFlow { query.trim() }.collectLatest { text ->
        if (text == answered && results.items.isNotEmpty()) return@collectLatest
        if (text.isNotEmpty()) delay(450)
        // Old results stay up until the new ones are in.
        val next = listFor(text)
        next.loadMore()
        results = next
        grid = LazyGridState()
        answered = text
    }

    private fun listFor(text: String) = PagedList<SearchResult>({ "${it.mediaType}-${it.id}" }) { page ->
        val found = if (text.isEmpty()) session.api.results("discover/trending", page) else session.api.search(text, page)
        // Someone who types a name wants to find it, so only the suggestions follow the anime setting.
        (if (text.isEmpty()) found.results.filter(session.anime::shows) else found.results) to (page < found.totalPages)
    }
}

private const val KEYS = "abcdefghijklmnopqrstuvwxyz1234567890"

@Composable
fun SearchTab(app: AppState, session: Session, entry: StackEntry, focusAllowed: () -> Boolean) {
    val state = entry.remember("search") { SearchState(session).also { s -> entry.scope.launch { s.follow() } } }
    val focus = rememberReturnFocus(entry, "key-a", allowed = focusAllowed)

    Row(Modifier.fillMaxSize().padding(start = Space.Rail)) {
        Column(Modifier.width(270.dp).fillMaxHeight().padding(start = 20.dp, top = 34.dp), Arrangement.spacedBy(14.dp)) {
            TextInput(state.query, { state.query = it }, "Search movies, series and people", hint = "Title or name", last = true)
            Column(Modifier.focusGroup(), Arrangement.spacedBy(5.dp)) {
                KEYS.chunked(6).forEach { line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        line.forEach { char ->
                            LetterKey("$char", null, focus.target("key-$char").width(37.dp), { focus.remember("key-$char") }) { state.query += char }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    LetterKey("Space", null, focus.target("key-space").width(79.dp), { focus.remember("key-space") }) {
                        if (state.query.isNotEmpty() && !state.query.endsWith(' ')) state.query += ' '
                    }
                    LetterKey("", Icons.Delete, focus.target("key-delete").width(79.dp), { focus.remember("key-delete") }) { state.query = state.query.dropLast(1) }
                    LetterKey("Clear", null, focus.target("key-clear").width(79.dp), { focus.remember("key-clear") }) { state.query = "" }
                }
            }
        }
        Column(Modifier.fillMaxSize().padding(start = 22.dp)) {
            val waiting = state.query.trim() != state.answered || state.results.items.isEmpty() && state.results.loading
            Row(Modifier.padding(start = 10.dp, top = 38.dp).height(26.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Text(if (state.answered.isEmpty()) "Trending now" else "Results for “${state.answered}”", Type.Heading, maxLines = 1)
                if (waiting) Spinner(14.dp)
            }
            val error = state.results.error
            when {
                state.results.items.isNotEmpty() -> Results(app, session, entry, state, focus)
                error != null -> Notice("Search didn’t work", error, Modifier.fillMaxWidth().padding(top = 110.dp))
                state.results.finished && !waiting ->
                    Notice("No matches", "Check the spelling, or try fewer letters.", Modifier.fillMaxWidth().padding(top = 110.dp))
            }
        }
    }
}

@Composable
private fun Results(app: AppState, session: Session, entry: StackEntry, state: SearchState, focus: app.seerrtv.ui.components.ReturnFocus) {
    val list = state.results
    val grid = state.grid
    LaunchedEffect(list) {
        snapshotFlow { list.items.size to ((grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= list.items.size - 8) }
            .collect { (_, near) -> if (near) entry.scope.launch { list.loadMore() } }
    }
    val pivot = with(LocalDensity.current) { 14.dp.toPx() }
    PivotScroll({ pivot }) {
        LazyVerticalGrid(
            GridCells.Fixed(4),
            Modifier.fillMaxSize().restoreFocus(),
            grid,
            PaddingValues(start = 10.dp, end = Space.Edge, top = 14.dp, bottom = 60.dp),
            cacheWindow = CacheWindows.Grid,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            itemsIndexed(list.items, key = { _, r -> "${r.mediaType}-${r.id}" }) { _, result ->
                val key = "${result.mediaType}-${result.id}"
                val target = focus.target(key)
                val media = result.toMediaItem()
                when {
                    media != null -> MediaCard(session, media, { app.push(Screen.Details(media.type, media.id)) }, target, showTitle = true) { focus.remember(key) }
                    result.mediaType == "person" -> PersonCard(
                        session, PersonItem(result.id, result.name.orEmpty(), "Person", result.profilePath),
                        { app.push(Screen.Person(result.id, result.name.orEmpty())) }, target.padding(top = 12.dp),
                    ) { focus.remember(key) }
                    else -> MediaCard(
                        session,
                        MediaItem(result.id, MediaType.MOVIE, result.title ?: result.name.orEmpty(), posterPath = result.posterPath, caption = "Collection"),
                        { app.push(Screen.Collection(result.id)) }, target, showTitle = true,
                    ) { focus.remember(key) }
                }
            }
        }
    }
}

@Composable
private fun LetterKey(label: String, icon: ImageVector?, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    Focusable(onClick, modifier, lift = 1.08f, ring = false, onFocus = onFocus) { focused ->
        Box(
            Modifier.fillMaxWidth().height(37.dp).clip(Shapes.Card).background(if (focused) Palette.Ivory else Palette.Surface),
            Alignment.Center,
        ) {
            val ink = if (focused) Palette.Ink else Palette.Ivory
            if (icon != null) Icon(icon, ink) else Text(label, Type.Label, color = ink)
        }
    }
}
