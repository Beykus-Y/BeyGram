package com.beykus.beygram.ui.screens.playback

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beykus.beygram.R
import com.beykus.beygram.data.music.provider.ProviderSpecialAudio
import com.beykus.beygram.data.music.provider.ProviderTracks
import com.beykus.beygram.playback.KaraokePlayback
import com.beykus.beygram.playback.KaraokeUiState
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.glassCard
import com.beykus.beygram.ui.design.styledShape

/**
 * The vocal switch of a karaoke-capable track: «С вокалом» / «Без вокала». It appears in the player under the title and
 * in the lyrics header, so the mode is part of the music surface rather than a hidden audio setting. The service's
 * instrumental can take a few seconds; that state and an unavailable resource are shown in place, never as silent
 * substitution.
 */
@Composable
internal fun KaraokeVocalSwitch(
    trackKey: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val track = ProviderTracks.byKey(trackKey) ?: return
    if (ProviderSpecialAudio.KARAOKE !in track.specialAudio) return
    val context = LocalContext.current
    val state by KaraokePlayback.state.collectAsStateWithLifecycle()
    val here = state.trackKey == trackKey
    KaraokeVocalSwitchContent(
        enabled = here && state.enabled,
        loading = here && state.loading,
        unavailable = here && state.failure != null,
        compact = compact,
        onSelectVocals = {
            if (here && state.enabled) {
                KaraokePlayback.toggle(context) { failure ->
                    Toast.makeText(context, R.string.music_provider_karaoke_failed, Toast.LENGTH_SHORT).show()
                }
            }
        },
        onSelectInstrumental = {
            if (!(here && state.enabled)) {
                KaraokePlayback.toggle(context) { failure ->
                    Toast.makeText(context, R.string.music_provider_karaoke_failed, Toast.LENGTH_SHORT).show()
                }
            }
        },
        modifier = modifier,
    )
}

/** The switch without the provider/player dependencies, for screenshot tests and the production wrapper above. */
@Composable
internal fun KaraokeVocalSwitchContent(
    enabled: Boolean,
    loading: Boolean,
    unavailable: Boolean,
    compact: Boolean,
    onSelectVocals: () -> Unit,
    onSelectInstrumental: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = beyGramPalette()
    val design = LocalDesignSystem.current
    val shape = CircleShape
    val height = if (compact) 34.dp else 38.dp
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        if (loading) {
            Row(
                Modifier
                    .heightIn(min = height)
                    .clip(shape)
                    .background(palette.accentSoft.copy(alpha = 0.65f))
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Icon(Icons.Rounded.GraphicEq, null, tint = palette.accentInk, modifier = Modifier.size(15.dp))
                Text(
                    stringResource(R.string.music_provider_karaoke_loading),
                    color = palette.accentInk,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        } else {
            Row(
                Modifier
                    .heightIn(min = height)
                    .clip(shape)
                    .glassCard(design, palette.surface2.copy(alpha = 0.85f), palette.textSecondary, shape)
                    .padding(3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VocalSegment(
                    label = stringResource(R.string.music_provider_karaoke_on),
                    icon = Icons.Rounded.Mic,
                    selected = !enabled,
                    compact = compact,
                    onClick = onSelectVocals,
                )
                VocalSegment(
                    label = stringResource(R.string.music_provider_karaoke_off),
                    icon = Icons.Rounded.MicOff,
                    selected = enabled,
                    compact = compact,
                    onClick = onSelectInstrumental,
                )
            }
        }
        if (unavailable && !loading) {
            Text(
                stringResource(R.string.music_provider_karaoke_failed),
                color = palette.warningText,
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
    }
}

@Composable
private fun VocalSegment(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    compact: Boolean,
    onClick: () -> Unit,
) {
    val palette = beyGramPalette()
    Row(
        Modifier
            .heightIn(min = if (compact) 28.dp else 32.dp)
            .clip(CircleShape)
            .background(if (selected) palette.accent else androidx.compose.ui.graphics.Color.Transparent)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = if (compact) 10.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            icon,
            null,
            tint = if (selected) palette.onAccent else palette.textSecondary,
            modifier = Modifier.size(if (compact) 13.dp else 15.dp),
        )
        Text(
            label,
            color = if (selected) palette.onAccent else palette.textSecondary,
            fontSize = if (compact) 11.sp else 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}