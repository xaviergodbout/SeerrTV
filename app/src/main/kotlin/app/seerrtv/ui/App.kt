package app.seerrtv.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.seerrtv.platform.OnBack
import app.seerrtv.platform.rememberLeave
import app.seerrtv.ui.components.Button
import app.seerrtv.ui.components.ButtonKind
import app.seerrtv.ui.components.Spinner
import app.seerrtv.ui.components.Text
import app.seerrtv.ui.components.focusOnce
import app.seerrtv.ui.screens.BrowseScreen
import app.seerrtv.ui.screens.CollectionScreen
import app.seerrtv.ui.screens.ConnectScreen
import app.seerrtv.ui.screens.DetailsScreen
import app.seerrtv.ui.screens.MainScreen
import app.seerrtv.ui.screens.ManageRequestScreen
import app.seerrtv.ui.screens.PersonScreen
import app.seerrtv.ui.screens.RequestScreen
import app.seerrtv.ui.screens.SeasonsScreen
import app.seerrtv.ui.screens.SignInScreen
import app.seerrtv.ui.screens.TrailerScreen
import app.seerrtv.ui.theme.Icons
import app.seerrtv.ui.theme.Palette
import app.seerrtv.ui.theme.Shapes
import app.seerrtv.ui.theme.Type

@OptIn(ExperimentalAnimationApi::class)
@Composable
fun App(app: AppState) {
    Box(Modifier.fillMaxSize().background(Palette.Ink)) {
        val leave = rememberLeave()
        OnBack(app.stack.size > 1) { if (app.leaveLinked()) leave() else app.pop() }
        AnimatedContent(app.stack.last(), transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(90)) }) { entry ->
            when (val screen = entry.screen) {
                Screen.Starting -> StartingScreen(app)
                Screen.Connect -> ConnectScreen(app)
                is Screen.SignIn -> SignInScreen(app, screen)
                else -> app.session?.let { session ->
                    when (screen) {
                        is Screen.Details -> DetailsScreen(app, session, entry, screen)
                        is Screen.Person -> PersonScreen(app, session, entry, screen)
                        is Screen.Browse -> BrowseScreen(app, session, entry, screen)
                        is Screen.Collection -> CollectionScreen(app, session, entry, screen)
                        is Screen.Seasons -> SeasonsScreen(session, entry, screen)
                        is Screen.Trailer -> TrailerScreen(app, screen)
                        is Screen.Request -> RequestScreen(app, session, screen)
                        is Screen.ManageRequest -> ManageRequestScreen(app, session, screen)
                        else -> MainScreen(app, session, entry)
                    }
                }
            }
        }
        Messages(app.message, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun Messages(message: String?, modifier: Modifier) {
    var last by remember { mutableStateOf("") }
    if (message != null) last = message
    AnimatedVisibility(
        message != null,
        modifier.padding(bottom = 32.dp),
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
    ) {
        Text(
            last, Type.Label,
            Modifier.clip(Shapes.Pill).background(Palette.Ivory).padding(horizontal = 22.dp, vertical = 12.dp),
            color = Palette.Ink,
        )
    }
}

@Composable
private fun StartingScreen(app: AppState) {
    val error = app.startError
    // A quick start should not flash a spinner.
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(600)
        slow = true
    }
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        if (error == null) {
            if (slow) Spinner(36.dp)
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(error, Type.Title)
                Text("Check that the server is on and that this TV is on the same network.")
                Row(Modifier.padding(top = 16.dp), Arrangement.spacedBy(14.dp)) {
                    Button("Try again", app::start, Modifier.focusOnce(), Icons.RefreshCw, ButtonKind.PRIMARY)
                    Button("Use another server", app::changeServer, icon = Icons.Server)
                }
            }
        }
    }
}
