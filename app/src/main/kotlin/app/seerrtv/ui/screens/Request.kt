package app.seerrtv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.seerrtv.data.MediaType
import app.seerrtv.data.Permission
import app.seerrtv.data.QuotaStatus
import app.seerrtv.data.RequestBody
import app.seerrtv.data.RequestRules
import app.seerrtv.data.RequestStatus
import app.seerrtv.data.SeasonOption
import app.seerrtv.data.SeasonState
import app.seerrtv.data.ServiceDetails
import app.seerrtv.data.ServiceServer
import app.seerrtv.data.Session
import app.seerrtv.data.friendlyMessage
import app.seerrtv.ui.AppState
import app.seerrtv.ui.Screen
import app.seerrtv.ui.components.Backdrop
import app.seerrtv.ui.components.Button
import app.seerrtv.ui.components.ButtonKind
import app.seerrtv.ui.components.Focusable
import app.seerrtv.ui.components.Icon
import app.seerrtv.ui.components.Poster
import app.seerrtv.ui.components.StatusLabel
import app.seerrtv.ui.components.StatusLook
import app.seerrtv.ui.components.Text
import app.seerrtv.ui.components.focusOnce
import app.seerrtv.ui.theme.Icons
import app.seerrtv.ui.theme.Palette
import app.seerrtv.ui.theme.Shapes
import app.seerrtv.ui.theme.Space
import app.seerrtv.ui.theme.Type
import kotlinx.coroutines.launch
import java.io.IOException

/** Which server, quality and folder to use. Only people whose account allows it see these choices. */
private class Advanced {
    var servers by mutableStateOf<List<ServiceServer>>(emptyList())
    var details by mutableStateOf<ServiceDetails?>(null)
    var profileId by mutableStateOf<Int?>(null)
    var folder by mutableStateOf<String?>(null)

    fun use(service: ServiceDetails) {
        details = service
        profileId = service.server.activeProfileId
        folder = service.server.activeDirectory
    }
}

