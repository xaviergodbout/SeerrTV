package app.seerrtv.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.seerrtv.data.ApiException
import app.seerrtv.data.MediaDetails
import app.seerrtv.data.MediaItem
import app.seerrtv.data.MediaStatus
import app.seerrtv.data.MediaType
import app.seerrtv.data.PagedList
import app.seerrtv.data.Permission
import app.seerrtv.data.PersonDetails
import app.seerrtv.data.PersonItem
import app.seerrtv.data.RequestRules
import app.seerrtv.data.RequestStatus
import app.seerrtv.data.Session
import app.seerrtv.data.friendlyMessage
import app.seerrtv.data.mediaList
import app.seerrtv.data.toMediaItem
import app.seerrtv.platform.PivotScroll
import app.seerrtv.platform.restoreFocus
import app.seerrtv.ui.AppState
import app.seerrtv.ui.Screen
import app.seerrtv.ui.StackEntry
import app.seerrtv.ui.components.Backdrop
import app.seerrtv.ui.components.Button
import app.seerrtv.ui.components.ButtonKind
import app.seerrtv.ui.components.CacheWindows
import app.seerrtv.ui.components.CardRow
import app.seerrtv.ui.components.Facts
import app.seerrtv.ui.components.MediaCard
import app.seerrtv.ui.components.Notice
import app.seerrtv.ui.components.PersonCard
import app.seerrtv.ui.components.Poster
import app.seerrtv.ui.components.RowSize
import app.seerrtv.ui.components.Spinner
import app.seerrtv.ui.components.StatusLabel
import app.seerrtv.ui.components.Text
import app.seerrtv.ui.components.mediaStatusLook
import app.seerrtv.ui.components.rememberReturnFocus
import app.seerrtv.ui.components.tryFocus
import app.seerrtv.ui.theme.Icons
import app.seerrtv.ui.theme.Palette
import app.seerrtv.ui.theme.Space
import app.seerrtv.ui.theme.Type
import java.io.IOException
import kotlinx.coroutines.launch

private val HeaderHeight = 446.dp
private val ButtonsTop = 384.dp

class DetailsState(session: Session, type: MediaType, id: Int) {
    var details by mutableStateOf<MediaDetails?>(null)
    var error by mutableStateOf<String?>(null)
    val scroll = LazyListState()
    val castScroll = LazyListState()
    val recommended = session.mediaList("${type.wire}/$id/recommendations")
    val recommendedScroll = LazyListState()
    val similar = session.mediaList("${type.wire}/$id/similar")
    val similarScroll = LazyListState()

    /** True while focus is on the buttons, which is when the whole header should be in view. */
    var onButtons = true
    val menu = MenuState()
}

private class Action(val key: String, val label: String, val icon: ImageVector, val kind: ButtonKind = ButtonKind.PLAIN, val run: () -> Unit)

/** Where a title page's own content starts, right of the menu. The rows begin at the menu and scroll up to it. */
private val RowEdge = 20.dp

@Composable
fun DetailsScreen(app: AppState, session: Session, entry: StackEntry, screen: Screen.Details) {
    val state = entry.remember("details") {
        DetailsState(session, screen.type, screen.id).also { s ->
            entry.scope.launch { s.recommended.loadMore() }
            entry.scope.launch { s.similar.loadMore() }
        }
    }
    suspend fun load() {
        state.error = null
        try {
            state.details = session.details(screen.type, screen.id)
            // Statuses move on by themselves, so ask again each time the screen is shown.
            state.details = session.details(screen.type, screen.id, fresh = true)
        } catch (e: IOException) {
            when {
                state.details != null -> Unit
                // Seerr answers 404 or 500 when TMDB has no such title, which only another app's link can ask for.
                entry.linked && e is ApiException && e.status in listOf(404, 500) -> {
                    app.open(null)
                    app.show("Seerr couldn’t find that title")
                }
                else -> state.error = e.friendlyMessage()
            }
        }
    }
    LaunchedEffect(Unit) { load() }

    val main = app.mainState()
    val pick = { tab: Tab ->
        main.show(tab)
        app.popToTabs()
    }
    WithMenu(state.menu, main.tab, pick, ready = state.details != null || state.error != null) {
        DetailsContent(app, session, entry, screen, state) { entry.scope.launch { load() } }
    }
}

