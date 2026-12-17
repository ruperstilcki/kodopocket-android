package app.kodopocket.ui.scan

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.util.Size
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.TorchState
import androidx.camera.core.ZoomState
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.NoPhotography
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.kodopocket.R
import app.kodopocket.domain.Code
import app.kodopocket.scan.FoundCode
import app.kodopocket.scan.ScanFormats
import app.kodopocket.scan.ScanTracker
import app.kodopocket.scan.newBarcodeScanner
import app.kodopocket.ui.common.KeepScreenOn
import app.kodopocket.ui.common.SystemBarIcons
import app.kodopocket.ui.common.rememberPicturePicker
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.delay

/** Width to height of the aiming frame, as in the design. */
private const val FRAME_ASPECT = 1.28f

/** ML Kit reads small and long codes far better at 720p than at the default 480p. */
private val AnalysisSize = Size(1280, 720)

private val ZoomLevels = listOf(1f, 2f)

private enum class Access { GRANTED, ASK, BLOCKED }

/** The camera sees more than the screen shows; a code whose middle is off the screen does not count. */
private fun FoundCode.isOnScreen(size: IntSize): Boolean {
    val middle = bounds.center
    return middle.x in 0f..size.width.toFloat() && middle.y in 0f..size.height.toFloat()
}

private data class Zoom(val ratio: Float = 1f, val min: Float = 1f, val max: Float = 1f)

/**
 * Scanning with the camera (SPEC §7.1). The permission is asked for here, the first time, with
 * the reason on the screen behind the dialog. A code is taken on its own once it is sure; with
 * several in view the user taps one. Then [onScanned] opens the form with the code filled in.
 * "From gallery" hands a picture to [onPicture] (SPEC §7.2), also when the camera is off.
 */