@Composable
fun RequestScreen(app: AppState, session: Session, screen: Screen.Request) {
    val details = screen.details
    val isTv = screen.type == MediaType.TV
    val scope = rememberCoroutineScope()
    val options = remember { if (isTv) RequestRules.seasonOptions(details, screen.is4k, session.settings) else emptyList() }
    val open = remember { options.filter { it.state == SeasonState.REQUESTABLE }.map { it.season.seasonNumber } }
    // One season is asked for in one press. With several, the viewer says which.
    val chosen = remember { mutableStateListOf<Int>().also { if (open.size == 1 || !session.settings.partialRequestsEnabled) it.addAll(open) } }
    val advanced = remember { Advanced() }
    var quota by remember { mutableStateOf<QuotaStatus?>(null) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        launch {
            try {
                quota = session.api.quota(session.user.id).let { if (isTv) it.tv else it.movie }
            } catch (_: IOException) {
                // The server checks the quota anyway.
            }
        }
        if (session.user.can(Permission.REQUEST_ADVANCED, Permission.MANAGE_REQUESTS)) try {
            val servers = session.api.services(screen.type).filter { it.is4k == screen.is4k }
            (servers.firstOrNull { it.isDefault } ?: servers.firstOrNull())?.let {
                advanced.use(session.api.service(screen.type, it.id))
                advanced.servers = servers
            }
        } catch (_: IOException) {
            // Without these choices, Seerr uses its defaults.
        }
    }

    fun send() {
        if (sending) return
        if (isTv && chosen.isEmpty()) {
            error = "Choose at least one season."
            return
        }
        sending = true
        error = null
        scope.launch {
            try {
                val request = session.api.createRequest(
                    RequestBody(
                        mediaType = screen.type.wire,
                        mediaId = details.id,
                        tvdbId = if (isTv) details.externalIds.tvdbId else null,
                        seasons = if (isTv) chosen.sorted() else null,
                        is4k = screen.is4k,
                        serverId = advanced.details?.server?.id,
                        profileId = advanced.profileId,
                        rootFolder = advanced.folder,
                    ),
                )
                refresh(session, screen.type, details.id)
                app.requestsChanged()
                app.show(if (request.status == RequestStatus.PENDING) "Request sent for approval" else "Request sent and approved")
                app.pop()
            } catch (e: IOException) {
                error = e.friendlyMessage()
            } finally {
                sending = false
            }
        }
    }

    Backdrop(session.image(details.backdropPath, "w1280"))
    Box(Modifier.fillMaxSize().background(Palette.Ink.copy(alpha = 0.72f)))
    Row(Modifier.fillMaxSize().padding(horizontal = 64.dp, vertical = 44.dp), Arrangement.spacedBy(48.dp)) {
        Column(Modifier.width(280.dp).fillMaxHeight(), Arrangement.Center) {
            Poster(session.image(details.posterPath, "w500"), details.displayTitle, Modifier.size(150.dp, 225.dp))
            Text(details.displayTitle, Type.Title, Modifier.padding(top = 18.dp), maxLines = 3)
            Text(listOfNotNull(details.year, if (screen.is4k) "4K" else null).joinToString(", "), Type.Small, Modifier.padding(top = 4.dp))
            quota?.let(::quotaText)?.let { Text(it, Type.Small, Modifier.padding(top = 12.dp), color = if (quota?.restricted == true) Palette.Coral else Palette.Soft) }
        }
        Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
            Text(if (isTv) "Which seasons would you like?" else "Request this movie?", Type.Title)
            if (isTv) SeasonPicker(options, open, chosen, session.settings.partialRequestsEnabled, Modifier.weight(1f, fill = false))
            else if (advanced.servers.isEmpty()) Text("It will be added to the library once it’s approved and downloaded.")
            AdvancedChoices(session, screen.type, advanced)
            error?.let { Text(it, Type.Label, color = Palette.Coral) }
            Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(14.dp)) {
                val label = when {
                    !isTv -> "Send request"
                    chosen.isEmpty() -> "Choose seasons"
                    chosen.size == 1 -> "Request 1 season"
                    else -> "Request ${chosen.size} seasons"
                }
                Button(
                    label, ::send, if (isTv && open.size > 1 && session.settings.partialRequestsEnabled) Modifier else Modifier.focusOnce(), Icons.Check, ButtonKind.PRIMARY,
                    enabled = !isTv || chosen.isNotEmpty(), busy = sending,
                )
                Button("Cancel", { app.pop() })
            }
        }
    }
}

/** Brings every card and screen that shows this title up to date. */
suspend fun refresh(session: Session, type: MediaType, id: Int) {
    try {
        session.details(type, id, fresh = true)
    } catch (_: IOException) {
        // The request itself went through. The new status shows the next time the title loads.
    }
}

fun quotaText(quota: QuotaStatus): String? {
    val limit = quota.limit?.takeIf { it > 0 } ?: return null
    val left = (quota.remaining ?: (limit - quota.used)).coerceAtLeast(0)
    val period = quota.days?.let { if (it == 1) " today" else " in this $it-day period" }.orEmpty()
    return if (left == 0) "You’ve used all $limit requests$period." else "$left of $limit requests left$period."
}

@Composable
private fun SeasonPicker(options: List<SeasonOption>, open: List<Int>, chosen: MutableList<Int>, choosable: Boolean, modifier: Modifier) {
    LazyColumn(modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (choosable && open.size > 1) item(key = "all") {
            val all = chosen.size == open.size
            SeasonRow("All seasons", "${open.size} to request", all, null, Modifier.focusOnce()) {
                chosen.clear()
                if (!all) chosen.addAll(open)
            }
        }
        items(options, key = { it.season.seasonNumber }) { option ->
            val number = option.season.seasonNumber
            val look = when (option.state) {
                SeasonState.AVAILABLE -> StatusLook("Available", Icons.Check, Palette.Green)
                SeasonState.PARTIAL -> StatusLook("Partly available", Icons.Layers, Palette.Green)
                SeasonState.REQUESTED -> StatusLook("Requested", Icons.Clock, Palette.Indigo)
                SeasonState.REQUESTABLE -> null
            }
            val episodes = option.season.episodeCount
            SeasonRow(
                if (number == 0) "Specials" else "Season $number",
                listOfNotNull(if (episodes == 1) "1 episode" else "$episodes episodes", option.season.airDate?.take(4)?.ifBlank { null }).joinToString(", "),
                number in chosen, look,
            ) { if (look == null && choosable) { if (number in chosen) chosen.remove(number) else chosen.add(number) } }
        }
    }
}

