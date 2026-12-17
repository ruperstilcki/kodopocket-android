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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.NoPhotography
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.geometry.Rect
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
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
import app.kodopocket.scan.ScanFormats
import app.kodopocket.scan.ScanTracker
import app.kodopocket.ui.common.KeepScreenOn
import app.kodopocket.ui.common.SystemBarIcons
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.delay

/** The scanner's night, as in the design; the camera covers it once it starts. */
private val Night = Color(0xFF1B1E23)

/** Outline of a code the camera sees. */
private val Seen = Color(0xFF3DDC97)
private val Teal = Color(0xFF0A6B5C)
private val Ink = Color(0xFF111418)
private val Mist = Color(0xFFC9CDD3)

/** Width to height of the aiming frame, as in the design. */
private const val FRAME_ASPECT = 1.28f

/** How long "EAN-13 · opening the form…" stays before the form opens. */
private const val FOUND_PAUSE_MILLIS = 450L

/** ML Kit reads small and long codes far better at 720p than at the default 480p. */
private val AnalysisSize = Size(1280, 720)

private val ZoomLevels = listOf(1f, 2f)

/** Choices shown at once; more codes than this in view is a page of them, not a card. */
private const val MAX_CHOICES = 4

/** Lower than this, sideways: the hints and buttons go to a column on the right. */
private val WIDE_MAX_HEIGHT = 480.dp
private val SIDE_PANEL = 380.dp

private enum class Access { GRANTED, ASK, BLOCKED }

/** A code in the current frame and its corners, in the preview's pixels. */
private class SeenCode(val code: Code, corners: List<Offset>) {
    val outline: List<Offset> = corners
    val bounds = Rect(corners.minOf { it.x }, corners.minOf { it.y }, corners.maxOf { it.x }, corners.maxOf { it.y })
}

/** The camera sees more than the screen shows; a code whose middle is off the screen does not count. */
private fun SeenCode.isOnScreen(size: IntSize): Boolean {
    val middle = bounds.center
    return middle.x in 0f..size.width.toFloat() && middle.y in 0f..size.height.toFloat()
}

private data class Zoom(val ratio: Float = 1f, val min: Float = 1f, val max: Float = 1f)

/**
 * Scanning with the camera (SPEC §7.1). The permission is asked for here, the first time, with
 * the reason on the screen behind the dialog. A code is taken on its own once it is sure; with
 * several in view the user taps one. Then [onScanned] opens the form with the code filled in.
 */
@Composable
fun ScanScreen(onClose: () -> Unit, onScanned: (Code) -> Unit, onManual: () -> Unit) {
    val context = LocalContext.current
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
                CameraScan(onClose, onScanned, onManual)
            } else {
                ScanLayout(
                    onClose = onClose,
                    onManual = onManual,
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
private fun CameraScan(onClose: () -> Unit, onScanned: (Code) -> Unit, onManual: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val haptics = LocalHapticFeedback.current
    val controller = remember { LifecycleCameraController(context) }
    val preview = remember { arrayOfNulls<PreviewView>(1) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    var seen by remember { mutableStateOf(emptyList<SeenCode>()) }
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
        val scanner = BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(ScanFormats.mlKit.first(), *ScanFormats.mlKit.drop(1).toIntArray())
                .build(),
        )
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
                    SeenCode(code, corners.map { Offset(it.x.toFloat(), it.y.toFloat()) })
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
            onClose = onClose,
            onManual = onManual,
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
        val stroke = Stroke(3.dp.toPx(), join = StrokeJoin.Round)
        // Once one is taken, only its outline stays.
        for (code in seen.filter { found == null || it.code == found }) {
            val outline = Path().apply {
                moveTo(code.outline.first().x, code.outline.first().y)
                code.outline.drop(1).forEach { lineTo(it.x, it.y) }
                close()
            }
            if (choices.size > 1 && found == null) drawPath(outline, Seen.copy(alpha = 0.22f))
            drawPath(outline, Seen, style = stroke)
        }
    }

    ScanLayout(
        onClose = onClose,
        onManual = onManual,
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
            Hint(choices = if (found == null) choices else emptyList(), onPick = accept)
            if (zoom.max >= ZoomLevels.last()) {
                ZoomChoice(zoom.ratio, onPick = ::setZoom, modifier = Modifier.padding(top = 16.dp))
            }
        },
    )
}

