package app.seerrtv.platform

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.seerrtv.BuildConfig

/** The remote's side of a playing trailer. */
class TrailerControl {
    internal var send: (String) -> Unit = {}

    fun toggle() = send("toggle()")
    fun play() = send("play()")
    fun pause() = send("pause()")
    fun skip(seconds: Int) = send("skip($seconds)")
}

private const val TAG = "SeerrTrailer"

/** What the page tells the app. It carries nothing but these signals, because YouTube's own page can reach it as well. */
private class Signals(private val onReady: () -> Unit, private val onEnd: () -> Unit, private val onFail: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun ready() { main.post(onReady) }

    @JavascriptInterface
    fun ended() { main.post(onEnd) }

    @JavascriptInterface
    fun failed() { main.post(onFail) }

    /** The picture size YouTube chose. Only written down after `adb shell setprop log.tag.SeerrTrailer DEBUG`. */
    @JavascriptInterface
    fun quality(text: String) {
        if (Log.isLoggable(TAG, Log.DEBUG)) Log.d(TAG, text.take(200))
    }
}

/**
 * YouTube's own embedded player, which is the only way YouTube allows its videos inside another app. [onFail] is called when
 * it can't play the video, such as when its owner keeps it to YouTube itself, or when the TV has no web view.
 */
@Composable
fun TrailerPlayer(video: String, control: TrailerControl, modifier: Modifier, onReady: () -> Unit, onEnd: () -> Unit, onFail: () -> Unit) {
    val context = LocalContext.current
    val ready by rememberUpdatedState(onReady)
    val end by rememberUpdatedState(onEnd)
    val fail by rememberUpdatedState(onFail)
    val web = remember { createPlayer(context, video, Signals({ ready() }, { end() }, { fail() })) }
    if (web == null) {
        LaunchedEffect(Unit) { fail() }
        return
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(web) {
        control.send = { web.evaluateJavascript(it, null) }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                control.pause()
                web.onPause()
            } else if (event == Lifecycle.Event.ON_START) web.onResume()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            control.send = {}
        }
    }
    AndroidView({ web }, modifier, onRelease = { it.destroy() })
}

@SuppressLint("SetJavaScriptEnabled")
private fun createPlayer(context: Context, video: String, signals: Signals): WebView? {
    // Ids are letters, digits, - and _. Anything else has no business in the page.
    if (!video.all { it.isLetterOrDigit() || it == '-' || it == '_' }) return null
    val web = try {
        WebView(context)
    } catch (_: RuntimeException) {
        return null // The TV has no web view, or is updating it right now.
    }
    // Left to wrap its content, a web view lays its page out with no height at all: a trailer that is only heard.
    web.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    web.settings.javaScriptEnabled = true
    // Lets YouTube keep what it learned about this TV and its connection, instead of starting low every time.
    web.settings.domStorageEnabled = true
    web.settings.mediaPlaybackRequiresUserGesture = false
    web.setBackgroundColor(android.graphics.Color.BLACK)
    web.keepScreenOn = true
    // The remote stays with the app, which passes on what it means.
    web.isFocusable = false
    web.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
    web.webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

        // Without this, Android closes the whole app when a TV short of memory drops the player.
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            signals.failed()
            return true
        }
    }
    web.addJavascriptInterface(signals, "app")
    // YouTube wants to know which app is asking, by its id. The address of the page is what tells it.
    val self = "https://${BuildConfig.APPLICATION_ID}"
    web.loadDataWithBaseURL("$self/", page(video, self), "text/html", "utf-8", null)
    return web
}

private fun page(video: String, self: String) = """
<!DOCTYPE html>
<html><head>
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="referrer" content="strict-origin-when-cross-origin">
<style>html, body, #player { margin: 0; width: 100%; height: 100%; background: #000; overflow: hidden; border: 0; }</style>
</head><body><div id="player"></div>
<script>
var player, usable = false;
function onYouTubeIframeAPIReady() {
  player = new YT.Player('player', {
    width: '100%', height: '100%', videoId: '$video',
    playerVars: { autoplay: 1, playsinline: 1, rel: 0, fs: 0, disablekb: 1, iv_load_policy: 3, origin: '$self' },
    events: {
      onReady: function () { usable = true; app.ready(); player.playVideo(); },
      onStateChange: function (e) { if (e.data === YT.PlayerState.ENDED) app.ended(); },
      onError: function () { app.failed(); },
      onPlaybackQualityChange: function (e) {
        app.quality(e.data + ' of ' + player.getAvailableQualityLevels() + ' in ' + innerWidth + 'x' + innerHeight + ' at ' + devicePixelRatio + ', ' + player.getCurrentTime() + ' s');
      },
      onApiChange: hideCaptions
    }
  });
}
// YouTube turns captions on for some viewers, and has no setting to start without them. It says so here once they load.
function hideCaptions() {
  if (player.getOptions().indexOf('captions') < 0) return;
  player.setOption('captions', 'track', {});
  player.unloadModule('captions');
}
function play() { if (usable) player.playVideo(); }
function pause() { if (usable) player.pauseVideo(); }
function toggle() {
  if (!usable) return;
  var state = player.getPlayerState();
  if (state === YT.PlayerState.PLAYING || state === YT.PlayerState.BUFFERING) pause(); else play();
}
function skip(seconds) { if (usable) player.seekTo(Math.max(0, player.getCurrentTime() + seconds), true); }
</script>
<script src="https://www.youtube.com/iframe_api" onerror="app.failed()"></script>
</body></html>
""".trimIndent()
