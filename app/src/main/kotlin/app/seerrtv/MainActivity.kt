package app.seerrtv

import android.app.Application
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import app.seerrtv.data.TitleLink
import app.seerrtv.platform.ApkInstaller
import app.seerrtv.platform.AppVersion
import app.seerrtv.platform.PreferencesStore
import app.seerrtv.platform.imageLoader
import app.seerrtv.ui.App
import app.seerrtv.ui.AppState
import coil3.PlatformContext
import coil3.SingletonImageLoader

class SeerrApplication : Application(), SingletonImageLoader.Factory {
    /** Lives as long as the process, so that leaving the app and coming back keeps the viewer's place. */
    val state by lazy { AppState(PreferencesStore(this), ApkInstaller(this), AppVersion).also { it.start() } }

    override fun newImageLoader(context: PlatformContext) = imageLoader(context)
}

class MainActivity : ComponentActivity() {
    private val state get() = (application as SeerrApplication).state

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A recreated activity still holds the intent that first started it, which has been dealt with already.
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) handle(intent)
        setContent { App(state) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        state.shown()
    }

    override fun onStop() {
        super.onStop()
        state.hidden()
    }

    private fun handle(intent: Intent) {
        val address = intent.data?.takeIf { intent.action == Intent.ACTION_VIEW }
        if (address?.scheme == TitleLink.SCHEME) state.open(TitleLink.parse(address.toString())) else state.openedByViewer()
    }
}
