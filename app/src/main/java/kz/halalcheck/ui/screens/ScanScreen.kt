package kz.halalcheck.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.util.Size
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import kz.halalcheck.AppViewModel
import kz.halalcheck.R
import kz.halalcheck.ScanMode
import kz.halalcheck.net.BarcodeAnalyzer
import kz.halalcheck.ui.ButtonWidth
import kz.halalcheck.ui.ClockShade
import kz.halalcheck.ui.Icons
import kz.halalcheck.ui.PrimaryButton
import kz.halalcheck.ui.SecondaryButton
import kz.halalcheck.ui.TopBar
import kz.halalcheck.ui.centered
import kz.halalcheck.ui.palette
import kz.halalcheck.ui.safeSides

@Composable
fun ScanScreen(vm: AppViewModel, mode: ScanMode) {
    val context = LocalContext.current
    fun granted() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var allowed by remember { mutableStateOf(granted()) }
    var asked by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(RequestPermission()) { allowed = it; asked = true }
    val gallery = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> if (uri != null) vm.onPhoto(uri) }
    val pick = { gallery.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }

    LaunchedEffect(Unit) { if (!allowed && !asked) permission.launch(Manifest.permission.CAMERA) }
    LifecycleResumeEffect(Unit) {
        allowed = granted() // The user may have come back from the phone's settings.
        onPauseOrDispose { }
    }

    if (allowed) Camera(vm, mode, pick) else PermissionNeeded(vm, mode, asked, { permission.launch(Manifest.permission.CAMERA) }, pick)
}

@Composable
private fun Camera(vm: AppViewModel, mode: ScanMode, onGallery: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val haptics = LocalHapticFeedback.current
    val main = remember { ContextCompat.getMainExecutor(context) }
    val onBarcode by rememberUpdatedState { code: String ->
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        vm.onBarcode(code)
    }
    val controller = remember(mode) { LifecycleCameraController(context) }
    var torch by remember(mode) { mutableStateOf(false) }
    var hasTorch by remember(mode) { mutableStateOf(false) }
    var broken by remember(mode) { mutableStateOf(false) }
    var taking by remember(mode) { mutableStateOf(false) }
    /** The camera takes a moment to start, and refuses to take a photo before that. */
    var live by remember(mode) { mutableStateOf(false) }

    DisposableEffect(controller) {
        val worker = Executors.newSingleThreadExecutor()
        val analyzer = if (mode == ScanMode.BARCODE) BarcodeAnalyzer { onBarcode(it) } else null
        if (analyzer != null) {
            controller.imageAnalysisResolutionSelector = ResolutionSelector.Builder()
                .setResolutionStrategy(ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()
            controller.setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
            controller.setImageAnalysisAnalyzer(worker, analyzer)
        } else {
            // The photo is shrunk before it is sent, so a full-size one would only cost time.
            controller.imageCaptureResolutionSelector = ResolutionSelector.Builder()
                .setResolutionStrategy(ResolutionStrategy(Size(2048, 1536), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()
            controller.setEnabledUseCases(CameraController.IMAGE_CAPTURE)
        }
        controller.initializationFuture.addListener({
            try {
                if (!controller.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) controller.cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA
                controller.bindToLifecycle(owner)
            } catch (_: RuntimeException) { // No usable camera, or another app holds it.
                broken = true
            }
        }, main)
        onDispose {
            controller.unbind()
            worker.shutdown()
            analyzer?.close()
        }
    }

    ClockShade(dark = false, bottom = true)
    val window = LocalWindowInfo.current.containerDpSize
    val sideways = window.width > window.height
    val picture = @Composable { modifier: Modifier ->
        Box(modifier) {
            AndroidView(
                { context ->
                    PreviewView(context).apply {
                        previewStreamState.observe(owner) { state ->
                            live = state == PreviewView.StreamState.STREAMING
                            if (live) hasTorch = controller.cameraInfo?.hasFlashUnit() == true
                        }
                    }
                },
                Modifier.fillMaxSize(),
                update = { view ->
                    // A photo shows its full frame, so what you see is what gets read.
                    view.scaleType = if (mode == ScanMode.PHOTO) PreviewView.ScaleType.FIT_CENTER else PreviewView.ScaleType.FILL_CENTER
                    view.controller = controller
                },
            )
            if (mode == ScanMode.BARCODE && !broken) BarcodeFrame()
            TopBar(stringResource(if (mode == ScanMode.BARCODE) R.string.scan_barcode else R.string.scan_photo), vm::back, Modifier, Color.White, Color.White, Color.Black)
        }
    }
    val controls = @Composable { modifier: Modifier ->
        Column(modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            val hint = when {
                broken -> R.string.camera_error
                mode == ScanMode.BARCODE -> R.string.barcode_hint
                else -> R.string.photo_hint
            }
            Text(stringResource(hint), color = Color.White, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            val buttons = @Composable {
                val toggleTorch = { torch = !torch; controller.enableTorch(torch); Unit }
                if (mode == ScanMode.PHOTO) {
                    CameraButton(Icons.Gallery, stringResource(R.string.gallery), onClick = onGallery)
                    Shutter(enabled = live && !taking, busy = taking) {
                        taking = true
                        val pressed = SystemClock.elapsedRealtime()
                        val out = ByteArrayOutputStream()
                        val saved = object : ImageCapture.OnImageSavedCallback {
                            override fun onImageSaved(results: ImageCapture.OutputFileResults) = vm.onPhoto(out.toByteArray(), SystemClock.elapsedRealtime() - pressed)
                            override fun onError(exception: ImageCaptureException) = vm.onCameraError()
                        }
                        try {
                            controller.takePicture(ImageCapture.OutputFileOptions.Builder(out).build(), main, saved)
                        } catch (_: IllegalStateException) { // The camera went away between frames.
                            vm.onCameraError()
                        }
                    }
                    if (hasTorch) CameraButton(Icons.Torch, stringResource(R.string.torch), torch, toggleTorch) else Spacer(Modifier.size(52.dp))
                } else {
                    if (vm.aiProvider != null) TextButton({ vm.startScan(ScanMode.PHOTO) }) {
                        Icon(Icons.Camera, contentDescription = null, tint = Color.White)
                        Text(stringResource(R.string.scan_photo), Modifier.padding(start = 10.dp), color = Color.White, style = MaterialTheme.typography.labelLarge)
                    }
                    if (hasTorch) CameraButton(Icons.Torch, stringResource(R.string.torch), torch, toggleTorch)
                }
            }
            if (sideways) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) { buttons() }
            else Row(Modifier.centered(ButtonWidth), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) { buttons() }
        }
    }

    // On a wide screen the buttons stand beside the picture. Under it they would cover half of what the camera sees.
    if (sideways) Row(Modifier.fillMaxSize().background(Color.Black).safeSides()) {
        picture(Modifier.weight(1f).fillMaxHeight())
        controls(Modifier.width(200.dp).fillMaxHeight().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()))
    } else Box(Modifier.fillMaxSize().background(Color.Black)) {
        picture(Modifier.fillMaxSize())
        controls(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.45f)).navigationBarsPadding())
    }
}

