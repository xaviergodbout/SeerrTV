package app.seerrtv.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.seerrtv.data.Genre
import app.seerrtv.data.MediaItem
import app.seerrtv.data.MediaType
import app.seerrtv.data.PagedList
import app.seerrtv.data.Session
import app.seerrtv.data.mediaList
import app.seerrtv.data.toMediaItem
import app.seerrtv.platform.PivotScroll
import app.seerrtv.platform.restoreFocus
import app.seerrtv.ui.AppState
import app.seerrtv.ui.Screen
import app.seerrtv.ui.StackEntry
import app.seerrtv.ui.components.Backdrop
import app.seerrtv.ui.components.CacheWindows
import app.seerrtv.ui.components.Chip
import app.seerrtv.ui.components.MediaCard
import app.seerrtv.ui.components.Notice
import app.seerrtv.ui.components.Placeholder
import app.seerrtv.ui.components.ReturnFocus
import app.seerrtv.ui.components.Spinner
import app.seerrtv.ui.components.Text
import app.seerrtv.ui.components.rememberReturnFocus
import app.seerrtv.ui.theme.Space
import app.seerrtv.ui.theme.Type
import java.io.IOException
import kotlinx.coroutines.launch

private data class Sorting(val label: String, val query: List<Pair<String, String>>)

private fun sortings(type: MediaType): List<Sorting> {
    val date = if (type == MediaType.MOVIE) "primary_release_date" else "first_air_date"
    val dateParameter = if (type == MediaType.MOVIE) "primaryReleaseDate" else "firstAirDate"
    return listOf(
        Sorting("Popular", listOf("sortBy" to "popularity.desc")),
        Sorting("Top rated", listOf("sortBy" to "vote_average.desc", "voteCountGte" to "300")),
        // A minimum of votes keeps out the many entries that were never really released.
        Sorting("Newest", listOf("sortBy" to "$date.desc", "${dateParameter}Lte" to today(), "voteCountGte" to "10")),
        Sorting("Upcoming", listOf("sortBy" to "popularity.desc", "${dateParameter}Gte" to today())),
    )
}

class LibraryState(private val session: Session, private val type: MediaType) {
    val genres = mutableStateListOf<Genre>()
    var sorting by mutableStateOf(0)
        private set
    var genre by mutableStateOf<Int?>(null)
        private set
    var list by mutableStateOf(create())
        private set
    var grid by mutableStateOf(LazyGridState())
        private set
    val chips = LazyListState()

    fun select(sorting: Int = this.sorting, genre: Int? = this.genre) {
        this.sorting = sorting
        this.genre = genre
        list = create()
        grid = LazyGridState()
    }

    suspend fun loadGenres() {
        try {
            genres.addAll(session.api.genres(type))
        } catch (_: IOException) {
            // Sorting still works without genres.
        }
    }

    private fun create(): PagedList<MediaItem> {
        val query = sortings(type)[sorting].query + listOfNotNull(genre?.let { "genre" to "$it" })
        return session.mediaList(if (type == MediaType.MOVIE) "discover/movies" else "discover/tv", *query.toTypedArray())
    }
}

@Composable
fun LibraryTab(app: AppState, session: Session, entry: StackEntry, type: MediaType, focusAllowed: () -> Boolean) {
    val state = entry.remember("library") { LibraryState(session, type).also { s -> entry.scope.launch { s.loadGenres() } } }
    val focus = rememberReturnFocus(entry, "sort0", allowed = focusAllowed)

    Column(Modifier.fillMaxSize().padding(start = Space.Rail)) {
        Text(if (type == MediaType.MOVIE) "Movies" else "Series", Type.Title, Modifier.padding(start = 20.dp, top = 34.dp, bottom = 12.dp))
        val edge = with(LocalDensity.current) { 120.dp.toPx() }
        PivotScroll({ edge }) {
            LazyRow(
                Modifier.fillMaxWidth().height(44.dp).restoreFocus(),
                state.chips,
                PaddingValues(start = 8.dp, end = Space.Edge),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                itemsIndexed(sortings(type), key = { i, _ -> "sort$i" }) { i, sorting ->
                    Chip(sorting.label, state.sorting == i, { state.select(sorting = i) }, focus.target("sort$i")) { focus.remember("sort$i") }
                }
                itemsIndexed(state.genres, key = { _, g -> g.id }) { _, genre ->
                    val key = "genre${genre.id}"
                    val selected = state.genre == genre.id
                    // Pressing the chosen genre again takes it off.
                    Chip(genre.name, selected, { state.select(genre = if (selected) null else genre.id) }, focus.target(key)) { focus.remember(key) }
                }
            }
        }
        MediaGrid(app, session, entry, state.list, state.grid, focus, 6)
    }
}

