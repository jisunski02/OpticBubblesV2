package dev.jaysonguillen.opticbubbles.scan

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeContentPadding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.camera.view.transform.CoordinateTransform
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import java.util.concurrent.TimeUnit
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import dev.jaysonguillen.opticbubbles.ui.GoodPill
import dev.jaysonguillen.opticbubbles.ui.Pill
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import dev.jaysonguillen.opticbubbles.ui.EmptyState
import dev.jaysonguillen.opticbubbles.ui.ScanBrackets
import dev.jaysonguillen.opticbubbles.ui.WrongKeyWatcher
import dev.jaysonguillen.opticbubbles.ui.theme.status
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import dev.jaysonguillen.opticbubbles.data.Scoring
import dev.jaysonguillen.opticbubbles.ui.ScannerRequest
import kotlinx.coroutines.delay
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.ui.ScanCapture
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import java.util.concurrent.Executors

@Composable
fun CameraScanScreen(request: ScannerRequest) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) permission.launch(Manifest.permission.CAMERA) }

    if (granted) {
        CameraContent(request)
    } else {
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeContentPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            EmptyState(
                Icons.Rounded.CameraAlt,
                "Camera access needed",
                "OpticBubbles uses the camera only to read shaded answer sheets. Nothing is recorded or sent anywhere.",
                action = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button(onClick = { permission.launch(Manifest.permission.CAMERA) }) { Text("Allow camera") }
                        TextButton(onClick = request.onClose) { Text("Not now") }
                    }
                },
            )
        }
    }
}

