package com.beykus.beygram.ui.screens.chat

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import android.view.View
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.camera.view.ScreenFlashView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import com.beykus.beygram.ui.components.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Slider
import com.beykus.beygram.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.ui.design.GlassPanel
import com.beykus.beygram.ui.design.GlassBackdrop
import com.beykus.beygram.ui.design.LocalGlassBackdrop
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.recordsGlassBackdrop
import com.beykus.beygram.ui.design.rememberGlassBackdrop
import com.beykus.beygram.ui.design.glassBackdropSource
import com.beykus.beygram.ui.design.styledShape
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.beykus.beygram.R
import com.beykus.beygram.data.media.camera.CameraVideoShutterState
import com.beykus.beygram.data.media.CameraCaptureMode
import com.beykus.beygram.data.media.cameraRecordingProgress
import com.beykus.beygram.data.media.cameraVideoLimitOptions
import com.beykus.beygram.data.media.cameraVideoLimitSeconds
import com.beykus.beygram.security.AppLockManager
import com.beykus.beygram.ui.accessibility.errorAnnouncement
import com.beykus.beygram.ui.motion.MotionToken
import com.beykus.beygram.ui.motion.fadeEnter
import com.beykus.beygram.ui.motion.fadeExit
import com.beykus.beygram.ui.motion.rememberMotionSpec
import kotlin.math.abs
import kotlin.math.exp
import java.io.File

/**
 * Full-screen CameraX capture surface. It only produces a cache file; importing, editing and
 * compression happen in [AttachmentState] so the camera can close immediately after a take.
 */
