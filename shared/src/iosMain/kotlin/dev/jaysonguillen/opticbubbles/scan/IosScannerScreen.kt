@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class, ExperimentalComposeUiApi::class)

package dev.jaysonguillen.opticbubbles.scan

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeContentPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import dev.jaysonguillen.opticbubbles.data.ScanSource
import dev.jaysonguillen.opticbubbles.data.Scoring
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.toByteArray
import dev.jaysonguillen.opticbubbles.ui.EmptyState
import dev.jaysonguillen.opticbubbles.ui.ScanBrackets
import dev.jaysonguillen.opticbubbles.ui.GoodPill
import dev.jaysonguillen.opticbubbles.ui.Pill
import dev.jaysonguillen.opticbubbles.ui.ScanCapture
import dev.jaysonguillen.opticbubbles.ui.ScannerRequest
import dev.jaysonguillen.opticbubbles.ui.drawLiveMark
import dev.jaysonguillen.opticbubbles.ui.WrongKeyWatcher
import dev.jaysonguillen.opticbubbles.ui.theme.status
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.delay
import platform.AVFoundation.AVAuthorizationStatusAuthorized
import platform.AVFoundation.AVAuthorizationStatusNotDetermined
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVCaptureVideoPreviewLayer
import platform.QuartzCore.CATransaction
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.authorizationStatusForMediaType
import platform.AVFoundation.requestAccessForMediaType
import platform.CoreGraphics.CGRectMake
import platform.UIKit.UIImpactFeedbackGenerator
import platform.UIKit.UIImpactFeedbackStyle
import platform.UIKit.UIView
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_get_main_queue
import platform.Foundation.NSDate
import platform.Foundation.timeIntervalSince1970
import platform.UIKit.UIImage
import kotlin.math.hypot
import kotlin.math.max

private fun onMain(block: () -> Unit) = dispatch_async(dispatch_get_main_queue()) { block() }

/** A view that keeps the camera's preview layer exactly the size of the view. */
private class PreviewContainer(private val preview: AVCaptureVideoPreviewLayer) : UIView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0)) {
    init { layer.addSublayer(preview) }

    override fun layoutSubviews() {
        super.layoutSubviews()
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        preview.frame = bounds
        CATransaction.commit()
    }
}

/** The iPhone camera screen: live marks over the sheet, then a button to take it, or a photo from the library. */
@Composable
fun IosScannerScreen(request: ScannerRequest) {
    var permission by remember { mutableStateOf(AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo)) }
    LaunchedEffect(Unit) {
        if (permission == AVAuthorizationStatusNotDetermined) {
            AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { granted ->
                onMain { permission = AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo) }
            }
        }
    }
    ScannerContent(request, cameraAllowed = permission == AVAuthorizationStatusAuthorized, permissionAsked = permission != AVAuthorizationStatusNotDetermined)
}

