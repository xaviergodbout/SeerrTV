package app.seerrtv.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.seerrtv.data.KeyValueStore
import app.seerrtv.data.Releases
import app.seerrtv.data.Update
import app.seerrtv.data.isNewer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

/** Android's side of installing an update. */
interface Installer {
    /** Where downloads go. Android may empty it. */
    val folder: File

    /** Whether the viewer has let this app install apps, which Android asks for once. */
    val allowed: Boolean

    /** Whether Android can replace the app without asking the viewer each time. */
    val silent: Boolean

    /** Opens the page of the TV's settings where the viewer allows it. Returns false if the TV has no such page. */
    fun askPermission(): Boolean

    /**
     * Hands the APK to Android. When that works, Android closes the app. Until then [onResult] tells how it goes. Without
     * [mayAsk], an installation that needs the viewer's confirmation is dropped.
     */
    fun install(apk: File, mayAsk: Boolean, onResult: (InstallResult) -> Unit)
}

enum class InstallResult {
    /** Android wants the viewer to confirm. */
    ASKS,
    CANCELLED,
    /** The installed app was signed with another key, such as one that was built at home. */
    OTHER_KEY,
    NO_SPACE,
    FAILED,
}

sealed interface UpdateStatus {
    /** Not looked yet. */
    object Idle : UpdateStatus
    object Checking : UpdateStatus
    object UpToDate : UpdateStatus
    data class Available(val update: Update, val problem: String? = null) : UpdateStatus
    data class Downloading(val update: Update, val progress: Float) : UpdateStatus
    data class Installing(val update: Update) : UpdateStatus
    data class Failed(val message: String) : UpdateStatus
}