@Composable
internal fun CameraCaptureScreen(
    onClose: () -> Unit,
    onPhoto: (File) -> Unit,
    onVideo: (File, Boolean) -> Unit,
    cameraPermissionRecovery: CameraPermissionRecovery?,
    onCameraPermissionRecovery: (CameraPermissionRecovery?) -> Unit,
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val design = LocalDesignSystem.current
    val cameraBackdrop = if (design.recordsGlassBackdrop) rememberGlassBackdrop() else null
    val inheritedBackdrop = LocalGlassBackdrop.current
    var error by remember { mutableStateOf<String?>(null) }
    var settingsExpanded by remember { mutableStateOf(false) }
    var bottomChromeTopPx by remember { mutableStateOf<Float?>(null) }
    var cameraGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var audioGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    var audioPermissionSettingsRequired by rememberSaveable { mutableStateOf(false) }
    var audioPermissionPending by remember { mutableStateOf(false) }
    val activity = remember(context) { context.findActivity() }
    val cameraPreviewDescription = stringResource(R.string.camera_preview_description)
    val currentPhoto by rememberUpdatedState(onPhoto)
    val currentVideo by rememberUpdatedState(onVideo)
    val controller = remember(context, lifecycleOwner, hostView) {
        CameraCaptureController(
            context = context,
            lifecycleOwner = lifecycleOwner,
            hostView = hostView,
            scope = scope,
            onPhoto = { currentPhoto(it) },
            onVideo = { file, hasAudio -> currentVideo(file, hasAudio) },
            onError = { error = it }
        )
    }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        AppLockManager.get(context).clearExpectedExternalActivity()
        cameraGranted = granted
        val needsSettings = cameraPermissionNeedsSettings(
            granted = granted,
            showRationale = activity != null && ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)
        )
        onCameraPermissionRecovery(CameraPermissionRecovery.NeedsSettings.takeIf { needsSettings })
        error = if (granted) null else context.getString(R.string.camera_permission_denied)
    }
    val audioPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        AppLockManager.get(context).clearExpectedExternalActivity()
        audioPermissionPending = false
        audioGranted = granted
        audioPermissionSettingsRequired = cameraPermissionNeedsSettings(
            granted = granted,
            showRationale = activity != null && ActivityCompat.shouldShowRequestPermissionRationale(
                activity, Manifest.permission.RECORD_AUDIO
            ),
        )
    }
    fun requestCameraPermission() {
        if (cameraPermissionRecovery != null) return
        onCameraPermissionRecovery(CameraPermissionRecovery.WaitingForResult)
        AppLockManager.get(context).expectExternalActivity()
        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }
    LaunchedEffect(Unit) {
        if (!cameraGranted) requestCameraPermission()
    }
    // Returning from the system permission dialog or app settings is the only reliable signal that
    // access was granted or revoked while this screen stayed composed.
    LifecycleResumeEffect(controller) {
        val wasGranted = cameraGranted
        val cameraNowGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        cameraGranted = cameraNowGranted
        audioGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (audioGranted) audioPermissionSettingsRequired = false
        if (cameraNowGranted && !wasGranted) error = null
        onPauseOrDispose { }
    }
    LaunchedEffect(cameraGranted, controller) {
        if (cameraGranted) {
            if (cameraPermissionRecovery != null) onCameraPermissionRecovery(null)
            controller.start()
        }
    }
    LaunchedEffect(controller, controller.mode, controller.videoLimitSeconds, audioGranted) {
        controller.refreshVideoBudget(audioGranted)
    }
    LaunchedEffect(controller.recording, controller.startingRecording) {
        if (controller.recording || controller.startingRecording) settingsExpanded = false
    }
    DisposableEffect(controller) {
        onDispose { controller.dispose() }
    }
    val flashWindow = remember(context) {
        generateSequence(context) { current ->
            (current as? ContextWrapper)?.baseContext?.takeIf { it !== current }
        }.filterIsInstance<Activity>().firstOrNull()?.window
    }
    val screenFlash = if (cameraGranted && controller.frontCamera &&
        controller.mode == CameraCaptureMode.Photo && flashWindow != null) {
        remember(context, flashWindow) {
            ScreenFlashView(context).apply {
                setScreenFlashWindow(flashWindow)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
        }
    } else null
    DisposableEffect(controller, screenFlash) {
        controller.useFlashOverlay(screenFlash?.screenFlash)
        onDispose {
            controller.useFlashOverlay(null)
            screenFlash?.setScreenFlashWindow(null)
        }
    }
    BackHandler {
        if (settingsExpanded) {
            settingsExpanded = false
        } else {
            controller.close()
            onClose()
        }
    }

    CompositionLocalProvider(LocalGlassBackdrop provides (cameraBackdrop ?: inheritedBackdrop)) {
      Box(Modifier.fillMaxSize().background(Color.Black).overlayPointerBarrier()) {
        if (cameraGranted) {
            val focusCenter = stringResource(R.string.camera_focus_center)
            val zoomIn = stringResource(R.string.camera_zoom_in)
            val zoomOut = stringResource(R.string.camera_zoom_out)
            CameraPreviewLayers(
                backdrop = cameraBackdrop,
                modifier = Modifier.fillMaxSize().pointerInput(controller) {
                    detectTransformGestures { _, _, zoom, _ -> controller.zoomBy(zoom) }
                }.cameraFocusTap(controller, controller::focusAt).semantics {
                    contentDescription = cameraPreviewDescription
                    customActions = listOf(
                        CustomAccessibilityAction(focusCenter) {
                            val view = controller.previewView
                            controller.focusAt(androidx.compose.ui.geometry.Offset(view.width / 2f, view.height / 2f))
                            true
                        },
                        CustomAccessibilityAction(zoomIn) { controller.zoomBy(1.5f); true },
                        CustomAccessibilityAction(zoomOut) { controller.zoomBy(1f / 1.5f); true }
                    )
                },
                cameraFrame = {
                    val preview = controller.previewView
                    key(preview) {
                        AndroidView(factory = { preview }, modifier = Modifier.fillMaxSize())
                    }
                }
            ) {
                if (screenFlash != null) {
                    AndroidView(factory = { screenFlash }, modifier = Modifier.fillMaxSize())
                }
                CameraPreviewCurtain(
                    ready = controller.ready,
                    failed = controller.previewFailed,
                    onRetry = {
                        error = null
                        controller.retryPreview()
                    }
                )

                controller.focusIndicator?.let { indicator ->
                    CameraFocusControls(
                        indicator,
                        cameraExposureForUi(
                            controller.exposure,
                            settingsExpanded,
                            controller.recording || controller.startingRecording
                        ),
                        controller::adjustExposure,
                        bottomChromeTopPx
                    )
                }
            }
            fun canNavigateForAudio() = controller.mode == CameraCaptureMode.Video && !audioGranted &&
                !audioPermissionPending && !controller.recording && !controller.startingRecording &&
                controller.videoShutterState != CameraVideoShutterState.Finalizing
            CameraChrome(
                controller = controller,
                settingsExpanded = settingsExpanded,
                onBottomControlsTopChanged = { bottomChromeTopPx = it },
                onSettingsExpandedChange = { settingsExpanded = it },
                audioGranted = audioGranted,
                audioPermissionSettingsRequired = audioPermissionSettingsRequired,
                audioPermissionPending = audioPermissionPending,
                error = error,
                onDismissError = { error = null },
                onRequestAudio = {
                    if (canNavigateForAudio()) {
                        audioPermissionPending = true
                        AppLockManager.get(context).expectExternalActivity()
                        audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                onOpenAudioSettings = { if (canNavigateForAudio()) context.openAppSettings() },
                onClose = { controller.close(); onClose() }
            )
            if (controller.countdown > 0) CountdownOverlay(controller)
        } else {
            CameraPermissionPanel(
                error = error,
                settingsRequired = cameraPermissionRecovery == CameraPermissionRecovery.NeedsSettings,
                onRequest = ::requestCameraPermission,
                onOpenSettings = { context.openAppSettings() },
                onClose = onClose
            )
        }
      }
    }
}

@Composable
internal fun CameraPreviewCurtain(ready: Boolean, failed: Boolean, onRetry: () -> Unit) {
    val motion = rememberMotionSpec(MotionToken.PickerSwitch)
    val curtainTarget = if (ready) 0f else 1f
    val alpha = if (motion.isInstant) null else animateFloatAsState(
        targetValue = curtainTarget,
        animationSpec = motion.animationSpec(),
        label = "Camera preview curtain"
    )
    Box(
        Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = alpha?.value ?: curtainTarget) },
        contentAlignment = Alignment.Center
    ) {
        when {
            failed -> Button(onClick = onRetry) {
                Text(stringResource(R.string.camera_preview_retry))
            }
            !ready -> Text(
                stringResource(R.string.camera_preview_preparing),
                modifier = Modifier.padding(horizontal = 24.dp)
                    .background(Color.Black.copy(alpha = 0.84f), styledShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                color = Color.White,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
private fun CameraChrome(
    controller: CameraCaptureController,
    settingsExpanded: Boolean,
    onBottomControlsTopChanged: (Float) -> Unit,
    onSettingsExpandedChange: (Boolean) -> Unit,
    audioGranted: Boolean,
    audioPermissionSettingsRequired: Boolean,
    audioPermissionPending: Boolean,
    error: String?,
    onDismissError: () -> Unit,
    onRequestAudio: () -> Unit,
    onOpenAudioSettings: () -> Unit,
    onClose: () -> Unit
) {
    val recording = controller.recording || controller.startingRecording
    val settingsMotion = rememberMotionSpec(MotionToken.PickerSwitch)
    val videoReveal = rememberCameraModeReveal(controller.mode)
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            CameraIconControl(Icons.Rounded.Close, stringResource(R.string.camera_close_description), onClose)
            Spacer(Modifier.weight(1f))
            if (controller.mode == CameraCaptureMode.Video && controller.flashAvailable) {
                CameraIconControl(
                    if (controller.flashEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                    stringResource(if (controller.flashEnabled) R.string.camera_torch_off else R.string.camera_torch_on),
                    controller::toggleFlash
                )
            }
        }
        Spacer(Modifier.weight(1f))
        CameraChromeBottomLayout(
            modifier = Modifier.padding(horizontal = 16.dp),
            onContentTopChanged = onBottomControlsTopChanged,
            panel = if (!recording) {
                {
                    AnimatedVisibility(
                        visible = settingsExpanded,
                        enter = settingsMotion.fadeEnter(),
                        exit = settingsMotion.fadeExit()
                    ) {
                        Column {
                            CameraQuickSettingsPanel(
                                mode = controller.mode,
                                photoModes = controller.photoModes,
                                photoMode = controller.photoMode,
                                timerSeconds = controller.timerSeconds,
                                photoFlashModes = controller.photoFlashModes,
                                photoFlash = controller.photoFlash,
                                compactVideo = controller.compactVideo,
                                boundVideoProfile = controller.boundVideoProfile,
                                videoLimitSeconds = controller.videoLimitSeconds,
                                estimatedVideoSeconds = controller.videoBudget?.estimatedSeconds,
                                onSelectPhotoMode = controller::selectPhotoMode,
                                onNextTimer = controller::nextTimer,
                                onCyclePhotoFlash = controller::cyclePhotoFlash,
                                onSelectCompactVideo = controller::selectCompactVideo,
                                onSetVideoLimit = controller::setVideoLimit,
                                manualVideoProfile = controller.manualVideoProfile,
                                manualVideoProfiles = controller.manualVideoProfiles,
                                onSelectManualVideoProfile = controller::selectManualVideoProfile,
                                videoProfilesEnabled = controller.videoProfileSelectionEnabled,
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
            } else null
        ) {
            CameraCaptureDock(
                settings = {
                    if (!recording) {
                        CameraSettingsToggle(settingsExpanded) { onSettingsExpandedChange(!settingsExpanded) }
                    }
                },
                shutter = { CameraShutter(controller, videoReveal) },
                switchCamera = {
                    if (controller.canSwitchCamera) {
                        CameraSwitchControl(
                            enabled = controller.cameraSwitchEnabled,
                            recording = controller.cameraSwitchBlockedByRecording,
                            front = controller.frontCamera,
                            onSwitch = controller::switchCamera
                        )
                    }
                }
            ) {
                error?.let { message ->
                    Row(
                        Modifier.fillMaxWidth().background(Color(0xCC8A1F1F), RoundedCornerShape(12.dp)).padding(start = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(message, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f).errorAnnouncement())
                        CameraIconControl(Icons.Rounded.Close, stringResource(R.string.common_close), onDismissError)
                    }
                }
                CameraAudioPermissionNotice(
                    mode = controller.mode,
                    granted = audioGranted,
                    settingsRequired = audioPermissionSettingsRequired,
                    pending = audioPermissionPending,
                    takeActive = recording || controller.videoShutterState == CameraVideoShutterState.Finalizing,
                    onRequest = onRequestAudio,
                    onOpenSettings = onOpenAudioSettings,
                )
                if (recording) {
                    val elapsed = (controller.elapsedMs / 1000L).toInt()
                    Text(
                        stringResource(R.string.camera_recording_time, duration(elapsed), duration(controller.videoLimitSeconds)),
                        color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.errorAnnouncement()
                    )
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { cameraRecordingProgress(controller.videoLimitSeconds, controller.elapsedMs) },
                        modifier = Modifier.width(220.dp).height(4.dp),
                        color = Color(0xFFFF5A5F),
                        trackColor = Color.White.copy(alpha = 0.25f)
                    )
                    if (controller.cameraSwitchBlockedByRecording && controller.videoShutterState != CameraVideoShutterState.Finalizing) {
                        Spacer(Modifier.height(8.dp))
                        CameraSwitchRecordingHint(recording = controller.recording)
                    }
                    Spacer(Modifier.height(10.dp))
                }
                if (controller.mode == CameraCaptureMode.Photo && controller.photoBusy) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                        TextButton(onClick = controller::cancelPhoto) { Text(stringResource(R.string.camera_photo_cancel), color = Color.White) }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                if (!recording) {
                    CameraModeSwitch(controller.mode, controller::selectMode, videoReveal)
                    if (!settingsExpanded) CameraCaptureSummary(controller)
                    Spacer(Modifier.height(6.dp))
                } else {
                    Text(
                        stringResource(
                            if (controller.videoShutterState == CameraVideoShutterState.Finalizing) R.string.camera_record_finalizing
                            else R.string.camera_recording_description
                        ),
                        color = Color.White.copy(alpha = 0.9f), fontSize = 12.sp
                    )
                    Spacer(Modifier.height(8.dp))
                }
                val zoomMotion = rememberMotionSpec(MotionToken.MicroFeedback)
                CameraZoomControls(
                    ratios = if (controller.ready) controller.zoomShortcuts else emptyList(),
                    current = controller.zoomRatio,
                    range = controller.zoomRange,
                    onSetZoom = controller::setZoom,
                    onZoomBy = controller::zoomBy,
                    onSelect = { ratio -> controller.animateZoomTo(ratio, zoomMotion.animationSpec()) },
                )
                Spacer(Modifier.height(6.dp))
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/**
 * Primary controls are stable at the bottom of the viewfinder. Equal side slots center the
 * shutter even if settings are hidden during recording or there is no second camera.
 */
@Composable
internal fun CameraCaptureDock(
    settings: @Composable () -> Unit,
    shutter: @Composable () -> Unit,
    switchCamera: @Composable () -> Unit,
    controlsAbove: @Composable ColumnScope.() -> Unit
) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.weight(1f, fill = false).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = controlsAbove
        )
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.weight(1f).height(48.dp), contentAlignment = Alignment.Center) { settings() }
            shutter()
            Box(Modifier.weight(1f).height(48.dp), contentAlignment = Alignment.Center) { switchCamera() }
        }
    }
}

@Composable
internal fun CameraSettingsToggle(expanded: Boolean, onToggle: () -> Unit) {
    CameraIconControl(
        if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.Tune,
        stringResource(if (expanded) R.string.camera_settings_close else R.string.camera_settings_open),
        onToggle
    )
}

/**
 * Keeps the shutter and mode actions anchored to the bottom while the expandable panel takes only
 * the remaining height. On short or large-font viewports the panel scrolls instead of pushing the
 * shutter past the safe area.
 */
@Composable
internal fun CameraChromeBottomLayout(
    modifier: Modifier = Modifier,
    onContentTopChanged: (Float) -> Unit = {},
    panel: (@Composable () -> Unit)?,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.Bottom,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (panel != null) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.BottomCenter) { panel() }
        }
        Column(
            Modifier.fillMaxWidth()
                .onGloballyPositioned { onContentTopChanged(it.positionInRoot().y) },
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content
        )
    }
}

@Composable
internal fun CameraSwitchControl(
    enabled: Boolean,
    recording: Boolean,
    front: Boolean,
    onSwitch: () -> Unit
) {
    val description = stringResource(
        if (recording) R.string.camera_switch_stop_recording else R.string.camera_switch_description
    )
    val activeCamera = stringResource(
        if (front) R.string.camera_switch_state_front else R.string.camera_switch_state_back
    )
    CameraIconControl(
        Icons.Rounded.Cameraswitch,
        description,
        onSwitch,
        enabled = enabled,
        state = activeCamera
    )
}

@Composable
internal fun CameraSwitchRecordingHint(recording: Boolean) {
    if (recording) {
        Text(
            stringResource(R.string.camera_switch_stop_recording),
            color = Color.White.copy(alpha = 0.82f),
            fontSize = 12.sp,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
internal fun CameraQuickSettingsPanel(
    mode: CameraCaptureMode,
    photoModes: List<CameraPhotoMode>,
    photoMode: CameraPhotoMode,
    timerSeconds: Int,
    photoFlashModes: List<CameraPhotoFlash>,
    photoFlash: CameraPhotoFlash,
    compactVideo: Boolean,
    boundVideoProfile: CameraCaptureController.VideoProfile?,
    videoLimitSeconds: Int,
    estimatedVideoSeconds: Int?,
    onSelectPhotoMode: (CameraPhotoMode) -> Unit,
    onNextTimer: () -> Unit,
    onCyclePhotoFlash: () -> Unit,
    onSelectCompactVideo: (Boolean) -> Unit,
    onSetVideoLimit: (Int) -> Unit,
    manualVideoProfile: CameraCaptureController.VideoProfile? = null,
    manualVideoProfiles: List<CameraCaptureController.VideoProfile> = emptyList(),
    onSelectManualVideoProfile: (CameraCaptureController.VideoProfile) -> Unit = {},
    videoProfilesEnabled: Boolean = true,
) {
    val design = LocalDesignSystem.current
    val surface = MaterialTheme.colorScheme.surface
    val shape = styledShape(24.dp)
    val panelModifier = Modifier.fillMaxWidth()
    val panelContent: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {
        Column(
            Modifier.heightIn(max = 224.dp).verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(stringResource(R.string.camera_settings_title), color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleSmall)
            if (mode == CameraCaptureMode.Photo) {
                if (photoModes.isNotEmpty()) CameraPhotoModeChips(photoModes, photoMode, onSelectPhotoMode)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CameraPill(
                        icon = { tint -> Icon(Icons.Rounded.Timer, null, tint = tint, modifier = Modifier.size(20.dp)) },
                        text = when (timerSeconds) {
                            0 -> stringResource(R.string.camera_timer_off)
                            3 -> stringResource(R.string.camera_timer_three)
                            else -> stringResource(R.string.camera_timer_ten)
                        },
                        description = stringResource(
                            R.string.camera_timer_description,
                            if (timerSeconds == 0) stringResource(R.string.camera_timer_off_value)
                            else stringResource(R.string.camera_timer_seconds_value, timerSeconds)
                        ),
                        onClick = onNextTimer
                    )
                    if (photoFlashModes.size > 1) CameraPhotoFlashChip(photoFlash, onCyclePhotoFlash)
                }
            } else {
                CameraVideoProfileChips(
                    compact = compactVideo,
                    boundProfile = boundVideoProfile,
                    onSelectCompact = onSelectCompactVideo,
                    manualProfile = manualVideoProfile,
                    availableProfiles = manualVideoProfiles,
                    onSelectProfile = onSelectManualVideoProfile,
                    enabled = videoProfilesEnabled,
                )
                CameraDurationChips(videoLimitSeconds, onSetVideoLimit)
                CameraVideoStorageEstimate(estimatedVideoSeconds, videoLimitSeconds)
            }
            Text(stringResource(R.string.camera_limit_summary), color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
    }
    if (design.style == DesignStyle.LiquidGlass) {
        GlassPanel(
            design = design,
            tint = surface,
            rim = MaterialTheme.colorScheme.outline,
            backdropBase = Color.Black,
            shape = shape,
            modifier = panelModifier,
            content = panelContent
        )
    } else {
        Box(
            panelModifier.clip(shape).background(surface.copy(alpha = 0.96f))
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), shape),
            content = panelContent
        )
    }
}

@Composable
private fun CameraCaptureSummary(controller: CameraCaptureController) {
    val labels = if (controller.mode == CameraCaptureMode.Photo) {
        buildList {
            add(stringResource(controller.photoMode.label))
            if (controller.timerSeconds > 0) add(stringResource(R.string.camera_timer_seconds_value, controller.timerSeconds))
            if (controller.photoFlash != CameraPhotoFlash.Off) add(stringResource(controller.photoFlash.label))
        }
    } else {
        buildList {
            val actual = controller.boundVideoProfile
            val manualLabel = actual?.resolutionLabel?.takeIf { controller.manualVideoProfile == actual }
            add(
                manualLabel ?: if (controller.compactVideo && actual == CameraCaptureController.VideoProfile.Compact) {
                    stringResource(R.string.camera_video_compact)
                } else {
                    cameraVideoProfileLabel(controller.compactVideo, actual)
                },
            )
            add(cameraDurationLabel(controller.videoLimitSeconds))
        }
    }
    Text(
        labels.joinToString(" · "),
        color = Color.White, fontSize = 12.sp, textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = 4.dp).background(Color.Black.copy(alpha = 0.5f), styledShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

@Composable
private fun cameraVideoProfileLabel(compact: Boolean, boundProfile: CameraCaptureController.VideoProfile?): String =
    stringResource(when (boundProfile) {
        CameraCaptureController.VideoProfile.FullHd -> R.string.camera_video_auto_fhd
        CameraCaptureController.VideoProfile.Hd -> R.string.camera_video_auto_hd
        CameraCaptureController.VideoProfile.Compact -> if (compact) R.string.camera_video_auto else R.string.camera_video_auto_compact
        CameraCaptureController.VideoProfile.Uhd, CameraCaptureController.VideoProfile.Sd, null -> R.string.camera_video_auto
    })

@Composable
private fun cameraDurationLabel(seconds: Int): String = when (seconds) {
    15 -> stringResource(R.string.camera_duration_seconds, 15)
    60 -> stringResource(R.string.camera_duration_minutes, 1)
    600 -> stringResource(R.string.camera_duration_minutes, 10)
    else -> stringResource(R.string.camera_duration_minutes, 60)
}

@Composable
private fun CameraIconControl(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    state: String? = null
) {
    val shape = styledShape(24.dp)
    Box(
        Modifier.size(48.dp).clip(shape)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = description
                if (state != null) stateDescription = state
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.45f))
    }
}

@Composable
internal fun CameraVideoStorageEstimate(estimatedSeconds: Int?, requestedSeconds: Int) {
    if (estimatedSeconds == null || estimatedSeconds >= requestedSeconds) return
    Text(
        stringResource(R.string.camera_video_storage_estimate, duration(estimatedSeconds)),
        color = cameraVideoStorageEstimateForeground(MaterialTheme.colorScheme),
        fontSize = 12.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = 4.dp)
    )
}

internal fun cameraVideoStorageEstimateForeground(colorScheme: ColorScheme): Color = colorScheme.onSurface

@Composable
internal fun CameraPermissionPanel(
    error: String?,
    settingsRequired: Boolean,
    onRequest: () -> Unit,
    onOpenSettings: () -> Unit,
    onClose: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(stringResource(R.string.camera_permission_title), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(if (settingsRequired) R.string.camera_permission_settings_hint else R.string.camera_permission_message),
            color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp, textAlign = TextAlign.Center
        )
        error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = Color(0xFFFFB4B4), fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.errorAnnouncement())
        }
        Spacer(Modifier.height(20.dp))
        if (settingsRequired) {
            Button(onClick = onOpenSettings, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) { Text(stringResource(R.string.camera_permission_settings_action)) }
        } else {
            Button(onClick = onRequest, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) { Text(stringResource(R.string.camera_permission_action)) }
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onClose, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) { Text(stringResource(R.string.common_close), color = Color.White) }
    }
}

@Composable
private fun CountdownOverlay(controller: CameraCaptureController) {
    CameraCountdownOverlay(controller.countdown, onCancel = controller::shutter)
}

/** The whole overlay cancels the timer; TalkBack hears the live count and the action. */
@Composable
internal fun CameraCountdownOverlay(countdown: Int, onCancel: () -> Unit) {
    val description = stringResource(R.string.camera_timer_countdown_description, countdown)
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))
            .clickable(role = Role.Button, onClick = onCancel)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                liveRegion = LiveRegionMode.Polite
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.clearAndSetSemantics { },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(countdown.toString(), color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.camera_timer_cancel), color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp)
        }
    }
}

