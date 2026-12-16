package com.beykus.beygram

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.screens.chat.CameraCaptureScreen
import com.beykus.beygram.ui.screens.chat.CameraPermissionRecovery
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.DarkTokens
import com.beykus.beygram.ui.theme.LightTokens

/** Runs the real attachment camera with a test device, without starting an account or media import. */
class CameraCapturePreviewHarnessActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val dark = intent.getBooleanExtra("dark", true)
        val design = DesignStyle.entries.firstOrNull { it.name == intent.getStringExtra("style") } ?: DesignStyle.Default
        setContent {
            var recovery by rememberSaveable { mutableStateOf<CameraPermissionRecovery?>(null) }
            BeyGramTheme(darkTheme = dark, tokens = if (dark) DarkTokens else LightTokens,
                design = designFor(design, GlassQuality.Balanced)) {
                CameraCaptureScreen(
                    onClose = ::finish,
                    onPhoto = { file ->
                        Log.i("BGCameraProof", "photo bytes=${file.length()}")
                        file.delete()
                    },
                    onVideo = { file, audio ->
                        Log.i("BGCameraProof", "video bytes=${file.length()} audio=$audio")
                        file.delete()
                    },
                    cameraPermissionRecovery = recovery,
                    onCameraPermissionRecovery = { recovery = it },
                )
            }
        }
    }
}
