package app.seerrtv.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.seerrtv.ui.theme.Icons
import app.seerrtv.ui.theme.Palette
import app.seerrtv.ui.theme.Shapes
import app.seerrtv.ui.theme.Type

@Composable
fun Text(
    text: String,
    style: TextStyle = Type.Body,
    modifier: Modifier = Modifier,
    color: Color = style.color,
    maxLines: Int = Int.MAX_VALUE,
    align: TextAlign? = null,
    minLines: Int = 1,
) = BasicText(
    text,
    modifier,
    style.copy(color = color, textAlign = align ?: style.textAlign),
    maxLines = maxLines,
    minLines = minLines,
    overflow = TextOverflow.Ellipsis,
)

@Composable
fun Icon(icon: ImageVector, tint: Color, size: Dp = 18.dp, modifier: Modifier = Modifier) =
    Image(rememberVectorPainter(icon), null, modifier.size(size), colorFilter = ColorFilter.tint(tint))

/** Anything that the remote can land on. Focus lifts it slightly and draws an ivory ring around it. */
@Composable
fun Focusable(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    corner: Dp = 8.dp,
    lift: Float = 1.06f,
    ring: Boolean = true,
    enabled: Boolean = true,
    onFocus: () -> Unit = {},
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val amount by animateFloatAsState(if (focused) 1f else 0f, tween(120))
    Box(
        modifier
            .zIndex(if (focused) 1f else 0f)
            .onFocusChanged {
                if (it.isFocused && !focused) onFocus()
                focused = it.isFocused
            }
            .clickable(remember { MutableInteractionSource() }, indication = null, enabled = enabled, onClick = onClick)
            // After the focus part, so that lists scroll by the size the item really has. Counting the lift in made them jump.
            .graphicsLayer {
                val scale = 1f + (lift - 1f) * amount
                scaleX = scale
                scaleY = scale
            }
            .drawBehind {
                if (ring && amount > 0f) {
                    val gap = 3.dp.toPx()
                    drawRoundRect(
                        Palette.Ivory.copy(alpha = amount),
                        topLeft = Offset(-gap, -gap),
                        size = Size(size.width + gap * 2, size.height + gap * 2),
                        cornerRadius = CornerRadius((corner.toPx() + gap).coerceAtMost(size.minDimension / 2 + gap)),
                        style = Stroke(2.dp.toPx()),
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) { content(focused) }
}

enum class ButtonKind { PRIMARY, PLAIN, DANGER }

@Composable
fun Button(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    kind: ButtonKind = ButtonKind.PLAIN,
    enabled: Boolean = true,
    busy: Boolean = false,
    onFocus: () -> Unit = {},
) {
    Focusable({ if (!busy && enabled) onClick() }, modifier, corner = 22.dp, lift = 1.04f, ring = false, onFocus = onFocus) { focused ->
        val background by animateColorAsState(
            when {
                focused -> Palette.Ivory
                kind == ButtonKind.PRIMARY && enabled -> Palette.Indigo
                else -> Palette.Raised.copy(alpha = 0.92f)
            },
            tween(140),
        )
        val ink = when {
            !enabled -> Palette.Faint
            focused -> Palette.Ink
            kind == ButtonKind.PRIMARY -> Palette.Ink
            kind == ButtonKind.DANGER -> Palette.Coral
            else -> Palette.Ivory
        }
        Row(
            Modifier.clip(Shapes.Pill).background(background).heightIn(min = 42.dp).padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (busy) Spinner(16.dp, ink) else if (icon != null) Icon(icon, ink, 17.dp)
            Text(label, Type.Label, color = ink, maxLines = 1)
        }
    }
}

/** A choice in a row of choices, such as a genre or a filter. */
@Composable
fun Chip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, onFocus: () -> Unit = {}) {
    Focusable(onClick, modifier, corner = 18.dp, lift = 1.04f, ring = false, onFocus = onFocus) { focused ->
        Box(
            Modifier.clip(Shapes.Pill)
                .background(if (focused) Palette.Ivory else if (selected) Palette.Ivory.copy(alpha = 0.2f) else Color.Transparent)
                .padding(horizontal = 15.dp, vertical = 8.dp),
        ) {
            Text(label, Type.Label, color = if (focused) Palette.Ink else if (selected) Palette.Ivory else Palette.Soft, maxLines = 1)
        }
    }
}

@Composable
fun Spinner(size: Dp = 28.dp, color: Color = Palette.Soft) {
    val angle by rememberInfiniteTransition().animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = { it }), RepeatMode.Restart))
    Canvas(Modifier.size(size)) {
        val width = this.size.minDimension / 9
        drawArc(
            color, angle, 270f, false,
            topLeft = Offset(width / 2, width / 2),
            size = Size(this.size.width - width, this.size.height - width),
            style = Stroke(width, cap = StrokeCap.Round),
        )
    }
}

/** Space held for something that is still loading. */
@Composable
fun Placeholder(modifier: Modifier, shape: Shape = Shapes.Card) {
    val glow by rememberInfiniteTransition().animateFloat(0.5f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse))
    Box(modifier.graphicsLayer { alpha = glow }.clip(shape).background(Palette.Surface))
}

/** A problem or an empty list, with the one action that helps. */
@Composable
fun Notice(title: String, detail: String, modifier: Modifier = Modifier, action: String? = null, icon: ImageVector = Icons.RefreshCw, onAction: () -> Unit = {}) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, Type.Heading)
        Text(detail, Type.Body, Modifier.widthIn(max = 420.dp), align = TextAlign.Center)
        if (action != null) Button(action, onAction, Modifier.padding(top = 10.dp).focusOnce(), icon)
    }
}

/** Takes focus when it first appears. */
@Composable
fun Modifier.focusOnce(key: Any? = Unit): Modifier {
    val requester = remember { FocusRequester() }
    LaunchedEffect(key) { requester.tryFocus() }
    return focusRequester(requester)
}

/** Asks for focus. The target can be gone by the time this runs, which is harmless. */
fun FocusRequester.tryFocus() {
    try {
        requestFocus()
    } catch (_: IllegalStateException) {
    }
}

@Composable
fun Dot() = Box(Modifier.size(3.dp).clip(CircleShape).background(Palette.Faint))