@Composable
private fun CameraContent(request: ScannerRequest) {
    val key = request.key
    val batch = request.batch
    val current = rememberUpdatedState(request)
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val lifecycleOwner = context as LifecycleOwner
    val layout = remember(key.spec) { SheetLayout.build(key.spec) }

    var status by remember { mutableStateOf<ScanStatus>(ScanStatus.Searching) }
    var overlay by remember { mutableStateOf<LiveOverlay?>(null) }
    var capturing by remember { mutableStateOf(false) }
    // Camera comfort: the torch for a dim classroom, and tap-to-focus.
    var camera by remember { mutableStateOf<Camera?>(null) }
    var torchOn by remember { mutableStateOf(false) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    val hasTorch = camera?.cameraInfo?.hasFlashUnit() == true
    LaunchedEffect(camera, torchOn) { camera?.cameraControl?.enableTorch(torchOn) }
    LaunchedEffect(focusPoint) { if (focusPoint != null) { delay(900); focusPoint = null } }
    // Batch mode: sheets taken so far, and a short confirmation after each one.
    var scanned by remember { mutableStateOf(0) }
    var savedNote by remember { mutableStateOf<String?>(null) }
    // Batch mode: the sheet just taken, held while the teacher says whose it is.
    var pending by remember { mutableStateOf<ScanCapture?>(null) }
    LaunchedEffect(savedNote) { if (savedNote != null) { delay(1800); savedNote = null } }
    // A photo of a sheet from the gallery, read once with the same reader as the live camera.
    var photoNote by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(photoNote) { if (photoNote != null && photoNote?.endsWith("…") == false) { delay(3500); photoNote = null } }
    // Batch mode: photos already read that are waiting their turn to be named.
    var queued by remember { mutableStateOf<List<ScanCapture>>(emptyList()) }
    fun showNext() { pending = queued.firstOrNull(); queued = queued.drop(1) }
    val scope = rememberCoroutineScope()

    val processor = remember(layout) {
        val main = ContextCompat.getMainExecutor(context)
        FrameProcessor(
            layout,
            key.answers,
            keepScanning = batch,
            onStatus = { s -> main.execute { status = s } },
            onOverlay = { o -> main.execute { overlay = o } },
            onPage = { answers, jpeg, nameJpeg, doubtful ->
                main.execute {
                    val capture = ScanCapture(answers, listOf(jpeg), nameJpeg, doubtful)
                    if (!current.value.batch) {
                        current.value.onCapture(capture)
                    } else {
                        // Not saved yet: it waits for the teacher to say whose it is.
                        pending = capture
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        capturing = false
                    }
                }
            },
        )
    }

    // Reads one or many photos with the same reader as the camera. In batch mode every sheet that reads is queued,
    // then each is shown for naming in turn; the ones that can't be read are counted and reported at the end.
    fun readPhotos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch {
            val reads = mutableListOf<ScanCapture>()
            var failure: String? = null
            uris.forEachIndexed { n, uri ->
                photoNote = if (uris.size == 1) "Reading the photo…" else "Reading photo ${n + 1} of ${uris.size}…"
                when (val outcome = withContext(Dispatchers.Default) { PhotoScan.read(context, uri, layout) }) {
                    is PhotoScan.Outcome.Read -> reads += outcome.capture
                    is PhotoScan.Outcome.WrongSheet -> {
                        failure = "That photo isn't a ${key.spec.summary} sheet"
                        if (uris.size == 1) status = ScanStatus.WrongSheet(outcome.found)
                    }
                    PhotoScan.Outcome.NoSheet -> failure = "Couldn't find the four corner squares in that photo. Keep the whole sheet in view."
                    PhotoScan.Outcome.Unreadable -> failure = "That photo couldn't be opened."
                }
            }
            photoNote = when {
                uris.size == 1 -> failure
                reads.size == uris.size -> "${reads.size} photos read"
                else -> "${reads.size} of ${uris.size} photos read · ${uris.size - reads.size} need a retake"
            }
            val first = reads.firstOrNull() ?: return@launch
            if (!current.value.batch) {
                current.value.onCapture(first)
            } else {
                queued = reads.drop(1)
                pending = first
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                capturing = false
            }
        }
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) readPhotos(listOf(uri)) }
    val photosPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris -> readPhotos(uris) }

    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER; keepScreenOn = true } }
    DisposableEffect(processor) {
        val executor = Executors.newSingleThreadExecutor()
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            val provider = providerFuture.get()
            val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(
                    ResolutionSelector.Builder()
                        .setResolutionStrategy(ResolutionStrategy(Size(1920, 1440), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                        .build(),
                )
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also { it.setAnalyzer(executor, processor) }
            provider.unbindAll()
            camera = provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            runCatching { providerFuture.get().unbindAll() }
            executor.shutdown()
        }
    }

    WrongKeyWatcher(status, request)
    val reading = status as? ScanStatus.Reading
    // Steady for a few frames: the marks can be trusted and the teacher may move on to the score.
    val ready = reading != null && reading.frames >= reading.needed
    LaunchedEffect(ready) { if (!ready) capturing = false }
    val tone = when {
        status is ScanStatus.WrongSheet -> MaterialTheme.colorScheme.error
        status is ScanStatus.NextSheet -> MaterialTheme.status.good
        reading != null -> MaterialTheme.status.good
        else -> Color.White
    }
    val hint = when {
        status is ScanStatus.Searching -> "Point at the sheet and keep all 4 corner squares in view."
        status is ScanStatus.WrongSheet -> (status as ScanStatus.WrongSheet).found?.let { "This is a ${it.summary} sheet, but the key is ${key.spec.summary}." } ?: "This doesn't look like a ${key.spec.summary} sheet. Check you chose the right key."
        status is ScanStatus.NextSheet -> "Saved. Lift this sheet away, then show the next one."
        ready && batch -> "Looks good. Tap Save sheet, then say whose it is."
        ready -> "Looks good. Check the marks, then tap Review score."
        else -> "Hold steady…"
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
            // Tap anywhere on the picture to focus and meter the light there; buttons keep their own taps.
            detectTapGestures { tap ->
                val point = previewView.meteringPointFactory.createPoint(tap.x, tap.y)
                camera?.cameraControl?.startFocusAndMetering(
                    FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
                        .setAutoCancelDuration(3, TimeUnit.SECONDS)
                        .build(),
                )
                focusPoint = tap
            }
        },
    ) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

        focusPoint?.let { p ->
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(Color.White, radius = 34.dp.toPx(), center = p, style = Stroke(2.5.dp.toPx()))
                drawCircle(Color.White.copy(alpha = 0.9f), radius = 4.dp.toPx(), center = p)
            }
        }

        // Corner brackets: where the four black squares of the sheet should land. They breathe while searching.
        ScanBrackets(tone, searching = status is ScanStatus.Searching, modifier = Modifier.fillMaxSize().padding(start = 28.dp, end = 28.dp, top = 120.dp, bottom = 270.dp))

        // Live marks: green dots on right answers, red on wrong ones, dotted rings where the right answer was.
        val live = overlay
        if (live != null) {
            Canvas(Modifier.fillMaxSize()) {
                val target = previewView.outputTransform
                val source = live.transform
                if (target != null && source != null && live.outline.size == 8) {
                    val corners = live.outline.copyOf()
                    CoordinateTransform(source, target).mapPoints(corners)
                    drawSheetOutline(List(4) { Offset(corners[it * 2], corners[it * 2 + 1]) }, tone)
                }
                if (target != null && source != null && live.marks.isNotEmpty()) {
                    val points = FloatArray(live.marks.size * 4)
                    live.marks.forEachIndexed { i, m ->
                        points[i * 4] = m.x; points[i * 4 + 1] = m.y
                        points[i * 4 + 2] = m.x + m.radius; points[i * 4 + 3] = m.y
                    }
                    CoordinateTransform(source, target).mapPoints(points)
                    live.marks.forEachIndexed { i, m ->
                        val centre = Offset(points[i * 4], points[i * 4 + 1])
                        val r = kotlin.math.hypot(points[i * 4 + 2] - centre.x, points[i * 4 + 3] - centre.y)
                        drawMark(m.kind, centre, r)
                    }
                }
            }
        }

        Column(
            Modifier.align(Alignment.TopCenter).safeContentPadding().padding(12.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IconButton(
                    // Sheets already saved in a batch are kept, so leaving goes to naming them rather than losing them.
                    onClick = { if (batch && scanned > 0) request.onFinish() else request.onClose() },
                    colors = IconButtonDefaults.iconButtonColors(containerColor = Color.Black.copy(alpha = 0.55f), contentColor = Color.White),
                ) { Icon(Icons.Rounded.Close, contentDescription = "Close camera") }
                Text(
                    key.name,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 14.dp, vertical = 8.dp),
                )
                Spacer(Modifier.weight(1f))
                if (hasTorch) {
                    IconButton(
                        onClick = { torchOn = !torchOn },
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = if (torchOn) Color.White else Color.Black.copy(alpha = 0.55f),
                            contentColor = if (torchOn) Color.Black else Color.White,
                        ),
                    ) { Icon(if (torchOn) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff, contentDescription = if (torchOn) "Turn the light off" else "Turn the light on") }
                }
                if (batch && scanned > 0) {
                    Button(onClick = { request.onFinish() }) { Text("Finish · $scanned") }
                }
            }
            val note = savedNote
            if (note != null) {
                Row(Modifier.align(Alignment.CenterHorizontally)) { GoodPill(note, Icons.Rounded.Check) }
            }
            photoNote?.let { text ->
                Row(Modifier.align(Alignment.CenterHorizontally)) { Pill(text, Color.Black.copy(alpha = 0.7f), Color.White) }
            }
        }

        Column(
            Modifier.align(Alignment.BottomCenter).safeContentPadding().padding(16.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(Color.Black.copy(alpha = 0.65f)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(tone))
                    Text(hint, color = Color.White, style = MaterialTheme.typography.bodyMedium)
                }
                if (live != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GoodPill("${live.right} right")
                        Pill("${live.wrong} wrong", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
                if (reading != null) {
                    LinearProgressIndicator(
                        progress = { (reading.frames.toFloat() / reading.needed).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                        color = MaterialTheme.status.good,
                        trackColor = Color.White.copy(alpha = 0.25f),
                        drawStopIndicator = {},
                    )
                }
            }
            Button(
                onClick = { capturing = true; processor.capture() },
                enabled = ready && !capturing && pending == null,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                // Still readable over the camera picture while it waits for a steady sheet.
                colors = ButtonDefaults.buttonColors(
                    disabledContainerColor = Color.Black.copy(alpha = 0.55f),
                    disabledContentColor = Color.White.copy(alpha = 0.7f),
                ),
            ) {
                Icon(Icons.Rounded.Check, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (capturing) "Reading…" else if (batch) "Save sheet" else "Review score")
            }
            TextButton(
                onClick = {
                    val images = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    if (batch) photosPicker.launch(images) else photoPicker.launch(images)
                },
                enabled = pending == null,
                colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
            ) {
                Icon(Icons.Rounded.PhotoLibrary, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (batch) "Scan from photos" else "Scan from a photo")
            }
        }

        pending?.let { taken ->
            val number = scanned + 1
            current.value.naming(
                taken, number,
                { studentId, who ->
                    current.value.onSaveSheet(taken, number, studentId)
                    scanned = number
                    savedNote = "$who · ${Scoring.score(key, taken.answers).correct}/${key.spec.questions} saved"
                    showNext()
                },
                { processor.discardLast(); showNext() },
            )
        }
    }
}

