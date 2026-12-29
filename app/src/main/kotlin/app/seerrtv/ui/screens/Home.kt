package app.seerrtv.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.seerrtv.data.DiscoverSlider
import app.seerrtv.data.Genre
import app.seerrtv.data.MediaItem
import app.seerrtv.data.MediaType
import app.seerrtv.data.PagedList
import app.seerrtv.data.Session
import app.seerrtv.data.friendlyMessage
import app.seerrtv.data.mediaList
import app.seerrtv.platform.PivotScroll
import app.seerrtv.ui.AppState
import app.seerrtv.ui.Screen
import app.seerrtv.ui.StackEntry
import app.seerrtv.ui.components.Backdrop
import app.seerrtv.ui.components.BrandCard
import app.seerrtv.ui.components.CacheWindows
import app.seerrtv.ui.components.CardRow
import app.seerrtv.ui.components.Facts
import app.seerrtv.ui.components.GenreCard
import app.seerrtv.ui.components.MediaCard
import app.seerrtv.ui.components.Notice
import app.seerrtv.ui.components.Placeholder
import app.seerrtv.ui.components.RowSize
import app.seerrtv.ui.components.StatusLabel
import app.seerrtv.ui.components.Text
import app.seerrtv.ui.components.mediaStatusLook
import app.seerrtv.ui.components.rememberReturnFocus
import app.seerrtv.ui.theme.Space
import app.seerrtv.ui.theme.Type
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class Brand(val id: Int, val name: String)

/** What the top of the home screen says about the focused card. */
data class Spotlight(
    val title: String,
    val backdropPath: String?,
    val overview: String = "",
    val facts: List<String> = emptyList(),
    val rating: Double = 0.0,
    val item: MediaItem? = null,
)

sealed class HomeRow(val id: String, val title: String) {
    val scroll = LazyListState()

    class Media(id: String, title: String, val list: PagedList<MediaItem>) : HomeRow(id, title)
    class Genres(id: String, title: String, val type: MediaType) : HomeRow(id, title) {
        val genres = mutableStateListOf<Genre>()
        var loaded by mutableStateOf(false)
    }
    class Brands(id: String, title: String, val path: String, val brands: List<Brand>) : HomeRow(id, title)
}

class HomeState(private val session: Session) {
    val rows = mutableStateListOf<HomeRow>()
    val scroll = LazyListState()
    var spotlight by mutableStateOf<Spotlight?>(null)
    var error by mutableStateOf<String?>(null)
    private val genreNames = HashMap<Int, String>()

    /** The first card of the first row that has something in it, once the rows above it have finished loading. */
    val firstKey: String?
        get() {
            for (row in rows) when (row) {
                is HomeRow.Media -> {
                    row.list.items.firstOrNull()?.let { return "${row.id}/${it.key}" }
                    if (!row.list.finished && row.list.error == null) return null
                }
                is HomeRow.Genres -> {
                    row.genres.firstOrNull()?.let { return "${row.id}/${it.id}" }
                    if (!row.loaded) return null
                }
                is HomeRow.Brands -> return "${row.id}/${row.brands.first().id}"
            }
            return null
        }

    suspend fun load() = kotlinx.coroutines.coroutineScope {
        error = null
        launch {
            try {
                (session.api.genres(MediaType.MOVIE) + session.api.genres(MediaType.TV)).forEach { genreNames[it.id] = it.name }
            } catch (_: IOException) {
                // Genre names are a detail; the rows are fine without them.
            }
        }
        val sliders = try {
            session.api.sliders()
        } catch (e: IOException) {
            error = e.friendlyMessage()
            return@coroutineScope
        }
        rows.clear()
        rows.addAll(sliders.filter { it.enabled }.sortedBy { it.order }.mapNotNull(::rowFor))
        rows.forEach { row ->
            launch {
                when (row) {
                    is HomeRow.Media -> row.list.loadMore()
                    is HomeRow.Genres -> try {
                        row.genres.addAll(session.api.genreSlider(row.type))
                    } catch (_: IOException) {
                    } finally {
                        row.loaded = true
                    }
                    is HomeRow.Brands -> Unit
                }
            }
        }
    }

    fun spotlightFor(item: MediaItem) = Spotlight(
        item.title, item.backdropPath, item.overview,
        listOfNotNull(item.year, if (item.type == MediaType.TV) "Series" else "Movie") + item.genreIds.mapNotNull(genreNames::get).take(2),
        item.rating, item,
    )

