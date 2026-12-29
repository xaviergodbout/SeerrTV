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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.seerrtv.data.Episode
import app.seerrtv.data.MediaDetails
import app.seerrtv.data.RequestRules
import app.seerrtv.data.Season
import app.seerrtv.data.SeasonState
import app.seerrtv.data.Session
import app.seerrtv.data.airText
import app.seerrtv.data.friendlyMessage
import app.seerrtv.platform.enterAt
import app.seerrtv.platform.restoreFocus
import app.seerrtv.ui.Screen
import app.seerrtv.ui.StackEntry
import app.seerrtv.ui.components.Backdrop
import app.seerrtv.ui.components.Button
import app.seerrtv.ui.components.CacheWindows
import app.seerrtv.ui.components.Focusable
import app.seerrtv.ui.components.Icon
import app.seerrtv.ui.components.Notice
import app.seerrtv.ui.components.Placeholder
import app.seerrtv.ui.components.Poster
import app.seerrtv.ui.components.StatusLook
import app.seerrtv.ui.components.Text
import app.seerrtv.ui.components.focusOnce
import app.seerrtv.ui.components.tryFocus
import app.seerrtv.ui.theme.Icons
import app.seerrtv.ui.theme.Palette
import app.seerrtv.ui.theme.Shapes
import app.seerrtv.ui.theme.Space
import app.seerrtv.ui.theme.Type
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException

/** The seasons worth showing, in order, with the specials at the end. */
val MediaDetails.listedSeasons: List<Season>
    get() = seasons.filter { it.episodeCount > 0 }.sortedBy { if (it.seasonNumber == 0) Int.MAX_VALUE else it.seasonNumber }

fun seasonName(number: Int) = if (number == 0) "Specials" else "Season $number"

fun episodeCountText(count: Int) = if (count == 1) "1 episode" else "$count episodes"

private class SeasonsState(private val session: Session, private val tvId: Int, first: Int) {
    var selected by mutableStateOf(first)
    val loaded = mutableStateMapOf<Int, Season>()
    val errors = mutableStateMapOf<Int, String>()

    /** The episode in the window, or the last one that was. */
    var opened by mutableStateOf<Episode?>(null)
    var windowOpen by mutableStateOf(false)

    suspend fun load(number: Int) {
        if (number in loaded) return
        errors.remove(number)
        try {
            loaded[number] = session.api.season(tvId, number)
        } catch (e: IOException) {
            errors[number] = e.friendlyMessage()
        }
    }
}

