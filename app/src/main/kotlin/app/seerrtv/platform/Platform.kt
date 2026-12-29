@file:OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)

package app.seerrtv.platform

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import app.seerrtv.BuildConfig
import app.seerrtv.R
import app.seerrtv.data.KeyValueStore
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlinx.coroutines.Dispatchers
import okhttp3.Dispatcher
import okhttp3.OkHttpClient

/*
 * The Android side of the few things that Compose doesn't offer on every platform. Everything outside this
 * file and MainActivity is plain Compose, which lets the screens run in desktop tests too.
 */

val AppVersion: String = BuildConfig.VERSION_NAME

val DisplayFont = FontFamily(Font(R.font.google_sans_bold, FontWeight.Bold))

val BodyFont = FontFamily(
    Font(R.font.figtree_regular, FontWeight.Normal),
    Font(R.font.figtree_medium, FontWeight.Medium),
    Font(R.font.figtree_semibold, FontWeight.SemiBold),
)

/** Artwork from the web. [onDone] is called once it is ready to show, or can't be loaded. */
@Composable
fun RemoteImage(
    url: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.Center,
    fadeMillis: Int = 200,
    onDone: () -> Unit = {},
) {
    if (url == null) return
    val context = LocalContext.current
    val request = remember(url) { ImageRequest.Builder(context).data(url).crossfade(fadeMillis).build() }
    AsyncImage(
        request, contentDescription = null, modifier = modifier, contentScale = contentScale, alignment = alignment,
        onSuccess = { onDone() }, onError = { onDone() },
    )
}

@Composable
fun OnBack(enabled: Boolean = true, action: () -> Unit) = BackHandler(enabled, action)

/**
 * Scrolls so that the focused item always rests at the same place, the way TV rows behave, instead of only just
 * into view. [pivot] is the distance in pixels from the start of the list.
 */
@Composable
fun PivotScroll(pivot: () -> Float, content: @Composable () -> Unit) {
    val current = rememberUpdatedState(pivot)
    val spec = remember {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
                offset - current.value()
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec, content = content)
}

/** Focus entering this group goes to the child that had it last, or else to [fallback]. */
fun Modifier.restoreFocus(fallback: FocusRequester? = null): Modifier =
    if (fallback == null) focusRestorer() else focusRestorer(fallback)

/** Focus entering this group always goes to [target]. */
fun Modifier.enterAt(target: FocusRequester): Modifier = focusProperties { onEnter = { target.requestFocus() } }

/** Opens a web address, such as a trailer, in whichever app handles it. */
@Composable
fun rememberUrlOpener(): (String) -> Boolean {
    val context = LocalContext.current
    return remember(context) {
        { url ->
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            } catch (_: ActivityNotFoundException) {
                false
            }
        }
    }
}

/** An app that plays YouTube's videos. */
class YouTubeApp(val name: String, internal val id: String)

private val YouTubeApps = listOf(
    YouTubeApp("TizenTube", "io.gh.reisxd.tizentube.cobalt"),
    YouTubeApp("YouTube", "com.google.android.youtube.tv"),
    YouTubeApp("YouTube", "com.google.android.youtube"),
)

/** Opens a YouTube video in the app for it. [app] is null when the TV has none, and then whatever opens web pages gets it. */
class YouTubeOpener(val app: YouTubeApp?, val open: (video: String) -> Boolean)

@Composable
fun rememberYouTubeOpener(): YouTubeOpener {
    val context = LocalContext.current
    val openUrl = rememberUrlOpener()
    return remember(context) {
        fun intent(video: String, app: YouTubeApp) =
            Intent(Intent.ACTION_VIEW, Uri.parse(watchUrl(video))).setPackage(app.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // An app that is installed but turned off isn't found here. The manifest names the ones to look for.
        val app = YouTubeApps.firstOrNull { intent("x", it).resolveActivity(context.packageManager) != null }
        YouTubeOpener(app) { video ->
            try {
                if (app == null) openUrl(watchUrl(video)) else {
                    context.startActivity(intent(video, app))
                    true
                }
            } catch (_: ActivityNotFoundException) {
                openUrl(watchUrl(video))
            }
        }
    }
}

private fun watchUrl(video: String) = "https://www.youtube.com/watch?v=$video"

/** Goes back to the app that was in front before this one. */
@Composable
fun rememberLeave(): () -> Unit {
    val activity = LocalActivity.current
    return remember(activity) { { activity?.moveTaskToBack(true) } }
}

/**
 * Loads artwork without getting in the way of the screen. TVs have few and slow processor cores, so pictures are decoded
 * two at a time, which leaves room for drawing. More of them download at once than usual, since most of that is waiting.
 */
fun imageLoader(context: Context): ImageLoader {
    val http = OkHttpClient.Builder().dispatcher(Dispatcher().apply { maxRequestsPerHost = 10 }).build()
    return ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { http })) }
        .decoderCoroutineContext(Dispatchers.IO.limitedParallelism(2))
        .build()
}

class PreferencesStore(context: Context) : KeyValueStore {
    private val preferences = context.getSharedPreferences("seerr", Context.MODE_PRIVATE)
    override fun get(key: String): String? = preferences.getString(key, null)
    override fun set(key: String, value: String?) = preferences.edit().putString(key, value).apply()
}
