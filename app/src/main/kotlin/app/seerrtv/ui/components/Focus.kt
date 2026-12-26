package app.seerrtv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import app.seerrtv.ui.StackEntry

/** Puts focus back on the item that had it when the viewer left this screen, or on the first item at the start. */
class ReturnFocus(private val entry: StackEntry) {
    val requester = FocusRequester()
    var target by mutableStateOf<String?>(null)

    fun remember(key: String) {
        entry.lastFocus = key
    }

    fun target(key: String): Modifier = if (key == target) Modifier.focusRequester(requester) else Modifier
}

/**
 * [first] is the key of the item to start on, or null while that isn't known yet. [has] tells whether the remembered
 * item is still there. [allowed] can hold focus back, such as while the viewer is in the menu.
 */
@Composable
fun rememberReturnFocus(
    entry: StackEntry,
    first: String?,
    has: (String) -> Boolean = { true },
    allowed: () -> Boolean = { true },
): ReturnFocus {
    val focus = remember(entry) { ReturnFocus(entry) }
    LaunchedEffect(entry, first != null) {
        if (first == null) return@LaunchedEffect
        focus.target = entry.lastFocus?.takeIf(has) ?: first
        // The item has to be laid out before it can take focus.
        repeat(2) { withFrameNanos { } }
        if (allowed()) focus.requester.tryFocus()
    }
    return focus
}
