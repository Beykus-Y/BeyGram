package com.beykus.beygram.ui.screens.start

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.beykus.beygram.R
import com.beykus.beygram.data.appearance.ChatWallpaper
import com.beykus.beygram.data.appearance.wallpaperPreset
import com.beykus.beygram.data.tdlib.TdLibReadiness
import com.beykus.beygram.domain.model.AuthState
import com.beykus.beygram.ui.components.Button
import com.beykus.beygram.ui.components.TextButton
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.motion.MotionToken
import com.beykus.beygram.ui.motion.rememberMotionSpec
import com.beykus.beygram.ui.screens.chat.ScenicWallpaper
import com.beykus.beygram.ui.screens.theme.wallpaperPresetNameRes
import com.beykus.beygram.ui.text.resolve

/** Restoration is not onboarding. Never delay a returning account behind a tour. */
@Composable
fun StartScreen(
    tdLibReadiness: TdLibReadiness,
    authState: AuthState,
    onProxySettings: () -> Unit,
    onStartClick: () -> Unit
) {
    val palette = beyGramPalette()
    val restoring = tdLibReadiness.canCreateClient &&
        (authState == AuthState.Idle || authState == AuthState.Loading || authState == AuthState.Ready)
    if (restoring) {
        Column(
            Modifier.fillMaxSize().background(palette.screen).windowInsetsPadding(WindowInsets.safeDrawing),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
        ) {
            Image(painterResource(R.drawable.app_logo), stringResource(R.string.app_name), Modifier.size(112.dp))
            Spacer(Modifier.height(24.dp))
            CircularProgressIndicator(Modifier.size(24.dp), color = palette.accent, strokeWidth = 2.dp)
        }
        return
    }

    var scene by rememberSaveable { mutableStateOf("first-light") }
    val motion = rememberMotionSpec(MotionToken.PickerSwitch)
    BoxWithConstraints(Modifier.fillMaxSize().background(palette.screen)) {
        // Leave room for both actions on short displays. Large type can still scroll.
        val heroHeight = minOf(maxHeight * .5f, maxHeight - 360.dp).coerceIn(132.dp, 440.dp)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.fillMaxWidth().height(heroHeight).clip(RoundedCornerShape(bottomStart = 44.dp, bottomEnd = 44.dp))) {
                Crossfade(scene, animationSpec = motion.animationSpec(), label = "Landscape") { id ->
                    ScenicWallpaper(requireNotNull(wallpaperPreset(id)), ChatWallpaper.MAX_PATTERN_INTENSITY, Modifier.fillMaxSize())
                }
                Image(painterResource(R.drawable.app_logo), null,
                    Modifier.align(Alignment.BottomCenter).padding(bottom = heroHeight * .055f).size((heroHeight * .28f).coerceAtMost(104.dp)))
            }
            Column(
                Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .widthIn(max = 440.dp).fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(Modifier.selectableGroup().clip(CircleShape).background(palette.surface2).padding(3.dp)) {
                    listOf("first-light", "silk-tide").forEach { id ->
                        val selected = scene == id
                        Box(
                            Modifier.weight(1f).clip(CircleShape)
                                .background(if (selected) palette.surface else palette.surface2)
                                .testTag("start-$id")
                                .selectable(selected, role = Role.RadioButton, onClick = { scene = id })
                                .heightIn(min = 48.dp).padding(horizontal = 6.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(stringResource(wallpaperPresetNameRes(id)),
                                style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                                color = if (selected) palette.accentInk else palette.textSecondary)
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
                Text(stringResource(R.string.app_name), color = palette.textPrimary,
                    style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.welcome_intro), color = palette.textSecondary,
                    textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(24.dp))
                val failure = (authState as? AuthState.Error)?.text
                if (failure != null) Text(failure.resolve(), color = palette.warningText)
                if (!tdLibReadiness.canCreateClient) Text(tdLibReadiness.issues.map { it.resolve() }.joinToString("\n"), color = palette.warningText)
                if (tdLibReadiness.canCreateClient) {
                    Button(onClick = onStartClick, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp).testTag("start-login")) {
                        Text(stringResource(R.string.auth_sign_in))
                    }
                }
                TextButton(onClick = onProxySettings, modifier = Modifier.heightIn(min = 48.dp).testTag("start-proxy")) {
                    Text(stringResource(R.string.start_proxy_settings))
                }
            }
        }
    }
}