private val LiveGreen = Color(0xFF35E07F)
private val LiveRed = Color(0xFFFF4F4F)
private val LiveAmber = Color(0xFFFFB020)

/** A solid dot inside a dotted ring for a shaded bubble, or just the dotted ring for where an answer should have been. */
private fun DrawScope.drawMark(kind: MarkKind, centre: Offset, r: Float) {
    val colour = when (kind) { MarkKind.RightDot, MarkKind.RightRing -> LiveGreen; MarkKind.PartialRing -> LiveAmber; else -> LiveRed }
    val width = maxOf(1.5.dp.toPx(), r * 0.16f)
    val dotted = Stroke(width, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(width * 0.1f, width * 2.2f)))
    if (kind == MarkKind.RightDot || kind == MarkKind.WrongDot) drawCircle(colour.copy(alpha = 0.9f), r * 0.55f, centre)
    drawCircle(colour, r * 1.25f, centre, style = dotted)
}

/**
 * The paper's outline, snapped to where the sheet really is in the camera picture (CamScanner style): a soft tint inside, a rounded line along the four edges and a dot
 * on each corner, in the colour of the scan's state.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSheetOutline(corners: List<Offset>, color: Color) {
    if (corners.size != 4) return
    val path = androidx.compose.ui.graphics.Path().apply {
        moveTo(corners[0].x, corners[0].y)
        for (index in 1..3) lineTo(corners[index].x, corners[index].y)
        close()
    }
    drawPath(path, color.copy(alpha = 0.10f))
    drawPath(path, color.copy(alpha = 0.95f), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx(), join = androidx.compose.ui.graphics.StrokeJoin.Round))
    for (corner in corners) {
        drawCircle(Color.White, radius = 6.dp.toPx(), center = corner)
        drawCircle(color, radius = 4.dp.toPx(), center = corner)
    }
}