@Composable
internal fun CameraVideoProfileChips(
    compact: Boolean,
    boundProfile: CameraCaptureController.VideoProfile?,
    onSelectCompact: (Boolean) -> Unit,
    manualProfile: CameraCaptureController.VideoProfile? = null,
    availableProfiles: List<CameraCaptureController.VideoProfile> = emptyList(),
    onSelectProfile: (CameraCaptureController.VideoProfile) -> Unit = {},
    enabled: Boolean = true,
) {
    val autoLabel = cameraVideoProfileLabel(compact, boundProfile.takeIf { manualProfile == null })
    val compactLabel = stringResource(R.string.camera_video_compact)
    FlowRow(
        Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CameraValueChip(autoLabel, !compact && manualProfile == null, autoLabel, enabled = enabled) {
            onSelectCompact(false)
        }
        CameraValueChip(compactLabel, compact, compactLabel, enabled = enabled) { onSelectCompact(true) }
        availableProfiles.forEach { profile ->
            profile.resolutionLabel?.let { label ->
                CameraValueChip(label, manualProfile == profile && boundProfile == profile, label, enabled = enabled) {
                    onSelectProfile(profile)
                }
            }
        }
    }
}

/**
 * One scale relative to the default camera. Neither the quick stops nor the readout
 * imply that a particular physical lens is active.
 */