/** The seasons of a series and the episodes of each, only to look at. The request screen is where seasons are asked for. */
@Composable
fun SeasonsScreen(session: Session, entry: StackEntry, screen: Screen.Seasons) {
    val details = screen.details
    val seasons = remember { details.listedSeasons }
    val state = entry.remember("seasons") { SeasonsState(session, details.id, seasons.first().seasonNumber) }
    val looks = remember {
        RequestRules.seasonOptions(details, false, session.settings).associate { it.season.seasonNumber to seasonLook(it.state) }
    }
    val selected = remember { FocusRequester() }
    val returnTo = remember { FocusRequester() }

    LaunchedEffect(state.selected) {
        // Skips the seasons that go by while the viewer holds a direction.
        if (state.selected !in state.loaded && state.loaded.isNotEmpty()) delay(200)
        state.load(state.selected)
    }

    Backdrop(session.image(details.backdropPath, "w1280"))
    Box(Modifier.fillMaxSize().background(Palette.Ink.copy(alpha = 0.8f)))
    Row(Modifier.fillMaxSize().padding(start = Space.Edge), Arrangement.spacedBy(28.dp)) {
        Column(Modifier.width(270.dp).fillMaxHeight()) {
            Text(details.displayTitle, Type.Title, Modifier.padding(start = 6.dp, top = 40.dp, bottom = 12.dp), maxLines = 2)
            LazyColumn(
                // Coming back from the episodes always lands on the season they belong to.
                Modifier.fillMaxSize().enterAt(selected).focusGroup(),
                contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 48.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(seasons, key = { it.seasonNumber }) { season ->
                    val number = season.seasonNumber
                    val current = number == state.selected
                    SeasonEntry(
                        season, looks[number], current,
                        (if (current) Modifier.focusRequester(selected) else Modifier).then(if (season === seasons.first()) Modifier.focusOnce() else Modifier),
                    ) { state.selected = number }
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxHeight()) {
            key(state.selected) {
                val number = state.selected
                val season = state.loaded[number]
                val error = state.errors[number]
                when {
                    season != null && season.episodes.isEmpty() ->
                        Notice("No episodes listed yet", "They show here once they are announced.", Modifier.fillMaxWidth().padding(top = 180.dp))
                    season != null -> Episodes(session, season.episodes, state.opened, returnTo) {
                        state.opened = it
                        state.windowOpen = true
                    }
                    error != null -> Column(Modifier.fillMaxWidth().padding(top = 180.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("The episodes didn’t load", Type.Heading)
                        Text(error, Type.Body, Modifier.padding(vertical = 8.dp), align = TextAlign.Center)
                        Button("Try again", { entry.scope.launch { state.load(number) } }, icon = Icons.RefreshCw)
                    }
                    else -> Column(Modifier.padding(top = 40.dp, end = Space.Edge), Arrangement.spacedBy(8.dp)) {
                        repeat(5) { Placeholder(Modifier.fillMaxWidth().height(EpisodeHeight)) }
                    }
                }
            }
        }
    }
    val episode = state.opened
    if (state.windowOpen && episode != null) {
        EpisodeWindow(session, details, state.selected, episode) {
            returnTo.tryFocus()
            state.windowOpen = false
        }
    }
}

fun seasonLook(state: SeasonState): StatusLook? = when (state) {
    SeasonState.AVAILABLE -> StatusLook("Available", Icons.Check, Palette.Green)
    SeasonState.PARTIAL -> StatusLook("Partly available", Icons.Layers, Palette.Green)
    SeasonState.REQUESTED -> StatusLook("Requested", Icons.Clock, Palette.Indigo)
    SeasonState.REQUESTABLE -> null
}

@Composable
private fun SeasonEntry(season: Season, look: StatusLook?, current: Boolean, modifier: Modifier, onFocus: () -> Unit) {
    Focusable({}, modifier.fillMaxWidth(), lift = 1.015f, ring = false, onFocus = onFocus) { focused ->
        Row(
            Modifier.fillMaxWidth().clip(Shapes.Card)
                .background(if (focused) Palette.Ivory else if (current) Palette.Raised else Palette.Raised.copy(alpha = 0f))
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(seasonName(season.seasonNumber), Type.Label, color = if (focused) Palette.Ink else Palette.Ivory, maxLines = 1)
                val facts = listOfNotNull(episodeCountText(season.episodeCount), season.airDate?.take(4)?.ifBlank { null }, look?.label)
                Text(facts.joinToString(", "), Type.Small, color = if (focused) Palette.Ink.copy(alpha = 0.7f) else Palette.Faint, maxLines = 1)
            }
            if (look != null) Icon(look.icon, if (focused) Palette.Ink else look.color, 16.dp)
        }
    }
}

private val EpisodeHeight = 84.dp

@Composable
private fun Episodes(session: Session, episodes: List<Episode>, opened: Episode?, returnTo: FocusRequester, onOpen: (Episode) -> Unit) {
    val today = remember { today() }
    LazyColumn(
        Modifier.fillMaxSize().restoreFocus(),
        remember { LazyListState() },
        PaddingValues(start = 6.dp, end = Space.Edge, top = 40.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        cacheWindow = CacheWindows.Column,
    ) {
        items(episodes, key = { it.episodeNumber }) { episode ->
            EpisodeRow(session, episode, today, if (episode === opened) Modifier.focusRequester(returnTo) else Modifier) { onOpen(episode) }
        }
    }
}

@Composable
private fun EpisodeRow(session: Session, episode: Episode, today: String, modifier: Modifier, onOpen: () -> Unit) {
    Focusable(onOpen, modifier.fillMaxWidth(), lift = 1.01f, ring = false) { focused ->
        val ink = if (focused) Palette.Ink else Palette.Ivory
        val soft = if (focused) Palette.Ink.copy(alpha = 0.75f) else Palette.Soft
        Row(
            Modifier.fillMaxWidth().height(EpisodeHeight).clip(Shapes.Card).background(if (focused) Palette.Ivory else Palette.Surface.copy(alpha = 0.8f)).padding(8.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
        ) {
            Poster(session.image(episode.stillPath, "w300"), "", Modifier.size(121.dp, 68.dp))
            Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${episode.episodeNumber}. ${episode.displayName}", Type.Label, Modifier.weight(1f), color = ink, maxLines = 1)
                    val airs = airText(episode.airDate, today)
                    val coming = episode.airDate.orEmpty() > today || episode.airDate.isNullOrBlank()
                    Text(airs, Type.Small, color = if (focused) Palette.Ink else if (coming) Palette.Amber else Palette.Soft, maxLines = 1)
                }
                if (!episode.overview.isNullOrBlank()) Text(episode.overview, Type.Small, color = soft, maxLines = 2)
            }
        }
    }
}
