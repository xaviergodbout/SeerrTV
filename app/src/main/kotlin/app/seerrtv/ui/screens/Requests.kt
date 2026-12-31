package app.seerrtv.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.seerrtv.data.AnimeChoice
import app.seerrtv.data.MediaDetails
import app.seerrtv.data.MediaRequest
import app.seerrtv.data.MediaStatus
import app.seerrtv.data.MediaType
import app.seerrtv.data.PagedList
import app.seerrtv.data.Permission
import app.seerrtv.data.Quota
import app.seerrtv.data.RequestStatus
import app.seerrtv.data.Session
import app.seerrtv.data.friendlyMessage
import app.seerrtv.platform.AppVersion
import app.seerrtv.platform.PivotScroll
import app.seerrtv.platform.restoreFocus
import app.seerrtv.ui.AppState
import app.seerrtv.ui.Screen
import app.seerrtv.ui.StackEntry
import app.seerrtv.ui.UpdateStatus
import app.seerrtv.ui.Updates
import app.seerrtv.ui.components.Backdrop
import app.seerrtv.ui.components.Button
import app.seerrtv.ui.components.ButtonKind
import app.seerrtv.ui.components.Chip
import app.seerrtv.ui.components.Focusable
import app.seerrtv.ui.components.Notice
import app.seerrtv.ui.components.Placeholder
import app.seerrtv.ui.components.Poster
import app.seerrtv.ui.components.ReturnFocus
import app.seerrtv.ui.components.StatusLabel
import app.seerrtv.ui.components.Text
import app.seerrtv.ui.components.focusOnce
import app.seerrtv.ui.components.rememberReturnFocus
import app.seerrtv.ui.components.requestStatusLook
import app.seerrtv.ui.theme.Icons
import app.seerrtv.ui.theme.Palette
import app.seerrtv.ui.theme.Shapes
import app.seerrtv.ui.theme.Space
import app.seerrtv.ui.theme.Type
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.io.IOException
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

data class RequestEntry(val request: MediaRequest, val details: MediaDetails)

private val FILTERS = listOf("all" to "All", "pending" to "Waiting", "approved" to "Approved", "available" to "Available", "failed" to "Failed")
private const val PAGE = 15

class RequestsState(private val session: Session) {
    var filter by mutableStateOf("all")
        private set
    var list by mutableStateOf(create())
        private set
    var scroll by mutableStateOf(LazyListState())
        private set
    var version = 0

    fun select(filter: String) {
        this.filter = filter
        list = create()
        scroll = LazyListState()
    }

    private fun create() = PagedList<RequestEntry>({ it.request.id }) { page ->
        val answer = session.api.requests(filter, PAGE, (page - 1) * PAGE)
        coroutineScope {
            answer.results.map { request ->
                async {
                    val type = request.mediaType ?: return@async null
                    val id = request.media?.tmdbId ?: return@async null
                    val details = try {
                        session.details(type, id)
                    } catch (_: IOException) {
                        MediaDetails(id, title = "Title unavailable") // Still listed, so that it can be managed.
                    }
                    RequestEntry(request, details)
                }
            }.awaitAll().filterNotNull()
        } to (page * PAGE < answer.pageInfo.results)
    }
}

val MediaRequest.mediaType: MediaType? get() = MediaType.of(type ?: media?.mediaType)

