package app.seerrtv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import app.seerrtv.platform.TrailerControl
import app.seerrtv.platform.TrailerPlayer
import app.seerrtv.platform.rememberYouTubeOpener
import app.seerrtv.ui.AppState
import app.seerrtv.ui.Screen
import app.seerrtv.ui.components.Notice
import app.seerrtv.ui.components.Spinner
import app.seerrtv.ui.components.focusOnce
import app.seerrtv.ui.theme.Icons
import kotlinx.coroutines.delay

/** A trailer that never starts is given up on after this long. */
private const val START_MILLIS = 25_000L

/** Plays a trailer over the whole screen. OK pauses, Left and Right skip, and it closes by itself at the end. */
@Composable
fun TrailerScreen(app: AppState, screen: Screen.Trailer) {
    var attempt by remember { mutableStateOf(0) }
    var ready by remember { mutableStateOf(false) }
    val video = screen.videos.getOrNull(attempt)
    Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
        if (video == null) {
            val youTube = rememberYouTubeOpener()
            Notice("This trailer can’t play here", "YouTube didn’t play it inside the app.", action = "Open in ${youTube.app?.name ?: "YouTube"}", icon = Icons.Play) {
                if (youTube.open(screen.videos.first())) app.handOver() else app.show("No app on this TV can play the trailer")
            }
            return@Box
        }
        val control = remember(video) { TrailerControl() }
        fun next() {
            ready = false
            attempt++
        }
        LaunchedEffect(video) {
            delay(START_MILLIS)
            if (!ready) next()
        }
        Box(
            Modifier.fillMaxSize().focusOnce().onKeyEvent {
                val action = Actions[it.key] ?: return@onKeyEvent false
                if (it.type == KeyEventType.KeyDown) control.action()
                true
            }.focusable(),
        ) {
            key(video) {
                TrailerPlayer(video, control, Modifier.fillMaxSize(), onReady = { ready = true }, onEnd = { app.pop() }, onFail = ::next)
            }
        }
        // YouTube asks that nothing covers its player, so this goes as soon as the player is there.
        if (!ready) Spinner()
    }
}

private const val SKIP_SECONDS = 10

private val Actions: Map<Key, TrailerControl.() -> Unit> = mapOf(
    Key.DirectionCenter to { toggle() },
    Key.Enter to { toggle() },
    Key.NumPadEnter to { toggle() },
    Key.MediaPlayPause to { toggle() },
    Key.MediaPlay to { play() },
    Key.MediaPause to { pause() },
    Key.DirectionLeft to { skip(-SKIP_SECONDS) },
    Key.MediaRewind to { skip(-SKIP_SECONDS) },
    Key.DirectionRight to { skip(SKIP_SECONDS) },
    Key.MediaFastForward to { skip(SKIP_SECONDS) },
)
