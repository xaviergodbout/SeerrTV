package app.seerrtv.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.seerrtv.data.AnimeChoice
import app.seerrtv.data.ApiException
import app.seerrtv.data.KeyValueStore
import app.seerrtv.data.MediaDetails
import app.seerrtv.data.MediaRequest
import app.seerrtv.data.MediaType
import app.seerrtv.data.PublicSettings
import app.seerrtv.data.Releases
import app.seerrtv.data.SeerrApi
import app.seerrtv.data.Session
import app.seerrtv.data.TitleLink
import app.seerrtv.data.User
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException

sealed interface Screen {
    object Starting : Screen
    object Connect : Screen
    data class SignIn(val api: SeerrApi, val settings: PublicSettings) : Screen
    object Main : Screen
    data class Details(val type: MediaType, val id: Int) : Screen
    data class Person(val id: Int, val name: String) : Screen
    data class Browse(val title: String, val path: String, val query: List<Pair<String, String>> = emptyList()) : Screen
    data class Collection(val id: Int) : Screen
    data class Seasons(val details: MediaDetails) : Screen
    data class Trailer(val videos: List<String>) : Screen
    data class Request(val type: MediaType, val details: MediaDetails, val is4k: Boolean) : Screen
    data class ManageRequest(val request: MediaRequest, val details: MediaDetails) : Screen
}

/** A screen on the back stack, with the state that must survive while other screens cover it. */
class StackEntry(val screen: Screen, parent: Job? = null) {
    /** True for a page that another app opened. Back from it returns to that app. */
    var linked = false

    val scope = CoroutineScope(SupervisorJob(parent) + Dispatchers.Main.immediate)
    private val saved = HashMap<String, Any>()

    /** The key of the item that had focus last, so that coming back lands on it. */
    var lastFocus: String? = null

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> remember(key: String, create: () -> T): T = saved.getOrPut(key, create) as T

    /** A place of its own for one tab of this screen. */
    fun child(key: String): StackEntry = remember("child-$key") { StackEntry(screen, scope.coroutineContext[Job]) }

    /** Makes that tab start afresh the next time it opens. */
    fun forgetChild(key: String) {
        (saved.remove("child-$key") as? StackEntry)?.scope?.cancel()
    }
}