@Composable
fun RequestsTab(app: AppState, session: Session, entry: StackEntry, focusAllowed: () -> Boolean) {
    val state = entry.remember("requests") { RequestsState(session).also { it.version = app.requestsVersion } }
    // While the list reloads there is nothing to return to, so focus waits for it.
    val loaded = state.list.items.isNotEmpty() || state.list.finished || state.list.error != null
    val focus = rememberReturnFocus(
        entry, if (loaded) "filter-all" else null,
        has = { key -> key.startsWith("filter-") || state.list.items.any { "request-${it.request.id}" == key } },
        allowed = focusAllowed,
    )

    LaunchedEffect(app.requestsVersion) {
        if (state.version != app.requestsVersion) {
            state.version = app.requestsVersion
            state.select(state.filter)
        }
    }
    val list = state.list
    LaunchedEffect(list) {
        snapshotFlow { list.items.isEmpty() || (state.scroll.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= list.items.size - 4 }
            .collect { if (it) entry.scope.launch { list.loadMore() } }
    }

    Column(Modifier.fillMaxSize().padding(start = Space.Rail)) {
        Text("Requests", Type.Title, Modifier.padding(start = 20.dp, top = 34.dp, bottom = 12.dp))
        Row(Modifier.padding(start = 8.dp).restoreFocus(), Arrangement.spacedBy(2.dp)) {
            FILTERS.forEach { (id, label) ->
                Chip(label, state.filter == id, { state.select(id) }, focus.target("filter-$id")) { focus.remember("filter-$id") }
            }
        }
        val error = list.error
        when {
            list.items.isEmpty() && error != null ->
                Notice("Requests didn’t load", error, Modifier.fillMaxWidth().padding(top = 110.dp), "Try again") { entry.scope.launch { list.loadMore() } }
            list.items.isEmpty() && list.finished ->
                Notice("No requests here", "Titles you ask for show up in this list.", Modifier.fillMaxWidth().padding(top = 110.dp))
            else -> {
                val pivot = with(LocalDensity.current) { 110.dp.toPx() }
                PivotScroll({ pivot }) {
                    LazyColumn(
                        Modifier.fillMaxSize().restoreFocus(), state.scroll,
                        PaddingValues(start = 20.dp, end = Space.Edge, top = 16.dp, bottom = 60.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (list.items.isEmpty()) items(6) { Placeholder(Modifier.fillMaxWidth().height(84.dp)) }
                        itemsIndexed(list.items, key = { _, e -> e.request.id }) { _, item ->
                            val key = "request-${item.request.id}"
                            RequestRow(session, item, focus.target(key), { focus.remember(key) }) { app.push(Screen.ManageRequest(item.request, item.details)) }
                        }
                    }
                }
            }
        }
    }
}

private fun mediaStatus(request: MediaRequest) = request.media?.status(request.is4k) ?: MediaStatus.UNKNOWN

private fun describe(request: MediaRequest): String = listOfNotNull(
    request.requestedBy?.name,
    request.createdAt?.let(::ago),
    request.seasons.map { it.seasonNumber }.sorted().takeIf { it.isNotEmpty() }?.let { numbers ->
        if (numbers.size == 1) "season ${numbers.first()}"
        else if (numbers.size == 2) "seasons ${numbers.first()} and ${numbers.last()}"
        else if (numbers.last() - numbers.first() == numbers.size - 1) "seasons ${numbers.first()} to ${numbers.last()}"
        else "seasons ${numbers.joinToString(", ")}"
    },
    if (request.is4k) "4K" else null,
).joinToString(", ")

@Composable
private fun RequestRow(session: Session, item: RequestEntry, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    Focusable(onClick, modifier.fillMaxWidth(), lift = 1.01f, onFocus = onFocus) { focused ->
        Row(
            Modifier.fillMaxWidth().height(84.dp).clip(Shapes.Card).background(if (focused) Palette.Raised else Palette.Surface),
            Arrangement.spacedBy(18.dp), Alignment.CenterVertically,
        ) {
            Poster(session.image(item.details.posterPath, "w185"), "", Modifier.size(56.dp, 84.dp))
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                Text(item.details.displayTitle, Type.Heading, maxLines = 1)
                Text(describe(item.request), Type.Small, maxLines = 1)
            }
            StatusLabel(requestStatusLook(item.request.status, mediaStatus(item.request)), Modifier.padding(end = 22.dp))
        }
    }
}

/** One request, with whatever this person may do about it. */
@Composable
fun ManageRequestScreen(app: AppState, session: Session, screen: Screen.ManageRequest) {
    val request = screen.request
    val details = screen.details
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirming by remember { mutableStateOf(false) }
    val manages = session.user.can(Permission.MANAGE_REQUESTS)
    val pending = request.status == RequestStatus.PENDING
    val mine = request.requestedBy?.id == session.user.id

    fun act(name: String, done: String, action: suspend () -> Unit) {
        if (busy != null) return
        busy = name
        error = null
        scope.launch {
            try {
                action()
                request.mediaType?.let { refresh(session, it, details.id) }
                app.requestsChanged()
                app.show(done)
                app.pop()
            } catch (e: IOException) {
                error = e.friendlyMessage()
            } finally {
                busy = null
            }
        }
    }

    Backdrop(session.image(details.backdropPath, "w1280"))
    Row(Modifier.fillMaxSize().padding(horizontal = 64.dp), Arrangement.spacedBy(40.dp), Alignment.CenterVertically) {
        Poster(session.image(details.posterPath, "w500"), details.displayTitle, Modifier.size(200.dp, 300.dp))
        Column(Modifier.weight(1f), Arrangement.spacedBy(12.dp)) {
            StatusLabel(requestStatusLook(request.status, mediaStatus(request)))
            Text(details.displayTitle, Type.Hero, maxLines = 2)
            Text("Requested by ${describe(request)}")
            error?.let { Text(it, Type.Label, color = Palette.Coral) }
            Row(Modifier.padding(top = 14.dp), Arrangement.spacedBy(14.dp)) {
                if (confirming) {
                    val label = if (pending) "Cancel this request" else "Delete this request"
                    Button("Keep it", { confirming = false }, Modifier.focusOnce("keep"))
                    Button(label, { act("delete", "Request removed") { session.api.deleteRequest(request.id) } }, icon = Icons.X, kind = ButtonKind.DANGER, busy = busy == "delete")
                } else {
                    if (manages && pending) {
                        Button("Approve", { act("approve", "Request approved") { session.api.setRequestStatus(request.id, true) } }, Modifier.focusOnce(), Icons.ThumbsUp, ButtonKind.PRIMARY, busy = busy == "approve")
                        Button("Decline", { act("decline", "Request declined") { session.api.setRequestStatus(request.id, false) } }, icon = Icons.ThumbsDown, busy = busy == "decline")
                    }
                    request.mediaType?.let { type ->
                        Button("Open title", { app.push(Screen.Details(type, details.id)) }, if (manages && pending) Modifier else Modifier.focusOnce(), if (type == MediaType.TV) Icons.Tv else Icons.Film)
                    }
                    if (manages || mine && pending) Button(if (pending) "Cancel request" else "Delete request", { confirming = true }, icon = Icons.X)
                }
            }
        }
    }
}

/** "3 days ago" for one of Seerr's timestamps. */
fun ago(timestamp: String, now: Long = System.currentTimeMillis()): String? {
    val time = try {
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(timestamp)?.time
    } catch (_: ParseException) {
        null
    } ?: return null
    val minutes = (now - time) / 60_000
    fun of(count: Long, unit: String) = if (count == 1L) "1 $unit ago" else "$count ${unit}s ago"
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> of(minutes, "minute")
        minutes < 48 * 60 -> of(minutes / 60, "hour")
        minutes < 60 * 24 * 60 -> of(minutes / (24 * 60), "day")
        else -> of(minutes / (30 * 24 * 60), "month")
    }
}