/** Finds new versions of the app, and installs them when the viewer says so or once they have left the app. */
class Updates(
    private val store: KeyValueStore,
    private val installer: Installer,
    private val releases: Releases,
    private val version: String,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
    private val startDelay: Long = 5_000,
    private val tell: (String) -> Boolean,
) {
    var status by mutableStateOf<UpdateStatus>(UpdateStatus.Idle)
        private set

    /** Off until the viewer turns it on. The app then only says that there is a new version. */
    var automatic by mutableStateOf(store[AUTOMATIC] == "on")
        private set

    /** Whether the viewer has let the app install updates, as of when it last came to the front. */
    var allowed by mutableStateOf(installer.allowed)
        private set

    private var job: Job? = null
    private var lastCheck: Long? = null

    /** What to go on with once the viewer comes back from allowing it in the TV's settings. */
    private var waitingForPermission: Update? = null

    /** A checked download that goes in as soon as the app is out of sight. */
    private var ready: Pair<Update, File>? = null

    init {
        val before = store[VERSION]
        store[VERSION] = version
        if (before != null && isNewer(version, before)) tell("SeerrTV is now version $version")
    }

    /** Whether this TV lets updates in without a question. */
    val silent get() = installer.silent

    /** The app came to the front. */
    fun shown() {
        allowed = installer.allowed
        (status as? UpdateStatus.Installing)?.let(::giveUpLater)
        val waiting = waitingForPermission
        waitingForPermission = null
        if (waiting != null) {
            if (installer.allowed) install(waiting) else status = UpdateStatus.Available(waiting, NOT_ALLOWED)
            return
        }
        val last = lastCheck
        if (job?.isActive == true || last != null && now() - last in 0 until CHECK_EVERY) return
        job = scope.launch {
            delay(startDelay) // The first screen goes first.
            lookQuietly()
        }
    }

    /** Android's question can be left without an answer, and then nothing more is heard of it. */
    private fun giveUpLater(installing: UpdateStatus.Installing) {
        scope.launch {
            delay(ANSWER_TIME)
            if (status === installing) status = UpdateStatus.Available(installing.update)
        }
    }

    private suspend fun lookQuietly() {
        val update = try {
            releases.newerThan(version)
        } catch (_: IOException) {
            return // The next start tries again.
        }
        lastCheck = now()
        status = if (update == null) UpdateStatus.UpToDate else UpdateStatus.Available(update)
        if (update == null) return
        if (goesByItself(update)) prepare(update) else mention(update)
    }

    /** False as well for a version that Android wouldn't take by itself before, so that it isn't tried over and over. */
    fun goesByItself(update: Update) = automatic && allowed && installer.silent && store[REFUSED] != update.version

    private suspend fun prepare(update: Update) {
        val file = fileFor(update)
        try {
            releases.download(update, file) { }
            ready = update to file
        } catch (_: IOException) {
            lastCheck = null
        }
    }

    /** At most once a day, so that it doesn't nag. */
    private fun mention(update: Update) {
        val day = "${update.version} ${now() / DAY}"
        if (store[MENTIONED] == day) return
        if (tell("SeerrTV ${update.version} is out. Get it under Settings.")) store[MENTIONED] = day
    }

    /**
     * The app went out of sight. A waiting update goes in now, because Android closes the app for it. [returning] is true
     * when the viewer was sent to another app and is about to come back, which is a bad time for that.
     */
    fun hidden(returning: Boolean) {
        val (update, file) = ready ?: return
        if (returning || !goesByItself(update)) return
        ready = null
        installer.install(file, mayAsk = false) { result ->
            // Whatever the reason, from here on this version waits for the viewer.
            store[REFUSED] = update.version
            status = UpdateStatus.Available(update, result.problem())
        }
    }

    fun chooseAutomatic(on: Boolean) {
        automatic = on
        store[AUTOMATIC] = if (on) "on" else "off"
        if (!on) return
        store[REFUSED] = null
        if (!installer.allowed && !installer.askPermission()) tell(NO_PERMISSION_PAGE)
        // Looks again right away when nothing is going on.
        lastCheck = null
        if (installer.allowed) shown()
    }

    fun check() {
        if (busy) return
        job?.cancel()
        status = UpdateStatus.Checking
        job = scope.launch {
            val update = try {
                releases.newerThan(version)
            } catch (_: IOException) {
                status = UpdateStatus.Failed("GitHub couldn’t be reached. Try again later.")
                return@launch
            }
            lastCheck = now()
            status = if (update == null) UpdateStatus.UpToDate else UpdateStatus.Available(update)
            if (update != null && goesByItself(update)) prepare(update)
        }
    }

    fun install(update: Update) {
        if (busy) return
        if (!installer.allowed) {
            waitingForPermission = update
            if (!installer.askPermission()) {
                waitingForPermission = null
                status = UpdateStatus.Available(update, NO_PERMISSION_PAGE)
            }
            return
        }
        job?.cancel()
        ready = null
        status = UpdateStatus.Downloading(update, 0f)
        job = scope.launch {
            val file = fileFor(update)
            try {
                releases.download(update, file) { progress -> scope.launch { downloaded(update, progress) } }
            } catch (_: IOException) {
                status = UpdateStatus.Available(update, "The download didn’t work. Try again.")
                return@launch
            }
            status = UpdateStatus.Installing(update)
            installer.install(file, mayAsk = true) { result ->
                if (result != InstallResult.ASKS) status = UpdateStatus.Available(update, result.problem())
            }
        }
    }

    private fun downloaded(update: Update, progress: Float) {
        if (status is UpdateStatus.Downloading) status = UpdateStatus.Downloading(update, progress)
    }

    private val busy get() = status.let { it is UpdateStatus.Checking || it is UpdateStatus.Downloading || it is UpdateStatus.Installing }

    /** One file per version. Older ones are of no more use. */
    private fun fileFor(update: Update): File {
        val file = File(installer.folder, "SeerrTV-${update.version}.apk")
        installer.folder.mkdirs()
        installer.folder.listFiles()?.forEach { if (it != file) it.delete() }
        return file
    }

    private fun InstallResult.problem(): String? = when (this) {
        InstallResult.ASKS, InstallResult.CANCELLED -> null
        InstallResult.OTHER_KEY -> "This TV has a build of SeerrTV with another signing key. Uninstall it first, then install the new one."
        InstallResult.NO_SPACE -> "This TV doesn’t have enough free space for the update."
        InstallResult.FAILED -> "Android didn’t install the update. Try again."
    }

    private companion object {
        const val AUTOMATIC = "updatesAutomatic"
        const val MENTIONED = "updateMentioned"
        const val REFUSED = "updateRefused"
        const val VERSION = "version"
        const val ANSWER_TIME = 20_000L
        const val DAY = 24 * 60 * 60_000L
        const val CHECK_EVERY = 6 * 60 * 60_000L
        const val NOT_ALLOWED = "SeerrTV still needs permission to install apps."
        const val NO_PERMISSION_PAGE = "In the TV’s settings, allow SeerrTV to install unknown apps."
    }
}