class AppState(private val store: KeyValueStore, installer: Installer, version: String, releases: Releases = Releases()) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val stack = mutableStateListOf(StackEntry(Screen.Starting))
    var session by mutableStateOf<Session?>(null)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    private var messageCount = 0

    /** Set when the saved server can't be reached at launch. */
    var startError by mutableStateOf<String?>(null)
        private set

    /** Raised when requests change, so that lists of requests reload. */
    var requestsVersion by mutableStateOf(0)
        private set

    /** A title that another app asked for, kept until someone is signed in. */
    private var waitingLink: TitleLink? = null

    /** True from Back on a linked page until the app is out of sight, so that nothing changes on screen meanwhile. */
    private var leaving = false

    /** True while the viewer is in another app that this one sent them to, such as YouTube. */
    private var handedOver = false

    // Nothing may cover YouTube's player, so messages about updates wait for another time.
    val updates = Updates(store, installer, releases, version, scope) { text ->
        val free = stack.last().screen !is Screen.Trailer
        if (free) show(text)
        free
    }

    val savedServer: String? get() = store[SERVER]

    fun start() {
        startError = null
        val url = store[SERVER]?.toHttpUrlOrNull() ?: return replaceAll(Screen.Connect)
        replaceAll(Screen.Starting)
        scope.launch {
            val api = SeerrApi(url, store, store[API_KEY])
            try {
                val settings = api.publicSettings()
                try {
                    signedIn(api, settings, api.me())
                } catch (e: ApiException) {
                    if (e.status == 401 || e.status == 403) replaceAll(Screen.SignIn(api, settings)) else throw e
                }
            } catch (e: IOException) {
                startError = "Seerr at ${url.host} isn’t answering."
            }
        }
    }

    /** Tries each address in turn and moves on to sign-in with the first one that is a Seerr server. */
    suspend fun connect(input: String): String? {
        val candidates = SeerrApi.candidates(input)
        if (candidates.isEmpty()) return "Enter the address you use to open Seerr in a browser."
        for (url in candidates) {
            val api = SeerrApi(url, store)
            val settings = try {
                api.publicSettings()
            } catch (_: IOException) {
                continue
            }
            if (!settings.initialized) return "This Seerr server hasn’t been set up yet. Finish its setup in a browser first."
            saveServer(url)
            push(Screen.SignIn(api, settings))
            return null
        }
        return "No Seerr server answered at that address."
    }

    private fun saveServer(url: HttpUrl) {
        store[SERVER] = url.toString().trimEnd('/')
        store[API_KEY] = null
    }

    fun signedIn(api: SeerrApi, settings: PublicSettings, user: User) {
        session = Session(api, settings, user).also { it.anime = AnimeChoice.of(store[ANIME]) }
        replaceAll(Screen.Main)
        waitingLink?.let(::open)
    }

    /** Shows a title for another app, on top of whatever the viewer had open. Without a [link], shows the start screen. */
    fun open(link: TitleLink?) {
        leaving = false
        waitingLink = null
        if (session == null) {
            waitingLink = link
            return
        }
        if (link == null) return replaceAll(Screen.Main)
        closeLinked()
        stack.add(StackEntry(Screen.Details(link.type, link.id)).also { it.linked = true })
    }

    /** The viewer opened the app themselves, so Back stays inside it from here on. */
    fun openedByViewer() {
        leaving = false
        waitingLink = null
        stack.forEach { it.linked = false }
    }

    /** Whether Back should return to the app that opened this page. */
    fun leaveLinked(): Boolean {
        leaving = stack.last().linked
        return leaving
    }

    /** The viewer goes to another app for a moment and comes back to where they are. */
    fun handOver() {
        handedOver = true
    }

    /** Called when the app comes to the front, also from a panel that covered part of it, such as the TV’s settings. */
    fun shown() {
        handedOver = false
        updates.shown()
    }

    /** Called once the app is out of sight. */
    fun hidden() {
        updates.hidden(returning = handedOver)
        if (leaving) closeLinked()
        leaving = false
    }

    /** Takes away the linked page and everything opened from it, which leaves the viewer's own place. */
    private fun closeLinked() {
        val first = stack.indexOfFirst { it.linked }
        if (first > 0) while (stack.size > first) pop()
    }

    /** Keeps the choice on this TV. The tabs in [showing] load again, so that they follow it. */
    fun chooseAnime(choice: AnimeChoice, showing: List<String>) {
        store[ANIME] = choice.saved
        session?.anime = choice
        stack.forEach { entry -> showing.forEach(entry::forgetChild) }
    }

    suspend fun signInWithApiKey(url: HttpUrl, key: String, settings: PublicSettings) {
        val api = SeerrApi(url, store, key)
        val user = api.me()
        store[API_KEY] = key
        signedIn(api, settings, user)
    }

    fun signOut() {
        val old = session ?: return
        scope.launch {
            try {
                old.api.signOut()
            } catch (_: IOException) {
                // The cookie is cleared either way.
            }
            store[API_KEY] = null
            session = null
            replaceAll(Screen.SignIn(SeerrApi(old.api.baseUrl, store), old.settings))
        }
    }

    fun changeServer() {
        startError = null
        replaceAll(Screen.Connect)
    }

    fun push(screen: Screen) {
        stack.add(StackEntry(screen))
    }

    /** Returns false when there is nothing to go back to. */
    fun pop(): Boolean {
        if (stack.size <= 1) return false
        stack.removeAt(stack.lastIndex).scope.cancel()
        return true
    }

    /** Goes back to the tabs, whatever is open on top of them. */
    fun popToTabs() {
        while (pop()) Unit
    }

    private fun replaceAll(screen: Screen) {
        stack.forEach { it.scope.cancel() }
        stack.clear()
        stack.add(StackEntry(screen))
    }

    fun show(text: String) {
        message = text
        val mine = ++messageCount
        scope.launch {
            delay(4000)
            if (mine == messageCount) message = null
        }
    }

    fun requestsChanged() {
        requestsVersion++
    }

    private companion object {
        const val SERVER = "server"
        const val API_KEY = "apiKey"
        const val ANIME = "anime"
    }
}
