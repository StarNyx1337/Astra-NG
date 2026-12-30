package wrok.astra.vpn

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.ImageFormat
import android.graphics.Paint
import android.hardware.Camera
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Message
import android.view.Gravity
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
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
    private var cameraOpening = false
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
        root.addView(surface, FrameLayout.LayoutParams(-1, -1))
        root.addView(ViewfinderView(this), FrameLayout.LayoutParams(-1, -1))
        val overlay = TextView(this).apply {
            text = "对准二维码添加订阅"
            textSize = 16f
            setTextColor(0xFFE6ECFF.toInt())
            setBackgroundColor(0x990B0F19.toInt())
            alpha = 0.9f
        }
        root.addView(
            overlay,
            FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = 48 },
        )
        val hint = TextView(this).apply {
            text = "支持 V2rayNG / Clash 订阅与节点分享链接"
            textSize = 12f
            setTextColor(0xFFC9D4FF.toInt())
            setBackgroundColor(0x990B0F19.toInt())
        }
        root.addView(
            hint,
            FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = 64 },
        )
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
        if (camera != null || cameraOpening) return
        cameraOpening = true
        try {
            camera = Camera.open().also { cam ->
                cam.setDisplayOrientation(90)
                applyPreviewSize(cam)
            }
            val holder = previewHolder
            if (holder != null && holder.surface?.isValid == true) {
                startPreview(holder)
            }
        } catch (t: Throwable) {
            AstraLogger.e("QrScan", "打开相机失败", t)
            fail("无法打开相机")
        } finally {
            cameraOpening = false
        }
    }

    private fun applyPreviewSize(cam: Camera) {
        val params = cam.parameters
        val sizes = params.supportedPreviewSizes ?: return
        // 预览缓冲区始终是相机横屏坐标系（宽 > 高），setDisplayOrientation 只旋转屏幕显示
        val best = sizes
            .filter { it.width >= it.height && it.width <= 1280 && it.width >= 320 }
            .minByOrNull { abs(it.width.toDouble() / it.height - 16.0 / 9.0) }
        if (best != null) params.setPreviewSize(best.width, best.height)
        params.previewFormat = ImageFormat.NV21
        if (params.supportedFocusModes?.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE) == true) {
            params.focusMode = Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE
        }
        cam.parameters = params
    }

    private fun startPreview(holder: SurfaceHolder) {
        val cam = camera ?: return
        try {
            cam.stopPreview()
            cam.setPreviewDisplay(holder)
            applyPreviewSize(cam)
            cam.startPreview()
            cam.setPreviewCallbackWithBuffer(null)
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
        if (holder.surface?.isValid == true) startPreview(holder)
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        runCatching {
            camera?.stopPreview()
            camera?.setPreviewCallbackWithBuffer(null)
        }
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
            statusView.postDelayed({ finish() }, 1800)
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

    private class ViewfinderView(context: Context) : View(context) {
        private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF7CE7FF.toInt()
            strokeWidth = 3f
            style = Paint.Style.STROKE
        }
        private val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF7CE7FF.toInt()
            strokeWidth = 10f
            style = Paint.Style.STROKE
        }
        private val shadePaint = Paint().apply { color = 0x55000000 }

        init { setWillNotDraw(false) }

        override fun onDraw(canvas: Canvas) {
            val size = minOf(width, height) * 0.72f
            val left = (width - size) / 2f
            val top = (height - size) / 2f
            val right = left + size
            val bottom = top + size
            canvas.drawRect(0f, 0f, width.toFloat(), top, shadePaint)
            canvas.drawRect(0f, bottom, width.toFloat(), height.toFloat(), shadePaint)
            canvas.drawRect(0f, top, left, bottom, shadePaint)
            canvas.drawRect(right, top, width.toFloat(), bottom, shadePaint)
            canvas.drawRect(left, top, right, bottom, framePaint)
            val c = size * 0.16f
            canvas.drawLines(
                floatArrayOf(
                    left, top + c, left, top, left, top, left + c, top,
                    right - c, top, right, top, right, top, right, top + c,
                    left, bottom - c, left, bottom, left, bottom, left + c, bottom,
                    right - c, bottom, right, bottom, right, bottom, right, bottom - c,
                ),
                cornerPaint,
            )
        }
    }
}