@Composable
private fun SeasonRow(title: String, detail: String, checked: Boolean, look: StatusLook?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Focusable(onClick, modifier.fillMaxWidth().padding(horizontal = 6.dp), lift = 1.015f, ring = false) { focused ->
        val ink = if (focused) Palette.Ink else Palette.Ivory
        Row(
            Modifier.fillMaxWidth().height(46.dp).clip(Shapes.Card).background(if (focused) Palette.Ivory else Palette.Raised.copy(alpha = 0.8f)).padding(horizontal = 14.dp),
            Arrangement.spacedBy(13.dp), Alignment.CenterVertically,
        ) {
            if (look == null) CheckMark(checked, ink)
            Text(title, Type.Label, color = if (look != null && !focused) Palette.Soft else ink)
            Text(detail, Type.Small, Modifier.weight(1f), color = if (focused) Palette.Ink.copy(alpha = 0.7f) else Palette.Faint, maxLines = 1)
            if (look != null) StatusLabel(if (focused) look.copy(color = Palette.Ink) else look)
        }
    }
}

@Composable
private fun CheckMark(checked: Boolean, ink: Color) {
    val shape = RoundedCornerShape(5.dp)
    Box(
        Modifier.size(20.dp).clip(shape).background(if (checked) Palette.Indigo else Color.Transparent)
            .border(1.5.dp, if (checked) Palette.Indigo else ink.copy(alpha = 0.5f), shape),
        Alignment.Center,
    ) { if (checked) Icon(Icons.Check, Palette.Ink, 13.dp) }
}

/** Each press moves on to the next choice, which suits the two or three that most servers have. */
@Composable
private fun AdvancedChoices(session: Session, type: MediaType, advanced: Advanced) {
    val current = advanced.details ?: return
    val scope = rememberCoroutineScope()
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        if (advanced.servers.size > 1) {
            Choice("Server", current.server.name, Modifier.weight(1f)) {
                val next = advanced.servers.after { it.id == current.server.id } ?: return@Choice
                scope.launch {
                    try {
                        advanced.use(session.api.service(type, next.id))
                    } catch (_: IOException) {
                    }
                }
            }
        }
        if (current.profiles.size > 1) {
            Choice("Quality", current.profiles.firstOrNull { it.id == advanced.profileId }?.name ?: "Default", Modifier.weight(1f)) {
                advanced.profileId = current.profiles.after { it.id == advanced.profileId }?.id
            }
        }
        if (current.rootFolders.size > 1) {
            Choice("Folder", advanced.folder ?: "Default", Modifier.weight(1f)) {
                advanced.folder = current.rootFolders.after { it.path == advanced.folder }?.path
            }
        }
    }
}

private fun <T> List<T>.after(isCurrent: (T) -> Boolean): T? = if (isEmpty()) null else this[(indexOfFirst(isCurrent) + 1) % size]

@Composable
private fun Choice(label: String, value: String, modifier: Modifier, onClick: () -> Unit) {
    Focusable(onClick, modifier, lift = 1.02f, ring = false) { focused ->
        Row(
            Modifier.fillMaxWidth().clip(Shapes.Card).background(if (focused) Palette.Ivory else Palette.Raised.copy(alpha = 0.8f)).padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, Type.Small, color = if (focused) Palette.Ink.copy(alpha = 0.7f) else Palette.Faint)
                Text(value, Type.Label, color = if (focused) Palette.Ink else Palette.Ivory, maxLines = 1)
            }
            Icon(Icons.RefreshCw, if (focused) Palette.Ink else Palette.Faint, 14.dp)
        }
    }
}