@Composable
private fun ScannerContent(request: ScannerRequest, cameraAllowed: Boolean, permissionAsked: Boolean) {
    val key = request.key
    val batch = request.batch
    val current = rememberUpdatedState(request)
    val layout = remember(key.spec) { SheetLayout.build(key.spec) }
    val haptics = remember { UIImpactFeedbackGenerator(style = UIImpactFeedbackStyle.UIImpactFeedbackStyleMedium) }
    val photos = remember { IosPhotoPicker() }

    var status by remember { mutableStateOf<ScanStatus>(ScanStatus.Searching) }
    var overlay by remember { mutableStateOf<Overlay?>(null) }
    var capturing by remember { mutableStateOf(false) }
    var scanned by remember { mutableStateOf(0) }
    var savedNote by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<ScanCapture?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var torchOn by remember { mutableStateOf(false) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    LaunchedEffect(savedNote) { if (savedNote != null) { delay(1800); savedNote = null } }
    LaunchedEffect(message) { if (message != null) { delay(3500); message = null } }
    LaunchedEffect(focusPoint) { if (focusPoint != null) { delay(900); focusPoint = null } }

    /** A sheet was taken, from the camera or a photo. Runs on the main thread. */
    fun taken(capture: ScanCapture) {
        if (!current.value.batch) {
            current.value.onCapture(capture)
        } else {
            pending = capture   // not saved yet: it waits for the teacher to say whose it is
            haptics.impactOccurred()
            capturing = false
        }
    }

    fun toCapture(c: Capture, source: ScanSource = ScanSource.Camera): ScanCapture = ScanCapture(
        c.answers,
        listOfNotNull(ScanImages.pageJpeg(ScanImages.page(c.flattened, layout), layout) { GrayPictures.jpeg(it, 0.85) }),
        ScanImages.nameLine(c.flattened)?.let { GrayPictures.jpeg(it, 0.8) },
        c.doubtful,
        source,
    )

    val session = remember(layout) {
        ScanSession(
            layout, key.answers, keepScanning = batch,
            onStatus = { s -> onMain { status = s } },
            onOverlay = { o -> onMain { overlay = o } },
            onCapture = { c -> val sc = toCapture(c); onMain { taken(sc) } },
            clock = { (NSDate().timeIntervalSince1970 * 1000).toLong() },
        )
    }
    val camera = remember { IosCamera { gray -> session.process(gray) } }
    var running by remember { mutableStateOf(false) }

    DisposableEffect(cameraAllowed) {
        running = cameraAllowed && camera.start()
        onDispose { camera.stop() }
    }
    LaunchedEffect(torchOn) { camera.setTorch(torchOn) }

    WrongKeyWatcher(status, request)
    val reading = status as? ScanStatus.Reading
    val ready = reading != null && reading.frames >= reading.needed
    LaunchedEffect(ready) { if (!ready) capturing = false }
    val tone = when {
        status is ScanStatus.WrongSheet -> MaterialTheme.colorScheme.error
        status is ScanStatus.NextSheet -> MaterialTheme.status.good
        reading != null -> MaterialTheme.status.good
        else -> Color.White
    }
    val hint = when {
        message != null -> message!!
        status is ScanStatus.Searching -> "Point at the sheet and keep all 4 corner squares in view."
        status is ScanStatus.WrongSheet -> (status as ScanStatus.WrongSheet).found?.let { "This is a ${it.summary} sheet, but the key is ${key.spec.summary}." } ?: "This doesn't look like a ${key.spec.summary} sheet. Check you chose the right key."
        status is ScanStatus.NextSheet -> "Saved. Lift this sheet away, then show the next one."
        ready && batch -> "Looks good. Tap Save sheet, then say whose it is."
        ready -> "Looks good. Check the marks, then tap Review score."
        else -> "Hold steady…"
    }

    /** Reads a photo of a sheet instead of the live camera. */
    fun readPhoto(image: UIImage) {
        message = "Reading the photo…"
        dispatch_async(dispatch_get_global_queue(0, 0u)) {
            val gray = GrayPictures.fromImage(image)
            val result = SheetReader.read(gray, layout, layout.pages[0])
            onMain {
                when (result) {
                    is SheetReading.Success -> { message = null; taken(toCapture(Capture(result.answers, result.flattened, result.fills.indices.filter { AnswerReader.isDoubtful(result.fills[it]) }), ScanSource.Upload)) }
                    is SheetReading.WrongSheet -> message = "That doesn't look like a ${key.spec.summary} sheet. Check you chose the right key."
                    is SheetReading.NotFound -> message = "Couldn't find the four corner squares in that photo. Keep the whole sheet in view."
                }
            }
        }
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black).pointerInput(running) {
            // Tap anywhere on the picture to focus and meter the light there.
            if (running) detectTapGestures { tap -> camera.focusAt(tap.x / density.toDouble(), tap.y / density.toDouble()); focusPoint = tap }
        },
    ) {
        if (running) {
            UIKitView(
                factory = { PreviewContainer(camera.previewLayer) },
                modifier = Modifier.fillMaxSize(),
                properties = UIKitInteropProperties(isInteractive = false, isNativeAccessibilityEnabled = false),
            )

            // Corner brackets: where the four black squares of the sheet should land. They breathe while searching.
            ScanBrackets(tone, searching = status is ScanStatus.Searching, modifier = Modifier.fillMaxSize().padding(start = 28.dp, end = 28.dp, top = 120.dp, bottom = 270.dp))

            // Live marks: green on right answers, red on wrong ones, dotted rings where the right answer was.
            val live = overlay
            if (live != null) {
                Canvas(Modifier.fillMaxSize()) {
                    // The preview fills the screen, so the picture is scaled to cover it and centred.
                    val s = max(size.width / live.frameWidth, size.height / live.frameHeight)
                    val ox = (size.width - live.frameWidth * s) / 2
                    val oy = (size.height - live.frameHeight * s) / 2
                    if (live.outline.size == 8) drawSheetOutline(List(4) { Offset(ox + live.outline[it * 2] * s, oy + live.outline[it * 2 + 1] * s) }, tone)
                    for (m in live.marks) drawLiveMark(m.kind, Offset(ox + m.x * s, oy + m.y * s), m.radius * s)
                }
            }
            focusPoint?.let { p ->
                Canvas(Modifier.fillMaxSize()) {
                    drawCircle(Color.White, 34.dp.toPx(), p, style = Stroke(2.5.dp.toPx()))
                    drawCircle(Color.White.copy(alpha = 0.9f), 4.dp.toPx(), p)
                }
            }
        } else {
            // No live camera (the simulator, or permission refused): a sheet can still be read from a photo.
            Column(Modifier.fillMaxSize().safeContentPadding(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                EmptyState(
                    Icons.Rounded.CameraAlt,
                    if (permissionAsked && !cameraAllowed) "Camera access is off" else "No camera on this device",
                    if (permissionAsked && !cameraAllowed) "Turn the camera on for OpticBubbles in Settings, or scan from a photo of the sheet."
                    else "You can still scan from a photo of the sheet in your library.",
                    Modifier.background(MaterialTheme.colorScheme.background, MaterialTheme.shapes.extraLarge),
                    action = { Button(onClick = { photos.pick(::readPhoto) }) { Text("Choose a photo") } },
                )
            }
        }

        Column(Modifier.align(Alignment.TopCenter).safeContentPadding().padding(12.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IconButton(
                    // Sheets already saved in a batch are kept, so leaving goes to naming them rather than losing them.
                    onClick = { if (batch && scanned > 0) request.onFinish() else request.onClose() },
                    colors = IconButtonDefaults.iconButtonColors(containerColor = Color.Black.copy(alpha = 0.55f), contentColor = Color.White),
                ) { Icon(Icons.Rounded.Close, contentDescription = "Close camera") }
                Text(
                    key.name, color = Color.White, style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 14.dp, vertical = 8.dp),
                )
                Spacer(Modifier.weight(1f))
                if (camera.hasTorch && running) {
                    IconButton(
                        onClick = { torchOn = !torchOn },
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = if (torchOn) Color.White else Color.Black.copy(alpha = 0.55f),
                            contentColor = if (torchOn) Color.Black else Color.White,
                        ),
                    ) { Icon(if (torchOn) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff, contentDescription = if (torchOn) "Turn the light off" else "Turn the light on") }
                }
                if (batch && scanned > 0) Button(onClick = { request.onFinish() }) { Text("Finish · $scanned") }
            }
            savedNote?.let { Row(Modifier.align(Alignment.CenterHorizontally)) { GoodPill(it, Icons.Rounded.Check) } }
        }

        Column(
            Modifier.align(Alignment.BottomCenter).safeContentPadding().padding(16.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (running) {
                Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(Color.Black.copy(alpha = 0.65f)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(tone))
                        Text(hint, color = Color.White, style = MaterialTheme.typography.bodyMedium)
                    }
                    overlay?.let { live ->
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
                    onClick = { capturing = true; dispatch_async(camera.queue) { session.capture() } },
                    enabled = ready && !capturing && pending == null,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    colors = ButtonDefaults.buttonColors(disabledContainerColor = Color.Black.copy(alpha = 0.55f), disabledContentColor = Color.White.copy(alpha = 0.7f)),
                ) {
                    Icon(Icons.Rounded.Check, null, Modifier.size(20.dp))
                    Spacer(Modifier.size(8.dp))
                    Text(if (capturing) "Reading…" else if (batch) "Save sheet" else "Review score")
                }
            } else if (message != null) {
                Text(message!!, color = Color.White, modifier = Modifier.clip(MaterialTheme.shapes.large).background(Color.Black.copy(alpha = 0.7f)).padding(16.dp))
            }
            OutlinedButton(
                onClick = { photos.pick(::readPhoto) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.Black.copy(alpha = 0.45f), contentColor = Color.White),
            ) {
                Icon(Icons.Rounded.PhotoLibrary, null, Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text("Scan from a photo")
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
                    pending = null
                },
                { dispatch_async(camera.queue) { session.discardLast() }; pending = null },
            )
        }
    }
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
