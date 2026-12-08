@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package dev.jaysonguillen.opticbubbles.scan

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.plus
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.AVFoundation.AVCaptureConnection
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVCaptureDeviceInput
import platform.AVFoundation.AVCaptureFocusModeContinuousAutoFocus
import platform.AVFoundation.AVCaptureOutput
import platform.AVFoundation.AVCaptureSession
import platform.AVFoundation.AVCaptureSessionPreset1920x1080
import platform.AVFoundation.AVCaptureTorchModeOff
import platform.AVFoundation.AVCaptureTorchModeOn
import platform.AVFoundation.AVCaptureVideoDataOutput
import platform.AVFoundation.AVCaptureVideoDataOutputSampleBufferDelegateProtocol
import platform.AVFoundation.AVCaptureVideoOrientationPortrait
import platform.AVFoundation.AVCaptureVideoPreviewLayer
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.exposurePointOfInterestSupported
import platform.AVFoundation.focusPointOfInterestSupported
import platform.AVFoundation.hasTorch
import platform.AVFoundation.isFocusModeSupported
import platform.AVFoundation.focusMode
import platform.AVFoundation.focusPointOfInterest
import platform.AVFoundation.exposurePointOfInterest
import platform.AVFoundation.setFocusMode
import platform.AVFoundation.setFocusPointOfInterest
import platform.AVFoundation.setExposurePointOfInterest
import platform.AVFoundation.setTorchMode
import platform.CoreGraphics.CGPoint
import platform.CoreMedia.CMSampleBufferGetImageBuffer
import platform.CoreMedia.CMSampleBufferRef
import platform.CoreVideo.CVPixelBufferGetBaseAddressOfPlane
import platform.CoreVideo.CVPixelBufferGetBytesPerRowOfPlane
import platform.CoreVideo.CVPixelBufferGetHeightOfPlane
import platform.CoreVideo.CVPixelBufferGetWidthOfPlane
import platform.CoreVideo.CVPixelBufferLockBaseAddress
import platform.CoreVideo.CVPixelBufferUnlockBaseAddress
import platform.CoreVideo.kCVPixelBufferLock_ReadOnly
import platform.Foundation.NSError
import platform.darwin.DISPATCH_QUEUE_SERIAL
import platform.darwin.NSObject
import platform.darwin.dispatch_queue_create
import platform.darwin.dispatch_queue_t
import platform.posix.memcpy

/** The phone's rear camera, handing each picture's brightness plane to [onFrame] on a background queue. */
class IosCamera(private val onFrame: (GrayImage) -> Unit) {
    val session = AVCaptureSession()
    val queue: dispatch_queue_t = dispatch_queue_create("opticbubbles.camera", DISPATCH_QUEUE_SERIAL as platform.darwin.dispatch_queue_attr_t?)
    val device: AVCaptureDevice? = AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo)
    val previewLayer: AVCaptureVideoPreviewLayer = AVCaptureVideoPreviewLayer(session = session).also {
        it.videoGravity = AVLayerVideoGravityResizeAspectFill
    }
    private val delegate = FrameDelegate { gray -> onFrame(gray) }
    private var configured = false

    val hasCamera: Boolean get() = device != null
    val hasTorch: Boolean get() = device?.hasTorch == true

    /** Sets the camera up and starts it; false if there is no camera or it can't be used. */
    fun start(): Boolean {
        val camera = device ?: return false
        if (!configured) {
            val input = memScoped {
                val error = alloc<kotlinx.cinterop.ObjCObjectVar<NSError?>>()
                AVCaptureDeviceInput.deviceInputWithDevice(camera, error.ptr)
            } ?: return false
            session.beginConfiguration()
            if (session.canSetSessionPreset(AVCaptureSessionPreset1920x1080)) session.sessionPreset = AVCaptureSessionPreset1920x1080
            if (session.canAddInput(input)) session.addInput(input)
            val output = AVCaptureVideoDataOutput()
            output.alwaysDiscardsLateVideoFrames = true
            output.setSampleBufferDelegate(delegate, queue = queue)
            if (session.canAddOutput(output)) session.addOutput(output)
            // Pictures arrive upright (portrait), the way the preview shows them, so marks can be placed by simple scaling.
            output.connectionWithMediaType(AVMediaTypeVideo)?.let { c -> if (c.isVideoOrientationSupported()) c.videoOrientation = AVCaptureVideoOrientationPortrait }
            previewLayer.connection?.let { c -> if (c.isVideoOrientationSupported()) c.videoOrientation = AVCaptureVideoOrientationPortrait }
            session.commitConfiguration()
            configured = true
        }
        if (!session.running) session.startRunning()
        return true
    }

    fun stop() {
        setTorch(false)
        if (session.running) session.stopRunning()
    }

    fun setTorch(on: Boolean) {
        val camera = device ?: return
        if (!camera.hasTorch) return
        if (camera.lockForConfiguration(null)) {
            camera.setTorchMode(if (on) AVCaptureTorchModeOn else AVCaptureTorchModeOff)
            camera.unlockForConfiguration()
        }
    }

    /** Focuses and meters the light at [x], [y] in the preview's own points. */
    fun focusAt(x: Double, y: Double) {
        val camera = device ?: return
        val point: CValuePoint = previewLayer.captureDevicePointOfInterestForPoint(platform.CoreGraphics.CGPointMake(x, y))
        if (camera.lockForConfiguration(null)) {
            if (camera.focusPointOfInterestSupported) camera.focusPointOfInterest = point
            if (camera.isFocusModeSupported(platform.AVFoundation.AVCaptureFocusModeAutoFocus)) camera.focusMode = platform.AVFoundation.AVCaptureFocusModeAutoFocus
            if (camera.exposurePointOfInterestSupported) camera.exposurePointOfInterest = point
            camera.unlockForConfiguration()
        }
    }

    private class FrameDelegate(private val deliver: (GrayImage) -> Unit) : NSObject(), AVCaptureVideoDataOutputSampleBufferDelegateProtocol {
        override fun captureOutput(output: AVCaptureOutput, didOutputSampleBuffer: CMSampleBufferRef?, fromConnection: AVCaptureConnection) {
            val buffer = CMSampleBufferGetImageBuffer(didOutputSampleBuffer ?: return) ?: return
            CVPixelBufferLockBaseAddress(buffer, kCVPixelBufferLock_ReadOnly)
            try {
                val base = CVPixelBufferGetBaseAddressOfPlane(buffer, 0u)?.reinterpret<ByteVar>() ?: return
                val w = CVPixelBufferGetWidthOfPlane(buffer, 0u).toInt()
                val h = CVPixelBufferGetHeightOfPlane(buffer, 0u).toInt()
                val stride = CVPixelBufferGetBytesPerRowOfPlane(buffer, 0u).toInt()
                val pixels = ByteArray(w * h)
                pixels.usePinned { pinned ->
                    for (row in 0 until h) memcpy(pinned.addressOf(row * w), base + (row * stride).toLong(), w.toULong())
                }
                deliver(GrayImage(w, h, pixels))
            } finally {
                CVPixelBufferUnlockBaseAddress(buffer, kCVPixelBufferLock_ReadOnly)
            }
        }
    }
}

private typealias CValuePoint = kotlinx.cinterop.CValue<CGPoint>