@Composable
internal fun CameraZoomControls(
    ratios: List<Float>,
    current: Float,
    range: ClosedFloatingPointRange<Float>?,
    onSetZoom: (Float) -> Unit,
    onZoomBy: (Float) -> Unit,
    onSelect: (Float) -> Unit,
) {
    val adjustableRange = range?.takeIf {
        it.start.isFinite() && it.endInclusive.isFinite() && it.start > 0f && it.endInclusive > it.start
    }
    val observed = current.takeIf { it.isFinite() && it > 0f } ?: 1f
    val currentScale = adjustableRange?.let { observed.coerceIn(it.start, it.endInclusive) } ?: observed
    val currentLabel = stringResource(R.string.recorder_zoom_value, currentScale)
    val hasOptions = adjustableRange != null
    val description = stringResource(R.string.camera_zoom_menu)
    val zoomIn = stringResource(R.string.camera_zoom_in)
    val zoomOut = stringResource(R.string.camera_zoom_out)
    val zoomBy by rememberUpdatedState(onZoomBy)
    var expanded by remember(hasOptions) { mutableStateOf(false) }
    val shape = styledShape(24.dp)
    val colors = MaterialTheme.colorScheme
    val foreground = if (expanded) colors.onPrimary else colors.onSurface
    val background = if (expanded) colors.primary else colors.surface.copy(alpha = 0.94f)

    Box {
        Row(
            Modifier.widthIn(min = 88.dp, max = 132.dp).defaultMinSize(minHeight = 48.dp)
                .clip(shape).background(background)
                .then(if (hasOptions) Modifier.clickable(role = Role.Button) { expanded = !expanded } else Modifier)
                .pointerInput(Unit) {
                    val dragDistance = 180.dp.toPx()
                    detectVerticalDragGestures { change, amount ->
                        change.consume()
                        zoomBy(exp(-amount / dragDistance))
                    }
                }
                .semantics(mergeDescendants = true) {
                    contentDescription = description
                    stateDescription = currentLabel
                    if (hasOptions) {
                        customActions = listOf(
                            CustomAccessibilityAction(zoomIn) { zoomBy(1.5f); true },
                            CustomAccessibilityAction(zoomOut) { zoomBy(1f / 1.5f); true }
                        )
                    }
                }
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                currentLabel, color = foreground, fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clearAndSetSemantics { },
            )
            if (hasOptions) {
                Icon(
                    if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null, modifier = Modifier.size(18.dp), tint = foreground,
                )
            }
        }
        DropdownMenu(
            expanded = expanded && hasOptions,
            onDismissRequest = { expanded = false },
            modifier = Modifier.widthIn(min = 176.dp, max = 248.dp),
        ) {
            if (adjustableRange != null) {
                CameraZoomMenuHeader(description)
                // Convert to the active camera only in the controller, not in the viewfinder.
                Slider(
                    value = currentScale,
                    onValueChange = onSetZoom,
                    valueRange = adjustableRange,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                        .semantics { stateDescription = currentLabel },
                )
            }
            if (ratios.isNotEmpty()) {
                CameraZoomMenuHeader(stringResource(R.string.camera_zoom_presets))
                Column(Modifier.selectableGroup()) {
                    ratios.forEach { ratio ->
                        val label = stringResource(R.string.recorder_zoom_value, ratio)
                        // The formatted label is rounded; it must not select a different continuous zoom value.
                        CameraZoomMenuOption(label, selected = abs(currentScale - ratio) <= 0.0001f) {
                            expanded = false
                            onSelect(ratio)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraZoomMenuHeader(label: String) {
    Text(
        label, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium,
    )
}

@Composable
private fun CameraZoomMenuOption(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = styledShape(16.dp)
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp)
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape).background(if (selected) colors.primaryContainer else Color.Transparent)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            label, color = if (selected) colors.onPrimaryContainer else colors.onSurface,
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.clearAndSetSemantics { },
        )
    }
}

@Composable
internal fun CameraPhotoModeChips(
    available: List<CameraPhotoMode>,
    selected: CameraPhotoMode,
    onSelect: (CameraPhotoMode) -> Unit
) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        available.forEach { option ->
            val label = stringResource(option.label)
            CameraValueChip(label, option == selected, label) { onSelect(option) }
        }
    }
}

