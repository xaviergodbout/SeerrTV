package app.seerrtv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.seerrtv.ui.theme.Palette
import app.seerrtv.ui.theme.Shapes
import app.seerrtv.ui.theme.Type

/**
 * A text field for remotes. It behaves like a button until it is pressed, so that moving past it doesn't open the
 * keyboard, and gives focus back to itself or the next field when typing ends.
 */
@Composable
fun TextInput(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    hint: String = "",
    secret: Boolean = false,
    keyboard: KeyboardType = KeyboardType.Text,
    last: Boolean = false,
    onDone: () -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    val outer = remember { FocusRequester() }
    val inner = remember { FocusRequester() }
    val focus = LocalFocusManager.current

    LaunchedEffect(editing) { if (editing) inner.tryFocus() }

    fun stop(then: () -> Unit) {
        outer.tryFocus()
        editing = false
        then()
    }

    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(label, Type.Small)
        Box(
            modifier
                .focusRequester(outer)
                .onFocusChanged { focused = it.isFocused }
                .clickable(remember { MutableInteractionSource() }, indication = null) { editing = true }
                .fillMaxWidth()
                .height(48.dp)
                .clip(Shapes.Card)
                .background(if (editing) Palette.Raised else Palette.Surface)
                .border(2.dp, if (focused || editing) Palette.Ivory else Palette.Line, Shapes.Card)
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty()) Text(hint, Type.Label, color = Palette.Faint, maxLines = 1)
            BasicTextField(
                value,
                onChange,
                Modifier
                    .fillMaxWidth()
                    .focusProperties { canFocus = editing }
                    .focusRequester(inner)
                    .onPreviewKeyEvent {
                        if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (it.key) {
                            Key.Back, Key.Escape -> stop { }
                            Key.DirectionDown -> stop { focus.moveFocus(FocusDirection.Down) }
                            Key.DirectionUp -> stop { focus.moveFocus(FocusDirection.Up) }
                            else -> return@onPreviewKeyEvent false
                        }
                        true
                    },
                textStyle = Type.Label,
                singleLine = true,
                cursorBrush = SolidColor(Palette.Ivory),
                visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(
                    autoCorrect = false,
                    keyboardType = if (secret) KeyboardType.Password else keyboard,
                    imeAction = if (last) ImeAction.Done else ImeAction.Next,
                ),
                keyboardActions = KeyboardActions(
                    onDone = { stop(onDone) },
                    onNext = { stop { focus.moveFocus(FocusDirection.Down) } },
                ),
            )
        }
    }
}