@Composable
fun ScanScreen(onClose: () -> Unit, onScanned: (Code) -> Unit, onManual: () -> Unit, onPicture: (Uri) -> Unit) {
    val context = LocalContext.current
    val gallery = rememberPicturePicker(onPicture)
    val buttons: @Composable FlowRowScope.() -> Unit = {
        BarButton(Icons.Outlined.Image, stringResource(R.string.from_gallery), onClick = gallery)
        BarButton(Icons.Outlined.Edit, stringResource(R.string.add_manual), onClick = onManual)
    }
    val activity = LocalActivity.current
    var access by remember { mutableStateOf(if (cameraAllowed(context)) Access.GRANTED else Access.ASK) }
    var asked by rememberSaveable { mutableStateOf(false) }
    // The system dialog covers the middle of the screen; the reason moves up above it meanwhile.
    var dialogOpen by remember { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        dialogOpen = false
        access = when {
            allowed -> Access.GRANTED
            activity != null && ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA) ->
                Access.ASK
            // "Don't ask again", or denied twice: only the phone's settings can turn it on now.
            else -> Access.BLOCKED
        }
    }
    LaunchedEffect(Unit) {
        if (access != Access.GRANTED && !asked) {
            asked = true
            dialogOpen = true
            request.launch(Manifest.permission.CAMERA)
        }
    }
    // Back from the phone's settings.
    LifecycleResumeEffect(Unit) {
        if (access != Access.GRANTED && cameraAllowed(context)) access = Access.GRANTED
        onPauseOrDispose { }
    }

    SystemBarIcons(dark = false)
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Night),
        ) {
            if (access == Access.GRANTED) {
                CameraScan(onClose, onScanned, buttons)
            } else {
                ScanLayout(
                    title = stringResource(R.string.scan_title),
                    onClose = onClose,
                    buttons = buttons,
                    middle = {
                        Message(
                            modifier = if (dialogOpen) Modifier.align(Alignment.TopCenter).padding(top = 24.dp) else Modifier,
                            icon = { Icon(Icons.Outlined.PhotoCamera, contentDescription = null, Modifier.size(44.dp)) },
                            title = stringResource(R.string.camera_why_title),
                            text = stringResource(if (access == Access.BLOCKED) R.string.camera_blocked else R.string.camera_why),
                            action = when {
                                dialogOpen -> null
                                access == Access.BLOCKED -> R.string.camera_settings
                                else -> R.string.camera_allow
                            },
                            onAction = {
                                if (access == Access.BLOCKED) {
                                    openAppSettings(context)
                                } else {
                                    dialogOpen = true
                                    request.launch(Manifest.permission.CAMERA)
                                }
                            },
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun CameraScan(onClose: () -> Unit, onScanned: (Code) -> Unit, buttons: @Composable FlowRowScope.() -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val haptics = LocalHapticFeedback.current
    val controller = remember { LifecycleCameraController(context) }
    val preview = remember { arrayOfNulls<PreviewView>(1) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    var seen by remember { mutableStateOf(emptyList<FoundCode>()) }
    var choices by remember { mutableStateOf(emptyList<Code>()) }
    var found by remember { mutableStateOf<Code?>(null) }
    var torchOn by remember { mutableStateOf(false) }
    var hasTorch by remember { mutableStateOf(false) }
    var zoom by remember { mutableStateOf(Zoom()) }
    var failed by remember { mutableStateOf(false) }
    val opened by rememberUpdatedState(onScanned)

    // Frames after this are ignored; clearing the analyzer instead would restart the camera and
    // turn the picture black for a moment.
    val accept: (Code) -> Unit = remember {
        { code ->
            if (found == null) {
                found = code
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            }
        }
    }
    fun setZoom(ratio: Float) {
        val clamped = ratio.coerceIn(zoom.min, zoom.max)
        zoom = zoom.copy(ratio = clamped)
        controller.setZoomRatio(clamped)
    }

    KeepScreenOn()

    DisposableEffect(controller, owner) {
        val main = ContextCompat.getMainExecutor(context)
        val scanner = newBarcodeScanner()
        val tracker = ScanTracker()
        // Taps and pinches go to the codes and the zoom in Compose, not to the preview.
        controller.isPinchToZoomEnabled = false
        controller.isTapToFocusEnabled = false
        controller.imageAnalysisResolutionSelector = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(AnalysisSize, ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER),
            )
            .build()
        controller.setImageAnalysisAnalyzer(
            main,
            MlKitAnalyzer(listOf(scanner), ImageAnalysis.COORDINATE_SYSTEM_VIEW_REFERENCED, main) { result ->
                if (found != null) return@MlKitAnalyzer
                val size = viewSize
                val frame = result.getValue(scanner).orEmpty().mapNotNull { barcode ->
                    val code = ScanFormats.code(barcode.format, barcode.rawValue) ?: return@mapNotNull null
                    val corners = barcode.cornerPoints?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                    FoundCode(code, corners.map { Offset(it.x.toFloat(), it.y.toFloat()) })
                        .takeIf { size == IntSize.Zero || it.isOnScreen(size) }
                }
                seen = frame
                val sure = tracker.offer(frame.map { it.code }, SystemClock.elapsedRealtime())
                choices = tracker.choices
                sure?.let(accept)
            },
        )

        val torchObserver = Observer<Int> { torchOn = it == TorchState.ON }
        val zoomObserver = Observer<ZoomState> { state ->
            zoom = Zoom(state.zoomRatio, state.minZoomRatio, state.maxZoomRatio)
            hasTorch = controller.cameraInfo?.hasFlashUnit() == true
        }
        controller.torchState.observe(owner, torchObserver)
        controller.zoomState.observe(owner, zoomObserver)

        val init = controller.initializationFuture
        init.addListener({
            if (runCatching { init.get() }.isFailure) {
                failed = true
            } else if (!controller.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                // Some tablets have only the front camera.
                if (controller.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                    controller.cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    failed = true
                }
            }
        }, main)
        controller.bindToLifecycle(owner)

        onDispose {
            controller.torchState.removeObserver(torchObserver)
            controller.zoomState.removeObserver(zoomObserver)
            controller.clearImageAnalysisAnalyzer()
            controller.unbind()
            scanner.close()
        }
    }

    LaunchedEffect(found) {
        val code = found ?: return@LaunchedEffect
        delay(FOUND_PAUSE_MILLIS)
        opened(code)
    }

    if (failed) {
        ScanLayout(
            title = stringResource(R.string.scan_title),
            onClose = onClose,
            buttons = buttons,
            middle = {
                Message(
                    icon = { Icon(Icons.Outlined.NoPhotography, contentDescription = null, Modifier.size(44.dp)) },
                    title = stringResource(R.string.camera_missing_title),
                    text = stringResource(R.string.camera_missing),
                )
            },
        )
        return
    }

    AndroidView(
        factory = { ctx ->
            PreviewView(ctx).apply {
                // A TextureView, which moves with the screen transitions like the rest of Compose.
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FILL_CENTER
                this.controller = controller
                preview[0] = this
            }
        },
        onRelease = {
            it.controller = null
            preview[0] = null
        },
        modifier = Modifier.fillMaxSize(),
    )

    Canvas(
        Modifier
            .fillMaxSize()
            .onSizeChanged { viewSize = it }
            .pointerInput(controller) {
                detectTapGestures { tap ->
                    if (found != null) return@detectTapGestures
                    val reach = 24.dp.toPx()
                    val hit = seen.lastOrNull { tap in it.bounds.inflate(reach) }
                    if (hit != null) {
                        accept(hit.code)
                    } else {
                        val point = preview[0]?.meteringPointFactory?.createPoint(tap.x, tap.y) ?: return@detectTapGestures
                        controller.cameraControl?.startFocusAndMetering(
                            FocusMeteringAction.Builder(point).setAutoCancelDuration(3, TimeUnit.SECONDS).build(),
                        )
                    }
                }
            }
            .pointerInput(controller) {
                detectTransformGestures { _, _, change, _ -> if (change != 1f) setZoom(zoom.ratio * change) }
            },
    ) {
        // Shade at the top and bottom, so the text reads over any picture, a white card too.
        drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.6f), 1f to Color.Transparent, endY = 170.dp.toPx()))
        if (isWide(size.width.toDp(), size.height.toDp())) {
            val side = size.width - (SIDE_PANEL + 60.dp).toPx()
            drawRect(
                Brush.horizontalGradient(
                    0f to Color.Transparent,
                    0.2f to Color.Black.copy(alpha = 0.6f),
                    1f to Color.Black.copy(alpha = 0.8f),
                    startX = side,
                    endX = size.width,
                ),
                topLeft = Offset(side, 0f),
            )
        } else {
            val bottom = size.height - 380.dp.toPx()
            drawRect(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.3f to Color.Black.copy(alpha = 0.6f),
                    1f to Color.Black.copy(alpha = 0.8f),
                    startY = bottom,
                    endY = size.height,
                ),
                topLeft = Offset(0f, bottom),
            )
        }
        drawCodes(seen, found, picking = choices.size > 1)
    }

    ScanLayout(
        title = stringResource(R.string.scan_title),
        onClose = onClose,
        buttons = buttons,
        action = {
            if (hasTorch) Torch(on = torchOn, onChange = { controller.enableTorch(it) })
        },
        middle = {
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val pill = 56.dp
                val width = minOf(maxWidth - 70.dp, 340.dp, (maxHeight - pill * 2) * FRAME_ASPECT).coerceAtLeast(120.dp)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.height(pill), contentAlignment = Alignment.Center) {
                        found?.let { FoundPill(it) }
                    }
                    AimFrame(
                        color = if (found != null) Seen else Color.White,
                        modifier = Modifier.size(width, width / FRAME_ASPECT),
                    )
                    Spacer(Modifier.height(pill))
                }
            }
        },
        below = {
            Hint(
                title = stringResource(R.string.scan_hint_title),
                text = stringResource(R.string.scan_hint),
                pick = stringResource(R.string.scan_pick),
                choices = if (found == null) choices else emptyList(),
                onPick = accept,
            )
            if (zoom.max >= ZoomLevels.last()) {
                ZoomChoice(zoom.ratio, onPick = ::setZoom, modifier = Modifier.padding(top = 16.dp))
            }
        },
    )
}

