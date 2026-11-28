package io.loadify.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.loadify.core.ui.icons.LoadifyIcon
import io.loadify.core.ui.icons.LoadifyIconView
import io.loadify.core.ui.theme.LoadifyColors
import io.loadify.core.ui.theme.LoadifyDimens
import io.loadify.core.ui.theme.LoadifyShapes
import io.loadify.core.ui.theme.LoadifyTheme

/**
 * Text field: Surface, 1 dp Outline, radius 16, min 52 dp; focus border Magenta
 * 1.5 dp; error border Error plus a caption below (colour is never the only signal). Height grows
 * with font scale.
 */
@Composable
fun LoadifyField(
    state: TextFieldState,
    label: String,
    placeholder: String,
    modifier: Modifier = Modifier,
    leadingIcon: LoadifyIcon? = null,
    error: String? = null,
    imeAction: ImeAction = ImeAction.Done,
    keyboardType: KeyboardType = KeyboardType.Text,
    onImeAction: () -> Unit = {},
    trailing: (@Composable () -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val borderColor = when {
        error != null -> LoadifyColors.Error
        focused -> LoadifyColors.Magenta
        else -> LoadifyColors.Outline
    }
    val borderWidth = if (focused || error != null) 1.5.dp else LoadifyDimens.Hairline
    Column(modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = LoadifyDimens.FieldMinHeight)
                .background(LoadifyColors.Surface, LoadifyShapes.Field)
                .border(borderWidth, borderColor, LoadifyShapes.Field)
                .padding(start = 16.dp, end = if (trailing != null) 6.dp else 16.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            leadingIcon?.let { LoadifyIconView(it, contentDescription = null, tint = LoadifyColors.Muted) }
            Box(Modifier.weight(1f).defaultMinSize(minHeight = 40.dp), contentAlignment = Alignment.CenterStart) {
                if (state.text.isEmpty()) Text(placeholder, style = LoadifyTheme.type.body, color = LoadifyColors.Muted)
                BasicTextField(
                    state = state,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    textStyle = LoadifyTheme.type.body.copy(color = LoadifyColors.OnSurface),
                    cursorBrush = SolidColor(LoadifyColors.Magenta),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = keyboardType,
                        imeAction = imeAction,
                        autoCorrectEnabled = false,
                    ),
                    onKeyboardAction = { onImeAction() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focused = it.isFocused }
                        .semantics {
                            contentDescription = label
                            if (error != null) error(error)
                        },
                )
            }
            trailing?.invoke()
        }
        if (error != null) {
            Row(Modifier.padding(top = 8.dp, start = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LoadifyIconView(
                    LoadifyIcon.Alert,
                    contentDescription = null,
                    size = LoadifyDimens.IconSmall,
                    tint = LoadifyColors.Error,
                )
                Text(error, style = LoadifyTheme.type.caption, color = LoadifyColors.Error)
            }
        }
    }
}