@Composable
internal fun CameraPhotoFlashChip(mode: CameraPhotoFlash, onCycle: () -> Unit) {
    val label = stringResource(mode.label)
    val symbol = when (mode) {
        CameraPhotoFlash.Off -> Icons.Rounded.FlashOff
        CameraPhotoFlash.Auto -> Icons.Rounded.FlashAuto
        CameraPhotoFlash.On, CameraPhotoFlash.Screen -> Icons.Rounded.FlashOn
    }
    CameraPill(
        icon = { tint -> Icon(symbol, null, modifier = Modifier.size(20.dp), tint = tint) },
        text = label,
        description = label,
        onClick = onCycle
    )
}

@Composable
private fun CameraDurationChips(videoLimitSeconds: Int, onSetVideoLimit: (Int) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        cameraVideoLimitOptions.forEach { seconds ->
            val selected = videoLimitSeconds == cameraVideoLimitSeconds(seconds)
            CameraValueChip(
                text = when (seconds) {
                    15 -> stringResource(R.string.camera_duration_seconds, 15)
                    60 -> stringResource(R.string.camera_duration_minutes, 1)
                    600 -> stringResource(R.string.camera_duration_minutes, 10)
                    else -> stringResource(R.string.camera_duration_minutes, 60)
                },
                selected = selected,
                description = stringResource(R.string.camera_video_limit_description, duration(seconds)),
                onClick = { onSetVideoLimit(seconds) }
            )
        }
    }
}