/** The tabs whose lists follow the anime setting. */
private val BrowsingTabs = listOf(Tab.HOME, Tab.MOVIES, Tab.SERIES, Tab.SEARCH).map { it.name }

@Composable
fun SettingsTab(app: AppState, session: Session, entry: StackEntry, focusAllowed: () -> Boolean) {
    var quota by remember { mutableStateOf<Quota?>(null) }
    var version by remember { mutableStateOf<String?>(null) }
    var anime by remember { mutableStateOf(session.anime) }
    val focus = rememberReturnFocus(entry, "anime-${session.anime.saved}", allowed = focusAllowed)
    LaunchedEffect(Unit) {
        try {
            version = session.api.status().version
            quota = session.api.quota(session.user.id)
        } catch (_: IOException) {
            // These lines are left out.
        }
    }
    Column(Modifier.fillMaxHeight().padding(start = Space.Rail + 20.dp, end = Space.Edge), Arrangement.spacedBy(26.dp, Alignment.CenterVertically)) {
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(72.dp).clip(CircleShape).background(Palette.Indigo), Alignment.Center) {
                Text(session.user.name.take(1).uppercase(), Type.Title, color = Palette.Ink)
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(session.user.name, Type.Title, maxLines = 1)
                Text(if (session.user.requestCount == 1) "1 request so far" else "${session.user.requestCount} requests so far")
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Fact("Server", session.api.baseUrl.toString().trimEnd('/'))
            version?.let { Fact("Seerr version", it) }
            Fact("App version", AppVersion)
            quota?.movie?.let(::quotaText)?.let { Fact("Movies", it) }
            quota?.tv?.let(::quotaText)?.let { Fact("Seasons", it) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(40.dp)) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
                Text("Anime", Type.Heading)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AnimeChoice.entries.forEach { choice ->
                        val key = "anime-${choice.saved}"
                        Chip(choice.label, choice == anime, {
                            anime = choice
                            app.chooseAnime(choice, BrowsingTabs)
                        }, focus.target(key), onFocus = { focus.remember(key) })
                    }
                }
                Text(anime.detail, Type.Small, minLines = 3)
            }
            UpdateSettings(app.updates, focus, Modifier.weight(1f))
        }
        Button("Sign out", app::signOut, focus.target("sign-out"), Icons.LogOut)
    }
}

