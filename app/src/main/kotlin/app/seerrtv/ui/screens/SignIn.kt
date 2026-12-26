package app.seerrtv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seerrtv.data.MediaServer
import app.seerrtv.data.PlexAuth
import app.seerrtv.data.QuickConnect
import app.seerrtv.data.ServerFinder
import app.seerrtv.data.User
import app.seerrtv.data.friendlyMessage
import app.seerrtv.ui.AppState
import app.seerrtv.ui.Screen
import app.seerrtv.ui.components.Button
import app.seerrtv.ui.components.ButtonKind
import app.seerrtv.ui.components.Focusable
import app.seerrtv.ui.components.Icon
import app.seerrtv.ui.components.QrCode
import app.seerrtv.ui.components.Spinner
import app.seerrtv.ui.components.Text
import app.seerrtv.ui.components.TextInput
import app.seerrtv.ui.components.focusOnce
import app.seerrtv.ui.theme.Icons
import app.seerrtv.ui.theme.Palette
import app.seerrtv.ui.theme.Shapes
import app.seerrtv.ui.theme.Type
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException

/** Two halves: what to do on the left, where to do it on the right. */
@Composable
private fun SetupLayout(title: String, detail: String, below: @Composable () -> Unit = {}, content: @Composable () -> Unit) {
    Row(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(0.44f).fillMaxHeight().padding(start = 64.dp, end = 32.dp),
            Arrangement.Center,
        ) {
            Text(title, Type.Hero)
            Text(detail, Type.Body, Modifier.padding(top = 14.dp))
            Box(Modifier.padding(top = 26.dp)) { below() }
        }
        Column(
            Modifier.weight(0.56f).fillMaxHeight().background(Palette.Surface.copy(alpha = 0.55f)).padding(horizontal = 56.dp),
            Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) { content() }
    }
}

@Composable
private fun ErrorLine(text: String?) {
    if (text != null) Text(text, Type.Label, color = Palette.Coral)
}

@Composable
fun ConnectScreen(app: AppState) {
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf(app.savedServer.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf<List<String>?>(null) }

    LaunchedEffect(Unit) { found = ServerFinder.find() }

    fun connect(to: String) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            error = app.connect(to)
            busy = false
        }
    }

    SetupLayout(
        "Connect to your Seerr",
        "Browse what’s out there and ask for it from the couch. Start with the address you use to open Seerr in a browser.",
    ) {
        TextInput(
            address, { address = it }, "Server address",
            Modifier.focusOnce(), hint = "192.168.1.20:5055", keyboard = KeyboardType.Uri, last = true,
            onDone = { connect(address) },
        )
        ErrorLine(error)
        Button("Connect", { connect(address) }, icon = Icons.Link, kind = ButtonKind.PRIMARY, busy = busy)
        Column(Modifier.padding(top = 14.dp).heightIn(min = 110.dp), Arrangement.spacedBy(10.dp)) {
            val servers = found
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                if (servers == null) Spinner(13.dp) else Icon(Icons.Wifi, Palette.Faint, 14.dp)
                Text(
                    when {
                        servers == null -> "Looking for Seerr on your network"
                        servers.isEmpty() -> "None found on your network, so type the address above."
                        else -> "Found on your network"
                    },
                    Type.Small,
                )
            }
            servers?.take(2)?.forEach { url ->
                OptionRow(url.removePrefix("http://"), "Seerr", Icons.Server) { connect(url) }
            }
        }
    }
}

