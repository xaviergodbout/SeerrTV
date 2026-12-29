package app.seerrtv.ui.screens

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.seerrtv.data.Episode
import app.seerrtv.data.MediaDetails
import app.seerrtv.data.Session
import app.seerrtv.data.airText
import app.seerrtv.data.lengthText
import app.seerrtv.platform.OnBack
import app.seerrtv.ui.components.Facts
import app.seerrtv.ui.components.Poster
import app.seerrtv.ui.components.Text
import app.seerrtv.ui.components.focusOnce
import app.seerrtv.ui.theme.Palette
import app.seerrtv.ui.theme.Shapes
import app.seerrtv.ui.theme.Type
import kotlinx.coroutines.launch

/** Everything about one episode, on top of the list it came from. Up and Down move through a long text; OK or Back closes. */
@Composable
fun EpisodeWindow(session: Session, series: MediaDetails, season: Int, episode: Episode, onClose: () -> Unit) {
    val scroll = remember(episode) { ScrollState(0) }
    val scope = rememberCoroutineScope()
    val step = with(LocalDensity.current) { 84.dp.toPx() }
    // The series' own usual length stands in until the episode's is known, and when it can't be found.
    var length by remember(episode) { mutableStateOf(series.episodeRunTime.firstOrNull { it > 0 }?.let { "About ${lengthText(it)}" }) }
    var fromTvMaze by remember(episode) { mutableStateOf(false) }
    LaunchedEffect(episode) {
        val tvdbId = series.externalIds.tvdbId ?: return@LaunchedEffect
        session.episodeLengths.minutes(tvdbId, season, episode)?.let {
            length = lengthText(it)
            fromTvMaze = true
        }
    }
    OnBack(action = onClose)

    Box(
        Modifier.fillMaxSize().background(Palette.Ink.copy(alpha = 0.82f))
            .focusOnce()
            .onKeyEvent {
                val down = it.type == KeyEventType.KeyDown
                when (it.key) {
                    Key.DirectionUp -> if (down) scope.launch { scroll.animateScrollBy(-step) }
                    Key.DirectionDown -> if (down) scope.launch { scroll.animateScrollBy(step) }
                    // Closing on release keeps the same press from opening the episode again underneath.
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> if (!down) onClose()
                    Key.DirectionLeft, Key.DirectionRight -> Unit
                    else -> return@onKeyEvent false
                }
                true
            }
            .focusable(),
        Alignment.Center,
    ) {
        Column(
            Modifier.width(760.dp).clip(Shapes.Panel).background(Palette.Surface).padding(26.dp),
            Arrangement.spacedBy(18.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                Poster(session.image(episode.stillPath, "w780"), "", Modifier.size(304.dp, 171.dp))
                Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
                    Text("${seasonName(season)}, episode ${episode.episodeNumber}", Type.Label, color = Palette.Soft, maxLines = 1)
                    Text(episode.displayName, Type.Title, maxLines = 3)
                    Facts(listOfNotNull(airText(episode.airDate, remember { today() }), length), episode.voteAverage)
                }
            }
            Box(Modifier.fillMaxWidth().heightIn(max = 189.dp).verticalScroll(scroll)) {
                Text(episode.overview?.ifBlank { null } ?: "No description yet.", Type.Body)
            }
            Text(
                (if (scroll.maxValue in 1 until Int.MAX_VALUE) "Up and Down to read on, OK to close" else "OK to close") +
                    // TVmaze asks to be named where its data is used.
                    if (fromTvMaze) ". Length from TVmaze.com" else "",
                Type.Small, color = Palette.Faint,
            )
        }
    }
}