/** Whether updates go in by themselves, and what there is to do about them now. */
@Composable
private fun UpdateSettings(updates: Updates, focus: ReturnFocus, modifier: Modifier) {
    val status = updates.status
    fun at(key: String) = focus.target(key)
    Column(modifier, Arrangement.spacedBy(8.dp)) {
        Text("Automatic updates", Type.Heading)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("On" to true, "Off" to false).forEach { (label, on) ->
                val key = "updates-$label"
                Chip(label, updates.automatic == on, { updates.chooseAutomatic(on) }, at(key)) { focus.remember(key) }
            }
        }
        Text(updateText(status, updates), Type.Small, minLines = 3)
        // One button that changes its words, so that focus stays on it while an update moves along.
        Button(
            when (status) {
                is UpdateStatus.Available -> "Update to ${status.update.version}"
                is UpdateStatus.Checking -> "Checking"
                is UpdateStatus.Downloading -> "Downloading ${(status.progress * 100).toInt()}%"
                is UpdateStatus.Installing -> "Installing"
                else -> "Check for updates"
            },
            { if (status is UpdateStatus.Available) updates.install(status.update) else updates.check() },
            at("updates-go"),
            if (status is UpdateStatus.Available) Icons.Download else Icons.RefreshCw,
            if (status is UpdateStatus.Available) ButtonKind.PRIMARY else ButtonKind.PLAIN,
            busy = status is UpdateStatus.Checking || status is UpdateStatus.Downloading || status is UpdateStatus.Installing,
            onFocus = { focus.remember("updates-go") },
        )
    }
}

private fun updateText(status: UpdateStatus, updates: Updates): String = when (status) {
    is UpdateStatus.Available -> status.problem ?: "Version ${status.update.version} is out. ${
        if (updates.automatic && !updates.allowed) "SeerrTV still needs permission to install it. Choose On again, or use the button."
        else if (updates.goesByItself(status.update)) "It goes in once you leave the app, or right away with the button."
        else "The app closes when it updates. Open it again afterwards."
    }"
    is UpdateStatus.Downloading, is UpdateStatus.Installing -> "The app closes when it updates. Open it again afterwards."
    is UpdateStatus.Failed -> status.message
    is UpdateStatus.UpToDate -> "You have the newest version."
    else -> when {
        updates.automatic && !updates.allowed -> "SeerrTV still needs permission to install apps. Choose On again to allow it."
        !updates.automatic -> "SeerrTV tells you when there is a new version."
        updates.silent -> "New versions go in once you leave the app."
        else -> "This TV asks you to confirm each update, so SeerrTV tells you when there is one."
    }
}

@Composable
private fun Fact(label: String, value: String) = Row {
    Text(label, Type.Body, Modifier.width(140.dp), color = Palette.Faint)
    Text(value, Type.Body, color = Palette.Ivory, maxLines = 1)
}