@Composable
private fun DetailsContent(app: AppState, session: Session, entry: StackEntry, screen: Screen.Details, state: DetailsState, retry: () -> Unit) {
    val details = state.details
    if (details == null) {
        Box(Modifier.fillMaxSize(), Alignment.Center) {
            val error = state.error
            if (error == null) Spinner(36.dp) else Notice("This title didn’t load", error, action = "Try again", onAction = retry)
        }
        return
    }

    val actions = actionsFor(app, session, screen.type, details)
    val first = actions.firstOrNull()?.key ?: details.credits.cast.firstOrNull()?.let { "cast-${it.id}" }
    val focus = rememberReturnFocus(entry, first, has = { key -> !key.startsWith("action-") || actions.any { it.key == key } }, allowed = { !state.menu.open })
    // A button goes away once it has done its job, so hand its focus to the next one.
    LaunchedEffect(actions.map { it.key }) {
        val last = entry.lastFocus ?: return@LaunchedEffect
        if (last.startsWith("action-") && actions.none { it.key == last } && first != null && !state.menu.open) {
            focus.target = first
            withFrameNanos { }
            focus.requester.tryFocus()
        }
    }
    val density = LocalDensity.current

    // Derived, so that scrolling doesn't build the page again on every frame.
    val scrolled by remember(state) { derivedStateOf { state.scroll.firstVisibleItemIndex > 0 || state.scroll.firstVisibleItemScrollOffset > 200 } }
    val dim = animateFloatAsState(if (scrolled) 0.82f else 0f, tween(300))
    Backdrop(session.image(details.backdropPath, "w1280"))
    Box(Modifier.fillMaxSize().drawBehind { if (dim.value > 0f) drawRect(Palette.Ink, alpha = dim.value) })

    val buttonsPx = with(density) { ButtonsTop.toPx() }
    val rowPx = with(density) { (RowSize.HeaderHeight + 40.dp).toPx() }
    PivotScroll({ if (state.onButtons) buttonsPx else rowPx }) {
        LazyColumn(Modifier.fillMaxSize().padding(start = Space.Rail), state.scroll, PaddingValues(bottom = 200.dp), cacheWindow = CacheWindows.Column) {
            item(key = "header") {
                Column(Modifier.height(HeaderHeight).padding(start = RowEdge)) {
                    Column(Modifier.height(ButtonsTop - 22.dp).widthIn(max = 560.dp), Arrangement.spacedBy(11.dp, Alignment.Bottom)) {
                        Text(details.displayTitle, Type.Hero, maxLines = 2)
                        Facts(factsFor(details, screen.type), details.voteAverage)
                        mediaStatusLook(details.mediaInfo?.status ?: MediaStatus.UNKNOWN)?.let { StatusLabel(it) }
                        if (!details.overview.isNullOrBlank()) Text(details.overview, Type.Body, maxLines = 5)
                        maker(details, screen.type)?.let { Text(it, Type.Small, color = Palette.Faint, maxLines = 1) }
                    }
                    Row(
                        Modifier.padding(top = 22.dp).onFocusChanged { state.onButtons = it.hasFocus }.restoreFocus(),
                        Arrangement.spacedBy(14.dp),
                    ) {
                        actions.forEach { action ->
                            Button(action.label, action.run, focus.target(action.key), action.icon, action.kind) { focus.remember(action.key) }
                        }
                    }
                }
            }
            val cast = details.credits.cast.distinctBy { it.id }.take(20)
            if (cast.isNotEmpty()) item(key = "cast") {
                CardRow("Cast", state.castScroll, edge = RowEdge) {
                    itemsIndexed(cast, key = { _, p -> p.id }) { _, person ->
                        val key = "cast-${person.id}"
                        PersonCard(
                            session, PersonItem(person.id, person.name, person.character, person.profilePath),
                            { app.push(Screen.Person(person.id, person.name)) }, focus.target(key).width(104.dp),
                        ) { focus.remember(key) }
                    }
                }
            }
            similarRow(app, session, entry, "If you like this", "more", state.recommended, state.recommendedScroll, focus)
            similarRow(app, session, entry, "Similar titles", "similar", state.similar, state.similarScroll, focus)
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.similarRow(
    app: AppState, session: Session, entry: StackEntry, title: String, id: String,
    list: PagedList<MediaItem>, scroll: LazyListState, focus: app.seerrtv.ui.components.ReturnFocus,
) {
    if (list.items.isEmpty()) return
    item(key = id) {
        CardRow(title, scroll, edge = RowEdge, onNearEnd = { entry.scope.launch { list.loadMore() } }) {
            itemsIndexed(list.items, key = { _, item -> item.key }) { _, item ->
                val key = "$id-${item.key}"
                MediaCard(
                    session, item, { app.push(Screen.Details(item.type, item.id)) },
                    focus.target(key).width(RowSize.PosterWidth), showTitle = true,
                ) { focus.remember(key) }
            }
        }
    }
}

@Composable
private fun actionsFor(app: AppState, session: Session, type: MediaType, details: MediaDetails): List<Action> {
    val settings = session.settings
    val fourK = if (type == MediaType.MOVIE) settings.movie4kEnabled else settings.series4kEnabled
    return buildList {
        val pending = details.mediaInfo?.requests.orEmpty().filter { it.status == RequestStatus.PENDING }
        if (pending.isNotEmpty() && session.user.can(Permission.MANAGE_REQUESTS)) {
            add(Action("action-review", "Review request", Icons.Inbox, ButtonKind.PRIMARY) {
                app.push(Screen.ManageRequest(pending.first().withMedia(details, type), details))
            })
        }
        if (session.user.canRequest(type, false) && RequestRules.canRequest(details, type, false, settings)) {
            val more = type == MediaType.TV && (details.mediaInfo?.status ?: 1) in MediaStatus.PENDING..MediaStatus.AVAILABLE
            add(Action("action-request", if (more) "Request more seasons" else "Request", Icons.Plus, ButtonKind.PRIMARY) {
                app.push(Screen.Request(type, details, false))
            })
        }
        if (fourK && session.user.canRequest(type, true) && RequestRules.canRequest(details, type, true, settings)) {
            add(Action("action-4k", "Request in 4K", Icons.Plus) { app.push(Screen.Request(type, details, true)) })
        }
        if (type == MediaType.TV && details.listedSeasons.isNotEmpty()) {
            add(Action("action-seasons", "Seasons", Icons.Tv) { app.push(Screen.Seasons(details)) })
        }
        if (details.trailers.isNotEmpty()) add(Action("action-trailer", "Trailer", Icons.Play) { app.push(Screen.Trailer(details.trailers)) })
        details.collection?.let { collection ->
            add(Action("action-collection", collection.name, Icons.Layers) { app.push(Screen.Collection(collection.id)) })
        }
    }
}

private fun app.seerrtv.data.MediaRequest.withMedia(details: MediaDetails, type: MediaType) =
    copy(type = this.type ?: type.wire, media = media ?: details.mediaInfo?.copy(requests = emptyList()))

fun factsFor(details: MediaDetails, type: MediaType): List<String> = buildList {
    details.year?.let(::add)
    details.certification?.let(::add)
    if (type == MediaType.MOVIE) {
        details.runtime?.takeIf { it > 0 }?.let { add(if (it >= 60) "${it / 60} h ${it % 60} min" else "$it min") }
    } else {
        val seasons = details.seasons.count { it.seasonNumber > 0 }
        if (seasons > 0) add(if (seasons == 1) "1 season" else "$seasons seasons")
    }
    details.genres.take(3).takeIf { it.isNotEmpty() }?.let { add(it.joinToString(", ") { g -> g.name }) }
}

private fun maker(details: MediaDetails, type: MediaType): String? {
    val names = if (type == MediaType.TV) details.createdBy.map { it.name } else details.credits.crew.filter { it.job == "Director" }.map { it.name }
    if (names.isEmpty()) return null
    return (if (type == MediaType.TV) "Created by " else "Directed by ") + names.take(2).joinToString(" and ")
}

private class PersonState(session: Session, id: Int) {
    var details by mutableStateOf<PersonDetails?>(null)
    val grid = androidx.compose.foundation.lazy.grid.LazyGridState()
    val work = PagedList<MediaItem>({ it.key }) {
        val credits = session.api.credits(id)
        // Best known first. Talk show visits and the like have few votes and end up last.
        (credits.cast + credits.crew).sortedByDescending { it.voteCount }.mapNotNull { it.toMediaItem() } to false
    }
}

@Composable
fun PersonScreen(app: AppState, session: Session, entry: StackEntry, screen: Screen.Person) {
    val state = entry.remember("person") { PersonState(session, screen.id) }
    val focus = rememberReturnFocus(entry, state.work.items.firstOrNull()?.key)
    LaunchedEffect(Unit) {
        if (state.details == null) try {
            state.details = session.api.person(screen.id)
        } catch (_: IOException) {
            // The name and the titles still show.
        }
    }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(290.dp).padding(start = Space.Edge, top = 48.dp), Arrangement.spacedBy(10.dp)) {
            Poster(session.image(state.details?.profilePath, "h632"), screen.name, Modifier.width(150.dp).height(225.dp))
            Text(screen.name, Type.Title, Modifier.padding(top = 6.dp), maxLines = 2)
            val person = state.details
            if (person != null) {
                Text(listOfNotNull(person.birthday?.take(4)?.let { "Born $it" }, person.placeOfBirth).joinToString(", "), Type.Small, maxLines = 2)
                if (!person.biography.isNullOrBlank()) Text(person.biography, Type.Small.copy(lineHeight = Type.Body.lineHeight), Modifier.padding(top = 4.dp), color = Palette.Soft, maxLines = 5)
            }
        }
        MediaGrid(app, session, entry, state.work, state.grid, focus, 5, Modifier.fillMaxWidth(), start = 24.dp, top = 48.dp)
    }
}
