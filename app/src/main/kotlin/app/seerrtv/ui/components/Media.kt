package app.seerrtv.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.seerrtv.data.Genre
import app.seerrtv.data.MediaItem
import app.seerrtv.data.MediaStatus
import app.seerrtv.data.PersonItem
import app.seerrtv.data.RequestStatus
import app.seerrtv.data.Session
import app.seerrtv.platform.RemoteImage
import app.seerrtv.ui.theme.Icons
import app.seerrtv.ui.theme.Palette
import app.seerrtv.ui.theme.Shapes
import app.seerrtv.ui.theme.Type
import app.seerrtv.ui.theme.easedStops
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

data class StatusLook(val label: String, val icon: ImageVector, val color: Color)

fun mediaStatusLook(status: Int): StatusLook? = when (status) {
    MediaStatus.PENDING -> StatusLook("Waiting for approval", Icons.Clock, Palette.Amber)
    MediaStatus.PROCESSING -> StatusLook("Requested", Icons.Download, Palette.Indigo)
    MediaStatus.PARTIALLY_AVAILABLE -> StatusLook("Partly available", Icons.Layers, Palette.Green)
    MediaStatus.AVAILABLE -> StatusLook("Available", Icons.Check, Palette.Green)
    MediaStatus.BLOCKLISTED -> StatusLook("Blocklisted", Icons.EyeOff, Palette.Coral)
    else -> null
}

fun requestStatusLook(status: Int, mediaStatus: Int): StatusLook = when (status) {
    RequestStatus.PENDING -> StatusLook("Waiting for approval", Icons.Clock, Palette.Amber)
    RequestStatus.DECLINED -> StatusLook("Declined", Icons.X, Palette.Coral)
    RequestStatus.FAILED -> StatusLook("Failed", Icons.X, Palette.Coral)
    else -> when (mediaStatus) {
        MediaStatus.AVAILABLE, MediaStatus.PARTIALLY_AVAILABLE -> mediaStatusLook(mediaStatus)!!
        else -> if (status == RequestStatus.COMPLETED) StatusLook("Completed", Icons.Check, Palette.Green)
        else StatusLook("Approved", Icons.Download, Palette.Indigo)
    }
}

@Composable
fun StatusLabel(look: StatusLook, modifier: Modifier = Modifier) = Row(
    modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Icon(look.icon, look.color, 14.dp)
    Text(look.label, Type.Small, color = look.color, maxLines = 1)
}

@Composable
private fun StatusBadge(look: StatusLook, modifier: Modifier) =
    Box(modifier.size(20.dp).clip(CircleShape).background(look.color), Alignment.Center) { Icon(look.icon, Palette.Ink, 12.dp) }

/** Poster artwork, with the title in its place when there is none. */
@Composable
fun Poster(url: String?, title: String, modifier: Modifier = Modifier) {
    Box(modifier.clip(Shapes.Card).background(Palette.Surface), Alignment.Center) {
        if (url == null) Text(title, Type.Small, Modifier.padding(10.dp), maxLines = 4, align = TextAlign.Center)
        RemoteImage(url, Modifier.fillMaxSize())
    }
}

@Composable
fun MediaCard(
    session: Session,
    item: MediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showTitle: Boolean = false,
    onFocus: () -> Unit = {},
) {
    Focusable(onClick, modifier, onFocus = onFocus) { focused ->
        Column {
            Box {
                Poster(session.image(item.posterPath, "w342"), item.title, Modifier.fillMaxWidth().aspectRatio(2f / 3f))
                mediaStatusLook(session.statusOf(item))?.let { StatusBadge(it, Modifier.align(Alignment.TopEnd).padding(6.dp)) }
                if (showTitle) CardCaption(item.title, item.caption ?: item.year, focused, Modifier.align(Alignment.BottomStart))
            }
        }
    }
}

/** Title over the foot of a card, shown only while the card has focus so that the artwork stays clear. */
@Composable
private fun CardCaption(title: String, detail: String?, visible: Boolean, modifier: Modifier) {
    if (!visible) return
    Column(
        modifier.fillMaxWidth().clip(Shapes.Card)
            .background(Brush.verticalGradient(0f to Color.Transparent, 0.4f to Palette.Ink.copy(alpha = 0.9f), 1f to Palette.Ink.copy(alpha = 0.97f)))
            .padding(start = 9.dp, end = 9.dp, top = 28.dp, bottom = 8.dp),
    ) {
        Text(title, Type.Small, color = Palette.Ivory, maxLines = 2)
        if (!detail.isNullOrBlank()) Text(detail, Type.Small, maxLines = 1)
    }
}

