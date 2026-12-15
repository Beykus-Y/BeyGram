package com.beykus.beygram.ui.screens.music.yandex

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.glassCard
import com.beykus.beygram.ui.design.styledShape
import com.beykus.beygram.ui.screens.music.MusicScreenGutter

/**
 * Entry to the text-wave composer on the Yandex tab. It is a real card under the wave hero, so the feature is found
 * without opening the wave settings: a single sentence, the promise of a text prompt, and a quiet arrow.
 */
@Composable
internal fun YandexLumenEntryCard(
    readyName: String?,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val shape = styledShape(24.dp)
    Box(
        modifier
            .fillMaxWidth()
            .padding(horizontal = MusicScreenGutter)
            .heightIn(min = 96.dp)
            .clip(shape)
            .glassCard(design, palette.surface.copy(alpha = 0.9f), palette.textSecondary, shape)
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(palette.accent.copy(alpha = 0.20f), Color.Transparent),
                        center = Offset(size.width * 0.92f, size.height * 0.05f),
                        radius = size.width * 0.62f,
                    ),
                    radius = size.width * 0.62f,
                    center = Offset(size.width * 0.92f, size.height * 0.05f),
                )
            }
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(palette.accentSoft)
                    .border(0.75.dp, palette.accentInk.copy(alpha = 0.25f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = palette.accentInk, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    stringResource(R.string.yandex_lumen_entry_title),
                    color = palette.textPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    readyName?.let { stringResource(R.string.yandex_lumen_entry_ready, it) }
                        ?: stringResource(R.string.yandex_lumen_entry_subtitle),
                    color = palette.textSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(palette.surface2.copy(alpha = 0.8f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.ArrowForward,
                    contentDescription = null,
                    tint = palette.accentInk,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}