@Composable
private fun Torch(on: Boolean, onChange: (Boolean) -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(if (on) Color.White else Color.White.copy(alpha = 0.14f))
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Rounded.FlashOn,
            contentDescription = stringResource(R.string.torch),
            tint = if (on) Ink else Color.White,
            modifier = Modifier.size(22.dp),
        )
    }
}

/** The four corners the code goes between. */
@Composable
private fun AimFrame(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val line = 4.dp.toPx()
        val arm = 36.dp.toPx()
        val radius = 10.dp.toPx()
        val l = line / 2
        val t = line / 2
        val r = size.width - line / 2
        val b = size.height - line / 2
        val corners = Path().apply {
            moveTo(l, t + arm); lineTo(l, t + radius); quadraticTo(l, t, l + radius, t); lineTo(l + arm, t)
            moveTo(r - arm, t); lineTo(r - radius, t); quadraticTo(r, t, r, t + radius); lineTo(r, t + arm)
            moveTo(r, b - arm); lineTo(r, b - radius); quadraticTo(r, b, r - radius, b); lineTo(r - arm, b)
            moveTo(l + arm, b); lineTo(l + radius, b); quadraticTo(l, b, l, b - radius); lineTo(l, b - arm)
        }
        // A dark edge first, so the corners show over a white card as well.
        val edge = Stroke(line + 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawPath(corners, Color.Black.copy(alpha = 0.35f), style = edge)
        drawPath(corners, color, style = Stroke(line, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun ZoomChoice(ratio: Float, onPick: (Float) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ZoomLevels.forEach { level ->
            val selected = abs(ratio - level) < 0.05f
            val label = if (level % 1f == 0f) level.toInt().toString() else level.toString()
            val description = stringResource(R.string.zoom, label)
            Box(
                Modifier
                    .size(width = 52.dp, height = 44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(if (selected) Color.White else Color.Transparent)
                    .border(1.dp, if (selected) Color.White else Color.White.copy(alpha = 0.5f), RoundedCornerShape(22.dp))
                    .selectable(selected = selected, role = Role.RadioButton, onClick = { onPick(level) })
                    .semantics { contentDescription = description },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "$label×",
                    color = if (selected) Ink else Color.White,
                    fontSize = 15.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                )
            }
        }
    }
}

private fun cameraAllowed(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

private fun openAppSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
    runCatching { context.startActivity(intent) }
}
