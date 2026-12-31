package app.seerrtv.platform

import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import app.seerrtv.ui.InstallResult
import app.seerrtv.ui.Installer
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/**
 * Installs the app's own updates through Android's package installer. Android itself refuses an APK of another app or one
 * that is signed with another key.
 */
class ApkInstaller(private val context: Context) : Installer {

    override val folder get() = File(context.cacheDir, "updates")

    // Before Android 8 the choice isn't made per app, and Android's own question leads there.
    override val allowed get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    override val silent get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    override fun askPermission(): Boolean {
        val mine = Uri.parse("package:${context.packageName}")
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            // Some TVs only have the page that lists every app.
            (open(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, mine)) || open(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)))
    }

    private fun open(intent: Intent) = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    override fun install(apk: File, mayAsk: Boolean, onResult: (InstallResult) -> Unit) {
        val main = Handler(Looper.getMainLooper())
        thread(name = "install") {
            val installer = context.packageManager.packageInstaller
            var id = -1
            try {
                installer.mySessions.forEach { abandon(it.sessionId) } // Left over from attempts that were never finished.
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                params.setAppPackageName(context.packageName)
                params.setSize(apk.length())
                if (silent) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                id = installer.createSession(params)
                waiting[id] = { result, question ->
                    main.post {
                        if (question != null) {
                            // The answer comes as another result.
                            if (!mayAsk) {
                                waiting.remove(id)
                                abandon(id)
                            } else if (!open(question)) {
                                waiting.remove(id)
                                return@post onResult(InstallResult.FAILED)
                            }
                        } else {
                            waiting.remove(id)
                        }
                        onResult(result)
                    }
                }
                installer.openSession(id).use { session ->
                    session.openWrite("SeerrTV.apk", 0, apk.length()).use { output ->
                        apk.inputStream().use { it.copyTo(output) }
                        session.fsync(output)
                    }
                    // Android adds the result to this intent, which needs it to be mutable.
                    val mutable = if (silent) PendingIntent.FLAG_MUTABLE else 0
                    val answer = PendingIntent.getBroadcast(
                        context, id, Intent(context, InstallReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or mutable,
                    )
                    session.commit(answer.intentSender)
                }
            } catch (e: Exception) {
                if (e !is IOException && e !is SecurityException && e !is IllegalStateException && e !is IllegalArgumentException) throw e
                waiting.remove(id)
                if (id >= 0) abandon(id)
                main.post { onResult(InstallResult.FAILED) }
            }
        }
    }

    private fun abandon(session: Int) = try {
        context.packageManager.packageInstaller.abandonSession(session)
    } catch (_: SecurityException) {
        // It is gone already.
    }

    internal companion object {
        /** Who to tell about each installation. */
        val waiting = ConcurrentHashMap<Int, (InstallResult, question: Intent?) -> Unit>()
    }
}

/** Gets Android's answers about an installation. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val tell = ApkInstaller.waiting[intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)] ?: return
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_SUCCESS -> Unit // Android closes this version.
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION") // Its replacement is broken on Android 13.
                val question = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                tell(if (question == null) InstallResult.FAILED else InstallResult.ASKS, question)
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> tell(InstallResult.CANCELLED, null)
            PackageInstaller.STATUS_FAILURE_CONFLICT -> tell(InstallResult.OTHER_KEY, null)
            PackageInstaller.STATUS_FAILURE_STORAGE -> tell(InstallResult.NO_SPACE, null)
            else -> tell(InstallResult.FAILED, null)
        }
    }
}