/**
 * Top bar, the middle, what goes under it and "Enter manually" at the bottom, over the camera.
 * On a phone held sideways the hints and buttons go to a column on the right.
 */
@Composable
private fun ScanLayout(
    onClose: () -> Unit,
    onManual: () -> Unit,
    middle: @Composable BoxScope.() -> Unit,
    action: @Composable () -> Unit = {},
    below: @Composable ColumnScope.() -> Unit = {},
) {
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding(),
    ) {
        if (isWide(maxWidth, maxHeight)) {
            Row(Modifier.fillMaxSize()) {
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    TopRow(onClose, action)
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                        content = middle,
                    )
                }
                Column(
                    Modifier
                        .width(SIDE_PANEL)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    below()
                    ManualButton(onManual)
                }
            }
        } else {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                TopRow(onClose, action)
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                    content = middle,
                )
                below()
                ManualButton(onManual)
            }
        }
    }
}

/** Sideways on a phone: too low for the hints under the camera. */
private fun isWide(width: Dp, height: Dp): Boolean = width > height && height < WIDE_MAX_HEIGHT

@Composable
private fun TopRow(onClose: () -> Unit, action: @Composable () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .padding(top = 8.dp)
            .height(52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.close))
        }
        Text(
            stringResource(R.string.scan_title),
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { action() }
    }
}

@Composable
private fun ManualButton(onManual: () -> Unit) {
    OutlinedButton(
        onClick = onManual,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.45f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
        modifier = Modifier
            .padding(horizontal = 20.dp)
            .padding(top = 20.dp, bottom = 16.dp)
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .height(52.dp),
    ) {
        Icon(Icons.Outlined.Edit, contentDescription = null, Modifier.size(20.dp))
        Text(
            stringResource(R.string.add_manual),
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

/** What the camera needs or why it is not there, with the one thing to do about it. */
@Composable
private fun Message(
    icon: @Composable () -> Unit,
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    action: Int? = null,
    onAction: () -> Unit = {},
) {
    Column(
        modifier.padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        icon()
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(text, fontSize = 15.sp, color = Mist, textAlign = TextAlign.Center)
        if (action != null) {
            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Ink),
                modifier = Modifier.padding(top = 8.dp),
            ) {
                Text(stringResource(action), fontWeight = FontWeight.SemiBold)
            }
        }
    }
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

/** "EAN-13 · opening the form…" once a code is taken. */
@Composable
private fun FoundPill(code: Code) {
    Row(
        Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White)
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Rounded.Check, contentDescription = null, tint = Teal, modifier = Modifier.size(18.dp))
        Text(
            stringResource(R.string.scan_found, code.format.label),
            color = Ink,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** How scanning works, or the codes to pick from when there are several in view. */
@Composable
private fun Hint(choices: List<Code>, onPick: (Code) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (choices.size > 1) {
            Text(
                stringResource(R.string.scan_pick),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            FlowRow(
                Modifier.padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                choices.take(MAX_CHOICES).forEach { code ->
                    Surface(
                        onClick = { onPick(code) },
                        shape = RoundedCornerShape(20.dp),
                        color = Color.White.copy(alpha = 0.14f),
                        contentColor = Color.White,
                        border = BorderStroke(1.dp, Seen),
                    ) {
                        Text(
                            "${code.format.label} · ${short(code.value)}",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        } else {
            Text(
                stringResource(R.string.scan_hint_title),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Text(stringResource(R.string.scan_hint), fontSize = 14.sp, color = Mist, textAlign = TextAlign.Center)
        }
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

/** A long value cut in the middle, so each choice still shows how it starts and ends. */
private fun short(value: String): String =
    if (value.length <= 18) value else value.take(8) + "…" + value.takeLast(6)

private fun cameraAllowed(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

private fun openAppSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
    runCatching { context.startActivity(intent) }
}