    /** Follows the order and the custom rows that the server's owner set up for Seerr's own home page. */
    private fun rowFor(slider: DiscoverSlider): HomeRow? {
        val id = "row${slider.type}-${slider.id}"
        val custom = slider.title.orEmpty()
        val data = slider.data.orEmpty()
        fun media(title: String, path: String, vararg query: Pair<String, String>) = HomeRow.Media(id, title, session.mediaList(path, *query))
        fun lookup(title: String, load: suspend () -> List<MediaItem>) = HomeRow.Media(id, title, PagedList({ it.key }) { load() to false })
        val region = data.substringBefore(',')
        val providers = data.substringAfter(',', "")
        return when (slider.type) {
            1 -> lookup("Recently added") {
                session.hydrate(session.api.recentlyAdded().results.mapNotNull { m -> MediaType.of(m.mediaType)?.let { Triple(it, m.tmdbId, m.status) } })
            }
            2 -> lookup("Recent requests") {
                session.hydrate(session.api.requests("all", 20, 0).results.mapNotNull { r ->
                    val media = r.media ?: return@mapNotNull null
                    MediaType.of(r.type ?: media.mediaType)?.let { Triple(it, media.tmdbId, media.status) }
                })
            }
            3 -> lookup("Your watchlist") {
                session.hydrate(session.api.watchlist().results.mapNotNull { w -> MediaType.of(w.mediaType ?: w.type)?.let { Triple(it, w.tmdbId, null) } })
            }
            4 -> media("Trending", "discover/trending")
            5 -> media("Popular movies", "discover/movies")
            6 -> HomeRow.Genres(id, "Movie genres", MediaType.MOVIE)
            7 -> media("Coming to cinemas", "discover/movies", "primaryReleaseDateGte" to today())
            8 -> HomeRow.Brands(id, "Studios", "discover/movies/studio", STUDIOS)
            9 -> media("Popular series", "discover/tv")
            10 -> HomeRow.Genres(id, "Series genres", MediaType.TV)
            11 -> media("Upcoming series", "discover/tv", "firstAirDateGte" to today())
            12 -> HomeRow.Brands(id, "Networks", "discover/tv/network", NETWORKS)
            13 -> media(custom, "discover/movies", "keywords" to data)
            14 -> media(custom, "discover/movies", "genre" to data)
            15 -> media(custom, "discover/tv", "keywords" to data)
            16 -> media(custom, "discover/tv", "genre" to data)
            17 -> media(custom, "search", "query" to data)
            18 -> media(custom, "discover/movies/studio/$data")
            19 -> media(custom, "discover/tv/network/$data")
            20 -> media(custom, "discover/movies", "watchRegion" to region, "watchProviders" to providers)
            21 -> media(custom, "discover/tv", "watchRegion" to region, "watchProviders" to providers)
            else -> null
        }
    }
}

fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