/** A wide choice with an icon, used where buttons would need explaining. */
@Composable
fun OptionRow(
    title: String,
    detail: String?,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Focusable(onClick, modifier.fillMaxWidth(), lift = 1.02f, ring = false) { focused ->
        Row(
            Modifier.fillMaxWidth().clip(Shapes.Card).background(if (focused) Palette.Ivory else Palette.Raised)
                .padding(horizontal = 16.dp, vertical = 11.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
        ) {
            Icon(icon, if (focused) Palette.Ink else Palette.Ivory)
            Column(Modifier.weight(1f)) {
                Text(title, Type.Label, color = if (focused) Palette.Ink else Palette.Ivory, maxLines = 1)
                if (detail != null) Text(detail, Type.Small, color = if (focused) Palette.Ink.copy(alpha = 0.7f) else Palette.Soft, maxLines = 1)
            }
            Icon(Icons.ChevronRight, if (focused) Palette.Ink else Palette.Faint, 16.dp)
        }
    }
}

private enum class Method { PLEX, QUICK_CONNECT, MEDIA_SERVER, LOCAL, API_KEY }

@Composable
fun SignInScreen(app: AppState, screen: Screen.SignIn) {
    val settings = screen.settings
    val serverName = when (settings.mediaServerType) {
        MediaServer.JELLYFIN -> "Jellyfin"
        MediaServer.EMBY -> "Emby"
        else -> "Plex"
    }
    val methods = remember {
        buildList {
            if (settings.mediaServerLogin) when (settings.mediaServerType) {
                MediaServer.PLEX -> add(Method.PLEX)
                MediaServer.JELLYFIN -> { add(Method.QUICK_CONNECT); add(Method.MEDIA_SERVER) }
                MediaServer.EMBY -> add(Method.MEDIA_SERVER)
            }
            if (settings.localLogin) add(Method.LOCAL)
            add(Method.API_KEY)
        }
    }
    var method by remember { mutableStateOf(methods.first()) }

    SetupLayout(
        "Sign in to ${settings.applicationTitle}",
        "Use the same account as in the browser. Requests you make here are yours there too.",
        below = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                methods.forEach { option ->
                    MethodRow(
                        when (option) {
                            Method.PLEX -> "Plex account"
                            Method.QUICK_CONNECT -> "Quick Connect"
                            Method.MEDIA_SERVER -> "$serverName password"
                            Method.LOCAL -> "Seerr account"
                            Method.API_KEY -> "API key"
                        },
                        selected = option == method,
                        modifier = if (option == methods.first()) Modifier.focusOnce() else Modifier,
                    ) { method = option }
                }
                MethodRow("Use another server", selected = false) { app.changeServer() }
            }
        },
    ) {
        val api = screen.api
        fun finish(user: User) = app.signedIn(api, settings, user)
        when (method) {
            Method.PLEX -> PlexSignIn(settings.plexClientIdentifier) { finish(api.signInPlex(it)) }
            Method.QUICK_CONNECT -> QuickConnectSignIn(api::startQuickConnect, api::isQuickConnectApproved) { finish(api.signInQuickConnect(it)) }
            Method.MEDIA_SERVER -> PasswordSignIn("Username", KeyboardType.Text) { name, password -> finish(api.signInMediaServer(name, password)) }
            Method.LOCAL -> PasswordSignIn("Email", KeyboardType.Email) { email, password -> finish(api.signInLocal(email, password)) }
            Method.API_KEY -> ApiKeySignIn { app.signInWithApiKey(api.baseUrl, it, settings) }
        }
    }
}

@Composable
private fun MethodRow(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Focusable(onClick, modifier.width(250.dp), lift = 1.02f, ring = false) { focused ->
        Text(
            label, Type.Label,
            Modifier.fillMaxWidth().clip(Shapes.Card)
                .background(if (focused) Palette.Ivory else if (selected) Palette.Raised else Palette.Ink.copy(alpha = 0f))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            color = if (focused) Palette.Ink else if (selected) Palette.Ivory else Palette.Soft,
        )
    }
}