@Composable
fun PersonCard(session: Session, person: PersonItem, onClick: () -> Unit, modifier: Modifier = Modifier, onFocus: () -> Unit = {}) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Focusable(onClick, Modifier.fillMaxWidth().aspectRatio(1f), corner = 200.dp, onFocus = onFocus) {
            Box(Modifier.fillMaxSize().clip(CircleShape).background(Palette.Raised), Alignment.Center) {
                Text(person.name.split(' ').filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1) }, Type.Heading, color = Palette.Soft)
                RemoteImage(session.image(person.profilePath, "w185"), Modifier.fillMaxSize())
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(person.name, Type.Small, color = Palette.Ivory, maxLines = 1, align = TextAlign.Center)
            Text(person.role.orEmpty(), Type.Small, color = Palette.Faint, maxLines = 1, align = TextAlign.Center)
        }
    }
}

@Composable
fun GenreCard(session: Session, genre: Genre, onClick: () -> Unit, modifier: Modifier = Modifier, onFocus: () -> Unit = {}) {
    Focusable(onClick, modifier, onFocus = onFocus) {
        Box(Modifier.fillMaxSize().clip(Shapes.Card).background(Palette.Raised), Alignment.BottomStart) {
            RemoteImage(session.image(genre.backdrops.firstOrNull(), "w780"), Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Palette.Ink.copy(alpha = 0.15f), Palette.Ink.copy(alpha = 0.85f)))))
            Text(genre.name, Type.Heading, Modifier.padding(12.dp), maxLines = 1)
        }
    }
}

/** A studio or a network. Their names are set in type, so that they all read equally well from the couch. */
@Composable
fun BrandCard(name: String, onClick: () -> Unit, modifier: Modifier = Modifier, onFocus: () -> Unit = {}) {
    Focusable(onClick, modifier, onFocus = onFocus) { focused ->
        Box(Modifier.fillMaxSize().clip(Shapes.Card).background(if (focused) Palette.Ivory else Palette.Raised).padding(12.dp), Alignment.Center) {
            Text(name, Type.Heading, color = if (focused) Palette.Ink else Palette.Ivory, maxLines = 2, align = TextAlign.Center)
        }
    }
}

private val ShadeAcross = Brush.horizontalGradient(*easedStops(0f, Palette.Ink, 1f, Palette.Ink.copy(alpha = 0.1f)))
private val ShadeDown = Brush.verticalGradient(*easedStops(0.3f, Palette.Ink.copy(alpha = 0.15f), 1f, Palette.Ink))

/** Full-screen artwork behind a screen. It changes only once the viewer rests on something. */
@Composable
fun Backdrop(url: String?, modifier: Modifier = Modifier, settleMillis: Long = 300) {
    val wanted by rememberUpdatedState(url)
    var shown by remember { mutableStateOf<String?>(null) }
    var next by remember { mutableStateOf<String?>(null) }
    var ready by remember { mutableStateOf<String?>(null) }
    var leaving by remember { mutableStateOf(false) }
    val fade = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            val target = snapshotFlow { wanted }.first { it != shown }
            if (shown != null) delay(settleMillis)
            if (wanted != target) continue
            next = target
            // Nothing fades before it has loaded, and what has started to fade in stays until it is all there.
            snapshotFlow { target == null || ready == target || wanted != target }.first { it }
            if (wanted == target) {
                leaving = target == null
                fade.animateTo(1f, tween(350))
                shown = target
                leaving = false
            }
            next = null
            fade.snapTo(0f)
        }
    }
    Box(modifier.fillMaxSize()) {
        // The shade has the artwork's own bounds, so that it is solid exactly where the artwork ends.
        Box(Modifier.align(Alignment.TopEnd).fillMaxHeight(0.86f).aspectRatio(16f / 9f)) {
            listOfNotNull(shown, next).distinct().forEach { artwork ->
                key(artwork) {
                    RemoteImage(
                        artwork,
                        Modifier.fillMaxSize().graphicsLayer {
                            // One picture needs no layer of its own to be see-through, which spares the TV a full-screen copy.
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                            alpha = if (artwork != shown) fade.value else if (leaving) 1f - fade.value else 1f
                        },
                        alignment = Alignment.TopCenter, fadeMillis = 0, onDone = { ready = artwork },
                    )
                }
            }
            Box(Modifier.fillMaxSize().background(ShadeAcross).background(ShadeDown))
        }
    }
}

/** Year, rating and similar facts on one line, separated by dots. */
@Composable
fun Facts(facts: List<String>, rating: Double, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
        if (rating > 0) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Star, Palette.Amber, 13.dp)
                Text("%.1f".format(rating), Type.Small, color = Palette.Ivory)
            }
        }
        facts.forEachIndexed { i, fact ->
            if (i > 0 || rating > 0) Dot()
            Text(fact, Type.Small, maxLines = 1)
        }
    }
}
