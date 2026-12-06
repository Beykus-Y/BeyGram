package com.beykus.beygram.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.beykus.beygram.R
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.SearchFieldVariant

/**
 * Allow taller text at increased Android font scales without bloating the standard 48dp search pill.
 * The cap keeps searches usable on short phones while remaining tall enough for 2x body text.
 */
internal fun searchFieldMinHeightDp(fontScale: Float, baseHeightDp: Float = 48f): Float =
    (baseHeightDp * fontScale.coerceAtLeast(1f)).coerceAtMost(maxOf(72f, baseHeightDp))

/** Поле поиска в виде пилюли. [placeholder] показывается, пока поле пустое. */
@Composable
internal fun SearchField(
    query: String,
    onChange: (String) -> Unit,
    placeholder: String,
    onSearch: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val keyboard = LocalSoftwareKeyboardController.current
    val minHeight = searchFieldMinHeightDp(LocalDensity.current.fontScale, design.mainScreen.searchHeight.value).dp
    BasicTextField(
        value = query,
        onValueChange = onChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = {
            if (onSearch != null) onSearch() else keyboard?.hide()
        }),
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.textPrimary),
        cursorBrush = SolidColor(palette.accent),
        modifier = Modifier.fillMaxWidth().heightIn(min = minHeight).searchFieldSurface()
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            // BasicTextField draws the placeholder in its decoration box, which is outside the text-field semantics.
            // Expose it as the stable field label; hintText is unavailable in the Compose version used by this project.
            .semantics { contentDescription = placeholder }
            .padding(horizontal = 16.dp),
        decorationBox = { inner ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Text(placeholder, color = palette.textSecondary, style = MaterialTheme.typography.bodyLarge)
                    inner()
                }
                if (query.isNotEmpty()) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.components_clear_search), tint = palette.textSecondary,
                        modifier = Modifier.size(48.dp).clip(CircleShape).clickable(role = androidx.compose.ui.semantics.Role.Button) { onChange("") }.padding(12.dp))
                }
            }
        }
    )
}

/**
 * The same pill as [SearchField] that only opens a search somewhere else when tapped, such as the field at the top of
 * the music screen. It holds no text and never takes focus.
 */
@Composable
internal fun SearchFieldButton(placeholder: String, onClick: () -> Unit) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val minHeight = searchFieldMinHeightDp(LocalDensity.current.fontScale, design.mainScreen.searchHeight.value).dp
    Row(
        Modifier.fillMaxWidth().heightIn(min = minHeight).searchFieldSurface()
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            placeholder,
            color = palette.textSecondary,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Shape, fill and border of the search pill in the current design style. */
@Composable
private fun Modifier.searchFieldSurface(): Modifier {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val shape = RoundedCornerShape(design.shapes.search)
    val fill = when (design.components.search) {
        SearchFieldVariant.Filled -> if (design.style == DesignStyle.Material3) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            palette.surface2
        }
        SearchFieldVariant.Outlined -> palette.surface
        // A sunken wash of the text colour: the pane under the field has the surface colour, a surface fill would vanish.
        SearchFieldVariant.Glass -> palette.textPrimary.copy(alpha = 0.07f)
    }
    return this.clip(shape).background(fill).then(
        if (design.components.search == SearchFieldVariant.Outlined) {
            Modifier.border(1.dp, palette.divider, shape)
        } else if (design.components.search == SearchFieldVariant.Glass) {
            Modifier.border(1.dp, palette.textSecondary.copy(alpha = 0.18f), shape)
        } else {
            Modifier
        }
    )
}