@Composable
private fun CameraButton(icon: ImageVector, label: String, on: Boolean = false, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(52.dp).clip(CircleShape).background(if (on) palette.onForest else Color.White.copy(alpha = 0.2f))) {
        Icon(icon, label, tint = if (on) Color.Black else Color.White)
    }
}

@Composable
private fun Shutter(enabled: Boolean, busy: Boolean, onClick: () -> Unit) {
    val label = stringResource(R.string.take_photo)
    Box(
        Modifier.size(76.dp).border(4.dp, Color.White, CircleShape).padding(8.dp).clip(CircleShape)
            .background(palette.onForest.copy(alpha = if (enabled) 1f else 0.4f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { if (busy) CircularProgressIndicator(Modifier.size(32.dp), color = Color.White, strokeWidth = 3.dp) }
}

/** Dims everything except a barcode-shaped window. It is only a guide: the whole picture is scanned. */
@Composable
private fun BarcodeFrame() {
    val line = palette.onForest
    Box(
        Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
            val width = minOf(size.width * 0.8f, size.height * 0.8f, 440.dp.toPx())
            val window = androidx.compose.ui.geometry.Size(width, width * 0.6f)
            val at = Offset((size.width - window.width) / 2, size.height * (if (size.width > size.height) 0.5f else 0.42f) - window.height / 2)
            val corner = CornerRadius(24.dp.toPx())
            drawRect(Color.Black.copy(alpha = 0.45f))
            drawRoundRect(Color.Black, at, window, corner, blendMode = BlendMode.Clear)
            drawRoundRect(line, at, window, corner, style = Stroke(3.dp.toPx()))
        },
    )
}

@Composable
private fun PermissionNeeded(vm: AppViewModel, mode: ScanMode, asked: Boolean, onAsk: () -> Unit, onGallery: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    // After a second refusal Android stops showing the dialog, so the phone's settings are the only way.
    val blocked = asked && activity?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == false
    Column(Modifier.safeSides().centered().fillMaxHeight()) {
        TopBar(stringResource(if (mode == ScanMode.BARCODE) R.string.scan_barcode else R.string.scan_photo), vm::back)
        Message(Icons.Camera, stringResource(R.string.camera_permission_title), stringResource(R.string.camera_permission_text)) {
            if (blocked) PrimaryButton(stringResource(R.string.open_settings), {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            }, Modifier.fillMaxWidth())
            else PrimaryButton(stringResource(R.string.camera_allow), onAsk, Modifier.fillMaxWidth())
            if (mode == ScanMode.PHOTO) SecondaryButton(stringResource(R.string.gallery), onGallery, Modifier.fillMaxWidth(), Icons.Gallery)
        }
    }
}