/** Posters in columns, loading more as the viewer moves down. */
@Composable
fun MediaGrid(
    app: AppState,
    session: Session,
    entry: StackEntry,
    list: PagedList<MediaItem>,
    grid: LazyGridState,
    focus: ReturnFocus,
    columns: Int,
    modifier: Modifier = Modifier,
    start: Dp = 20.dp,
    top: Dp = 18.dp,
    onFocus: (MediaItem) -> Unit = {},
) {
    LaunchedEffect(list) {
        snapshotFlow {
            val layout = grid.layoutInfo
            list.items.size to (list.items.isEmpty() || (layout.visibleItemsInfo.lastOrNull()?.index ?: 0) >= list.items.size - columns * 2)
        }.collect { (_, near) -> if (near && list.error == null) entry.scope.launch { list.loadMore() } }
    }
    val error = list.error
    if (list.items.isEmpty() && error != null) {
        Notice("Nothing loaded", error, Modifier.fillMaxWidth().padding(top = 110.dp), "Try again") { entry.scope.launch { list.loadMore() } }
        return
    }
    if (list.items.isEmpty() && list.finished) {
        Notice("Nothing here", "Seerr has no titles that match.", Modifier.fillMaxWidth().padding(top = 110.dp))
        return
    }
    val pivot = with(LocalDensity.current) { top.toPx() }
    PivotScroll({ pivot }) {
        LazyVerticalGrid(
            GridCells.Fixed(columns),
            modifier.fillMaxSize().restoreFocus(),
            grid,
            PaddingValues(start = start, end = Space.Edge, top = top, bottom = 60.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            cacheWindow = CacheWindows.Grid,
        ) {
            if (list.items.isEmpty()) items(columns * 3) { Placeholder(Modifier.fillMaxWidth().aspectRatio(2f / 3f)) }
            itemsIndexed(list.items, key = { _, item -> item.key }) { _, item ->
                MediaCard(session, item, { app.push(Screen.Details(item.type, item.id)) }, focus.target(item.key), showTitle = true) {
                    focus.remember(item.key)
                    onFocus(item)
                }
            }
            if (list.loading && list.items.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().padding(20.dp), Alignment.Center) { Spinner() }
            }
        }
    }
}

private class GridState(val list: PagedList<MediaItem>) {
    val grid = LazyGridState()
    var backdrop by mutableStateOf<String?>(null)
}

/** One genre, studio or network. */
@Composable
fun BrowseScreen(app: AppState, session: Session, entry: StackEntry, screen: Screen.Browse) {
    val state = entry.remember("browse") { GridState(session.mediaList(screen.path, *screen.query.toTypedArray())) }
    val focus = rememberReturnFocus(entry, state.list.items.firstOrNull()?.key)
    TitledGrid(app, session, entry, screen.title, null, state, focus)
}

@Composable
fun CollectionScreen(app: AppState, session: Session, entry: StackEntry, screen: Screen.Collection) {
    var title by entry.remember("title") { mutableStateOf("") }
    var overview by entry.remember("overview") { mutableStateOf<String?>(null) }
    val state = entry.remember("collection") {
        lateinit var state: GridState
        state = GridState(PagedList({ it.key }) {
            val collection = session.api.collection(screen.id)
            title = collection.name
            overview = collection.overview
            state.backdrop = collection.backdropPath
            collection.parts.sortedBy { it.releaseDate?.ifBlank { null } ?: "9999" }.mapNotNull { it.toMediaItem() } to false
        })
        state
    }
    val focus = rememberReturnFocus(entry, state.list.items.firstOrNull()?.key)
    TitledGrid(app, session, entry, title, overview, state, focus)
}

@Composable
private fun TitledGrid(app: AppState, session: Session, entry: StackEntry, title: String, detail: String?, state: GridState, focus: ReturnFocus) {
    Backdrop(session.image(state.backdrop ?: state.list.items.firstOrNull()?.backdropPath, "w1280"))
    Column(Modifier.fillMaxSize()) {
        Text(title, Type.Title, Modifier.padding(start = Space.Edge, top = 40.dp), maxLines = 1)
        if (!detail.isNullOrBlank()) Text(detail, Type.Body, Modifier.padding(start = Space.Edge, top = 6.dp).widthIn(max = 560.dp), maxLines = 2)
        MediaGrid(app, session, entry, state.list, state.grid, focus, 7, start = Space.Edge, top = 24.dp) { state.backdrop = it.backdropPath }
    }
}