/** One draw-only animation drives the selector and shutter; selection/readiness are never delayed. */
@Composable
internal fun rememberCameraModeReveal(mode: CameraCaptureMode): State<Float> {
    val target = if (mode == CameraCaptureMode.Video) 1f else 0f
    val motion = rememberMotionSpec(MotionToken.MicroFeedback)
    return if (motion.isInstant) rememberUpdatedState(target) else animateFloatAsState(
        targetValue = target,
        animationSpec = motion.animationSpec(),
        label = "Camera mode reveal",
    )
}

/** Selecting an optional recording mode never requests the microphone. */
@Composable
internal fun CameraModeSwitch(
    mode: CameraCaptureMode,
    onSelectMode: (CameraCaptureMode) -> Unit,
    videoReveal: State<Float>? = null,
) {
    val reveal = videoReveal ?: rememberCameraModeReveal(mode)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        CameraValueChip(
            text = stringResource(R.string.camera_mode_photo),
            selected = mode == CameraCaptureMode.Photo,
            description = stringResource(R.string.camera_mode_photo_description),
            selectedReveal = { 1f - reveal.value },
            onClick = { onSelectMode(CameraCaptureMode.Photo) }
        )
        CameraValueChip(
            text = stringResource(R.string.camera_mode_video),
            selected = mode == CameraCaptureMode.Video,
            description = stringResource(R.string.camera_mode_video_description),
            selectedReveal = { reveal.value },
            onClick = { onSelectMode(CameraCaptureMode.Video) }
        )
    }
}