@Composable
fun HomeTab(app: AppState, session: Session, entry: StackEntry, focusAllowed: () -> Boolean) {
    val state = entry.remember("home") { HomeState(session).also { s -> entry.scope.launch { s.load() } } }
    val firstKey by remember(state) { derivedStateOf { state.firstKey } }
    val focus = rememberReturnFocus(entry, firstKey, allowed = focusAllowed)
    val headerPx = with(LocalDensity.current) { RowSize.HeaderHeight.toPx() }

    LaunchedEffect(firstKey) {
        if (state.spotlight == null) (state.rows.firstOrNull { it is HomeRow.Media && it.list.items.isNotEmpty() } as? HomeRow.Media)
            ?.let { state.spotlight = state.spotlightFor(it.list.items.first()) }
    }

    fun focused(key: String, spotlight: Spotlight) {
        focus.remember(key)
        state.spotlight = spotlight
    }

    SpotlightBackdrop(session, state)
    Column(Modifier.fillMaxSize().padding(start = Space.Rail)) {
        Box(Modifier.fillMaxWidth().height(252.dp).padding(start = 20.dp, bottom = 22.dp), Alignment.BottomStart) {
            SpotlightText(session, state)
        }
        val error = state.error
        if (error != null) {
            Notice("The home page didn’t load", error, Modifier.fillMaxWidth().padding(top = 40.dp), "Try again") { entry.scope.launch { state.load() } }
        }
        PivotScroll({ headerPx }) {
            LazyColumn(Modifier.fillMaxSize(), state.scroll, PaddingValues(bottom = 60.dp), cacheWindow = CacheWindows.Column) {
                val visible = state.rows.filterNot { it.isEmpty() }
                itemsIndexed(visible, key = { _, row -> row.id }) { _, row ->
                    when (row) {
                        is HomeRow.Media -> CardRow(row.title, row.scroll, onNearEnd = { entry.scope.launch { row.list.loadMore() } }) {
                            if (row.list.items.isEmpty()) items(7) { Placeholder(Modifier.size(RowSize.PosterWidth, RowSize.PosterHeight)) }
                            itemsIndexed(row.list.items, key = { _, item -> item.key }) { _, item ->
                                val key = "${row.id}/${item.key}"
                                MediaCard(
                                    session, item, { app.push(Screen.Details(item.type, item.id)) },
                                    focus.target(key).width(RowSize.PosterWidth),
                                    onFocus = { focused(key, state.spotlightFor(item)) },
                                )
                            }
                        }
                        is HomeRow.Genres -> CardRow(row.title, row.scroll) {
                            if (row.genres.isEmpty()) items(5) { Placeholder(Modifier.size(200.dp, 112.dp)) }
                            itemsIndexed(row.genres, key = { _, g -> g.id }) { _, genre ->
                                val key = "${row.id}/${genre.id}"
                                val kind = if (row.type == MediaType.TV) "series" else "movies"
                                GenreCard(
                                    session, genre,
                                    { app.push(Screen.Browse("${genre.name} $kind", if (row.type == MediaType.TV) "discover/tv" else "discover/movies", listOf("genre" to "${genre.id}"))) },
                                    focus.target(key).size(200.dp, 112.dp),
                                ) { focused(key, Spotlight(genre.name, genre.backdrops.firstOrNull(), facts = listOf("Browse $kind"))) }
                            }
                        }
                        is HomeRow.Brands -> CardRow(row.title, row.scroll) {
                            itemsIndexed(row.brands, key = { _, b -> b.id }) { _, brand ->
                                val key = "${row.id}/${brand.id}"
                                BrandCard(
                                    brand.name, { app.push(Screen.Browse(brand.name, "${row.path}/${brand.id}")) },
                                    focus.target(key).size(176.dp, 99.dp),
                                ) { focused(key, Spotlight(brand.name, state.spotlight?.backdropPath, facts = listOf(row.title))) }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun HomeRow.isEmpty() = when (this) {
    is HomeRow.Media -> list.items.isEmpty() && (list.finished || list.error != null)
    is HomeRow.Genres -> genres.isEmpty() && loaded
    is HomeRow.Brands -> brands.isEmpty()
}

// The spotlight changes with every move, so only these two read it. Reading it higher up would build the whole page again.
@Composable
private fun SpotlightBackdrop(session: Session, state: HomeState) = Backdrop(session.image(state.spotlight?.backdropPath, "w1280"))

@Composable
private fun SpotlightText(session: Session, state: HomeState) {
    var shown by remember { mutableStateOf(state.spotlight) }
    LaunchedEffect(state.spotlight) {
        // Skips the titles that go by while the viewer holds a direction.
        if (shown != null) delay(80)
        shown = state.spotlight
    }
    val spotlight = shown ?: return
    // Everything keeps its place whatever the title: a longer name grows upwards, and the text always has room for three lines.
    Column(Modifier.widthIn(max = 500.dp), Arrangement.spacedBy(9.dp)) {
        Text(spotlight.title, Type.Hero, maxLines = 2)
        Row(Modifier.height(20.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Facts(spotlight.facts, spotlight.rating)
            spotlight.item?.let { mediaStatusLook(session.statusOf(it)) }?.let { StatusLabel(it) }
        }
        Text(spotlight.overview, Type.Body, maxLines = 3, minLines = 3)
    }
}

private val STUDIOS = listOf(
    Brand(2, "Disney"), Brand(127928, "20th Century"), Brand(34, "Sony Pictures"), Brand(174, "Warner Bros."),
    Brand(33, "Universal"), Brand(4, "Paramount"), Brand(3, "Pixar"), Brand(521, "DreamWorks"),
    Brand(420, "Marvel Studios"), Brand(9993, "DC"), Brand(41077, "A24"),
)

private val NETWORKS = listOf(
    Brand(213, "Netflix"), Brand(2739, "Disney+"), Brand(1024, "Prime Video"), Brand(2552, "Apple TV+"),
    Brand(453, "Hulu"), Brand(49, "HBO"), Brand(4353, "Discovery+"), Brand(2, "ABC"), Brand(19, "FOX"),
    Brand(174, "AMC"), Brand(67, "Showtime"), Brand(318, "Starz"), Brand(71, "The CW"), Brand(6, "NBC"),
    Brand(16, "CBS"), Brand(4330, "Paramount+"), Brand(4, "BBC One"), Brand(56, "Cartoon Network"),
    Brand(80, "Adult Swim"), Brand(13, "Nickelodeon"), Brand(3353, "Peacock"),
)
