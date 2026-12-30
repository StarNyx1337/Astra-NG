package wrok.astra.vpn

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.hardware.Camera
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Message
import android.util.Log
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import wrok.astra.vpn.core.AstraLogger
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/** 二维码扫描：识别订阅链接与节点分享链接 */
@Suppress("DEPRECATION")
class QrScanActivity : Activity(), SurfaceHolder.Callback, Camera.PreviewCallback, Handler.Callback {

    companion object {
        const val EXTRA_RESULT = "scan_result"
        private const val MSG_DECODE = 1
        private const val REQ_CAMERA = 42
    }

    private var camera: Camera? = null
    private var previewHolder: SurfaceHolder? = null
    private var workerThread: HandlerThread? = null
    private var workerHandler: Handler? = null
    private val busy = AtomicBoolean(false)
    private val decoded = AtomicBoolean(false)
    private val reader = MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true,
            ),
        )
    }

    private lateinit var statusView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val root = FrameLayout(this)
        val surface = SurfaceView(this)
        val overlay = TextView(this).apply {
            text = "扫码"
            textSize = 16f
            setTextColor(0xFFE6ECFF.toInt())
            setBackgroundColor(0x990B0F19.toInt())
            alpha = 0.85f
        }
        root.addView(surface, FrameLayout.LayoutParams(-1, -1))
        root.addView(overlay, FrameLayout.LayoutParams(-2, -2, android.view.Gravity.TOP or android.view.Gravity.CENTER_HORIZONTAL).apply {
            topMargin = 48
        })
        setContentView(root)
        statusView = overlay
        previewHolder = surface.holder
        previewHolder?.addCallback(this)

        workerThread = HandlerThread("astra-qr").apply { start() }
        workerHandler = Handler(workerThread!!.looper, this)

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
            checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        ) {
            openCamera()
        } else {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), REQ_CAMERA)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_CAMERA) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                openCamera()
            } else {
                fail("无相机权限")
            }
        }
    }

    private fun openCamera() {
        try {
            camera = Camera.open()
            camera?.setDisplayOrientation(90)
            applyPreviewSize()
            val holder = previewHolder
            if (holder != null && holder.surface?.isValid == true) {
                startPreview(holder)
            }
        } catch (t: Throwable) {
            AstraLogger.e("QrScan", "打开相机失败", t)
            fail("无法打开相机")
        }
    }

    private fun applyPreviewSize() {
        val cam = camera ?: return
        val params = cam.parameters
        val sizes = params.supportedPreviewSizes ?: return
        val targetRatio = 9.0 / 16.0
        val best = sizes
            .filter { it.width <= 1280 && it.height <= 720 && it.width >= 320 }
            .minByOrNull { abs((it.width.toDouble() / it.height) - targetRatio) }
        if (best != null) {
            params.setPreviewSize(best.width, best.height)
        }
        params.previewFormat = ImageFormat.NV21
        if (params.supportedFocusModes?.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE) == true) {
            params.focusMode = Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE
        }
        cam.parameters = params
    }

    private fun startPreview(holder: SurfaceHolder) {
        val cam = camera ?: return
        try {
            cam.setPreviewDisplay(holder)
            cam.startPreview()
            cam.setPreviewCallbackWithBuffer(this)
            val size = cam.parameters.previewSize
            val bufferSize = size.width * size.height * ImageFormat.getBitsPerPixel(ImageFormat.NV21) / 8
            repeat(2) { cam.addCallbackBuffer(ByteArray(bufferSize)) }
        } catch (t: Throwable) {
            AstraLogger.e("QrScan", "启动预览失败", t)
            fail("预览失败")
        }
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        if (camera == null) openCamera() else startPreview(holder)
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        if (holder.surface == null) return
        runCatching {
            camera?.stopPreview()
            camera?.setPreviewDisplay(holder)
            applyPreviewSize()
            camera?.startPreview()
        }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        runCatching { camera?.stopPreview(); camera?.setPreviewCallback(null) }
    }

    override fun onPreviewFrame(data: ByteArray, cam: Camera) {
        if (decoded.get() || !busy.compareAndSet(false, true)) {
            cam.addCallbackBuffer(data)
            return
        }
        val size = cam.parameters.previewSize
        val msg = workerHandler?.obtainMessage(MSG_DECODE, DecodeJob(cam, data, size.width, size.height))
        if (msg != null) workerHandler?.sendMessage(msg) else {
            busy.set(false)
            cam.addCallbackBuffer(data)
        }
    }

    override fun handleMessage(msg: Message): Boolean {
        if (msg.what != MSG_DECODE) return false
        val job = msg.obj as? DecodeJob ?: run { busy.set(false); return true }
        try {
            val source = PlanarYUVLuminanceSource(job.data, job.width, job.height, 0, 0, job.width, job.height, false)
            reader.reset()
            val result = reader.decode(BinaryBitmap(HybridBinarizer(source)))
            val text = result?.text
            if (!text.isNullOrBlank() && decoded.compareAndSet(false, true)) {
                AstraLogger.i("QrScan", "识别成功 length=${text.length}")
                setResult(RESULT_OK, Intent().putExtra(EXTRA_RESULT, text))
                finish()
            }
        } catch (_: Throwable) {
            // 单帧未识别到二维码，继续下一帧
        } finally {
            busy.set(false)
            runCatching { job.cam.addCallbackBuffer(job.data) }
        }
        return true
    }

    private fun fail(message: String) {
        if (decoded.compareAndSet(false, true)) {
            statusView.text = message
            AstraLogger.w("QrScan", message)
            statusView.postDelayed({ finish() }, 1500)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        runCatching {
            camera?.stopPreview()
            camera?.setPreviewCallback(null)
            camera?.release()
        }
        camera = null
        workerThread?.quitSafely()
        workerThread = null
        workerHandler = null
    }

    private data class DecodeJob(val cam: Camera, val data: ByteArray, val width: Int, val height: Int)
}