/** Actionable recovery for optional video audio, without blocking silent recording. */
@Composable
internal fun CameraAudioPermissionNotice(
    mode: CameraCaptureMode,
    granted: Boolean,
    settingsRequired: Boolean,
    pending: Boolean,
    takeActive: Boolean,
    onRequest: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    if (mode != CameraCaptureMode.Video || granted) return
    val explanation = stringResource(R.string.camera_permission_audio_missing)
    FlowRow(
        modifier = Modifier.padding(bottom = 6.dp).clip(styledShape(16.dp))
            .background(Color.Black.copy(alpha = 0.72f)).padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.camera_permission_audio_status),
            color = Color.White, fontSize = 12.sp, textAlign = TextAlign.Center,
            modifier = Modifier.padding(vertical = 8.dp).clearAndSetSemantics { contentDescription = explanation },
        )
        if (!takeActive) {
            TextButton(
                onClick = if (settingsRequired) onOpenSettings else onRequest,
                enabled = !pending,
                modifier = Modifier.heightIn(min = 48.dp).testTag("camera_audio_permission_action"),
            ) {
                Text(
                    text = stringResource(
                        if (settingsRequired) R.string.camera_permission_settings_action else R.string.camera_permission_audio_action,
                    ),
                    color = Color.White.copy(alpha = if (pending) 0.55f else 1f),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun CameraShutter(controller: CameraCaptureController, videoReveal: State<Float>) {
    val video = controller.mode == CameraCaptureMode.Video
    val videoShutter = controller.videoShutterState
    val description = when {
        controller.countdown > 0 -> stringResource(R.string.camera_timer_cancel)
        controller.mode == CameraCaptureMode.Photo -> stringResource(R.string.camera_capture_description)
        videoShutter == CameraVideoShutterState.Finalizing -> stringResource(R.string.camera_record_finalizing)
        videoShutter == CameraVideoShutterState.Stop -> stringResource(R.string.camera_record_stop_description)
        else -> stringResource(R.string.camera_record_start_description)
    }
    val enabled = if (video) videoShutter.enabled else controller.ready && !controller.photoBusy
    CameraShutterFace(video, videoShutter, description, enabled, controller::shutter, videoReveal)
}

@Composable
internal fun CameraShutterFace(
    video: Boolean,
    videoShutter: CameraVideoShutterState,
    description: String,
    enabled: Boolean,
    onShutter: () -> Unit,
    videoReveal: State<Float>? = null,
) {
    val reveal = videoReveal ?: rememberCameraModeReveal(if (video) CameraCaptureMode.Video else CameraCaptureMode.Photo)
    Box(
        Modifier.size(76.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.28f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onShutter)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.size(60.dp).clip(CircleShape).background(Color.White),
            contentAlignment = Alignment.Center
        ) {
            if (video && videoShutter == CameraVideoShutterState.Finalizing) {
                CircularProgressIndicator(modifier = Modifier.size(26.dp), color = Color(0xFFE53935), strokeWidth = 2.dp)
            } else {
                val target = if (videoShutter == CameraVideoShutterState.Stop) 1f else 0f
                val motion = rememberMotionSpec(MotionToken.MicroFeedback)
                val animatedProgress = if (motion.isInstant) null else animateFloatAsState(
                    targetValue = target,
                    animationSpec = motion.animationSpec(),
                    label = "camera shutter morph"
                )
                // Keep the hit target and white ring stationary; only the red face is drawn differently.
                Box(
                    Modifier.size(44.dp).drawBehind {
                        val visible = reveal.value
                        if (visible <= 0f) return@drawBehind
                        val progress = animatedProgress?.value ?: target
                        val scale = 0.88f + 0.12f * visible
                        val side = (44.dp - 18.dp * progress).toPx() * scale
                        val radius = (22.dp - 16.dp * progress).toPx() * scale
                        drawRoundRect(
                            color = Color(0xFFE53935).copy(alpha = visible),
                            topLeft = Offset((size.width - side) / 2f, (size.height - side) / 2f),
                            size = Size(side, side),
                            cornerRadius = CornerRadius(radius)
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun CameraPill(
    icon: @Composable (Color) -> Unit,
    text: String,
    description: String,
    onClick: () -> Unit
) {
    Row(
        Modifier.defaultMinSize(minHeight = 48.dp, minWidth = 48.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.96f), styledShape(24.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        icon(MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(6.dp))
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
    }
}

@Composable
private fun CameraValueChip(
    text: String,
    selected: Boolean,
    description: String,
    enabled: Boolean = true,
    selectedReveal: (() -> Float)? = null,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val background = if (selected) colors.primary else colors.surfaceVariant.copy(alpha = 0.96f)
    val foreground = if (selected) colors.onPrimary else colors.onSurfaceVariant
    val shape = styledShape(24.dp)
    Box(
        Modifier.defaultMinSize(minHeight = 48.dp, minWidth = 48.dp)
            .clip(shape).background(background)
            .then(if (selectedReveal == null) Modifier else Modifier.drawBehind {
                // A draw-only marker avoids moving the touch target or interpolating text contrast.
                val progress = selectedReveal().coerceIn(0f, 1f)
                if (progress <= 0f) return@drawBehind
                val width = 16.dp.toPx() * progress
                val height = 2.dp.toPx()
                drawRoundRect(
                    color = foreground.copy(alpha = 0.78f * progress),
                    topLeft = Offset((size.width - width) / 2f, size.height - 4.dp.toPx()),
                    size = Size(width, height),
                    cornerRadius = CornerRadius(height / 2f),
                )
            })
            .selectable(selected = selected, role = Role.RadioButton, enabled = enabled, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text, color = if (enabled) foreground else foreground.copy(alpha = 0.56f),
            fontSize = 13.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

/**
 * After a permission request, a missing rationale means Android will answer without showing a
 * dialog, so the screen must offer app settings instead of a button that silently does nothing.
 */
internal fun cameraPermissionNeedsSettings(granted: Boolean, showRationale: Boolean): Boolean =
    !granted && !showRationale

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun Context.openAppSettings() {
    AppLockManager.get(this).expectExternalActivity()
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        .setData(Uri.parse("package:$packageName"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { startActivity(intent) }
        .onFailure {
            AppLockManager.get(this).clearExpectedExternalActivity()
            Log.w("BGCamera", "camera_permission_settings_unavailable")
        }
}

internal const val CameraRecordedPreviewTag = "cameraRecordedPreview"

/** A glass overlay samples only the camera frame, never a layer that contains the overlay itself. */
@Composable
internal fun CameraPreviewLayers(
    backdrop: GlassBackdrop?,
    modifier: Modifier = Modifier,
    cameraFrame: @Composable BoxScope.() -> Unit,
    overlays: @Composable BoxScope.() -> Unit
) {
    Box(modifier) {
        Box(
            Modifier.matchParentSize().then(
                if (backdrop != null) {
                    Modifier.glassBackdropSource(backdrop).testTag(CameraRecordedPreviewTag)
                } else Modifier
            ),
            content = cameraFrame
        )
        overlays()
    }
}