/** A code to approve on another device. [begin] shows the code, waits for approval and signs in. */
@Composable
private fun CodeSignIn(steps: String, qr: String?, begin: suspend (show: (String) -> Unit) -> Unit) {
    var code by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }
    LaunchedEffect(attempt) {
        error = null
        code = null
        try {
            begin { code = it }
            // Still here means that the code ran out before it was used.
            error = "The code expired."
        } catch (e: IOException) {
            error = e.friendlyMessage()
        }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(28.dp), Alignment.CenterVertically) {
        if (qr != null) QrCode(qr, 156.dp)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(steps)
            val shown = code
            when {
                error != null -> {
                    ErrorLine(error)
                    Button("Get a new code", { attempt++ }, icon = Icons.RefreshCw)
                }
                shown == null -> Spinner()
                else -> {
                    Text(shown.uppercase(), Type.Hero.copy(fontSize = 52.sp, lineHeight = 56.sp, letterSpacing = 6.sp))
                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Spinner(12.dp)
                        Text("Waiting for you to approve", Type.Small)
                    }
                }
            }
        }
    }
}

@Composable
private fun PlexSignIn(clientId: String, signIn: suspend (token: String) -> Unit) = CodeSignIn(
    "Scan the code or open plex.tv/link on your phone or computer, then enter:", "https://plex.tv/link",
) { show ->
    val plex = PlexAuth(clientId)
    val pin = try {
        plex.createPin()
    } catch (e: app.seerrtv.data.ApiException) {
        throw e
    } catch (_: IOException) {
        throw app.seerrtv.data.ApiException(0, "Plex can’t be reached. Check this TV’s internet connection.")
    }
    show(pin.code)
    plex.awaitToken(pin)?.let { signIn(it) }
}

@Composable
private fun QuickConnectSignIn(
    start: suspend () -> QuickConnect,
    isApproved: suspend (secret: String) -> Boolean,
    signIn: suspend (secret: String) -> Unit,
) = CodeSignIn("In Jellyfin on your phone or computer, open your user menu, choose Quick Connect and enter:", null) { show ->
    val session = start()
    show(session.code)
    // Seerr answers 404 once the code is gone, which ends the wait with an error.
    while (!isApproved(session.secret)) delay(2000)
    signIn(session.secret)
}

@Composable
private fun PasswordSignIn(nameLabel: String, keyboard: KeyboardType, signIn: suspend (name: String, password: String) -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember(nameLabel) { mutableStateOf("") }
    var password by remember(nameLabel) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember(nameLabel) { mutableStateOf<String?>(null) }

    fun submit() {
        if (busy) return
        if (name.isBlank() || password.isEmpty()) {
            error = "Enter your ${nameLabel.lowercase()} and password."
            return
        }
        busy = true
        error = null
        scope.launch {
            try {
                signIn(name.trim(), password)
            } catch (e: app.seerrtv.data.ApiException) {
                error = if (e.status in listOf(401, 403)) "That ${nameLabel.lowercase()} and password don’t match an account." else e.friendlyMessage()
            } catch (e: IOException) {
                error = e.friendlyMessage()
            } finally {
                busy = false
            }
        }
    }

    TextInput(name, { name = it }, nameLabel, keyboard = keyboard)
    TextInput(password, { password = it }, "Password", secret = true, last = true, onDone = ::submit)
    ErrorLine(error)
    Button("Sign in", ::submit, Modifier.padding(top = 4.dp), kind = ButtonKind.PRIMARY, busy = busy)
}

@Composable
private fun ApiKeySignIn(signIn: suspend (key: String) -> Unit) {
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun submit() {
        if (busy || key.isBlank()) return
        busy = true
        error = null
        scope.launch {
            try {
                signIn(key.trim())
            } catch (e: IOException) {
                error = if (e is app.seerrtv.data.ApiException && e.status in listOf(401, 403)) "Seerr didn’t accept that key." else e.friendlyMessage()
            } finally {
                busy = false
            }
        }
    }

    Text("Find the key in Seerr under Settings, General. It signs this TV in as the server’s owner, with full control, so keep it to a TV you trust.")
    TextInput(key, { key = it }, "API key", secret = true, last = true, onDone = ::submit)
    ErrorLine(error)
    Button("Sign in", ::submit, Modifier.padding(top = 4.dp), Icons.KeyRound, ButtonKind.PRIMARY, busy = busy)
}
