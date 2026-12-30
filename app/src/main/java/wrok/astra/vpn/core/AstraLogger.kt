package wrok.astra.vpn.core

import android.content.Context
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 实时文件日志生成器。
 *
 * 输出目录：Android/data/<applicationId>/files/logs/
 * 文件名：yyyyMMdd_HHmmss.log（启动时刻的时间戳，即 %time%.log）
 * 每条日志即时追加并 flush，另有周期心跳保证文件持续更新。
 */
object AstraLogger {

    private val lock = Any()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val fileTimeFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
    private val lineTimeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

    @Volatile
    private var currentFile: File? = null

    @Volatile
    private var heartbeatStarted = false

    @Volatile
    private var heartbeatProvider: (() -> String)? = null

    fun init(context: Context): File? = synchronized(lock) {
        if (currentFile != null) return@synchronized currentFile
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        val logsDir = File(base, "logs")
        if (!logsDir.exists() && !logsDir.mkdirs()) {
            Log.e("AstraNG", "Cannot create log directory: ${logsDir.absolutePath}")
            return@synchronized null
        }
        val file = File(logsDir, "${fileTimeFormat.format(Date())}.log")
        currentFile = file
        try {
            FileOutputStream(file, true).use { out ->
                OutputStreamWriter(out, StandardCharsets.UTF_8).use { writer ->
                    writer.write(header(context, file))
                    writer.flush()
                }
            }
        } catch (t: Throwable) {
            Log.e("AstraNG", "Cannot initialize log file", t)
        }
        file
    }

    private fun header(context: Context, file: File): String = buildString {
        append("AstraNG log started at ")
        append(lineTimeFormat.format(Date()))
        append('\n')
        append("file=").append(file.absolutePath).append('\n')
        append("package=").append(context.packageName).append('\n')
        append("device=").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
        append(" api=").append(Build.VERSION.SDK_INT).append('\n')
        append("---\n")
    }

    fun currentLogFile(): File? = currentFile

    fun logDirectory(context: Context): String =
        File(context.getExternalFilesDir(null) ?: context.filesDir, "logs").absolutePath

    fun d(tag: String, message: String) = write("D", tag, message, null)
    fun i(tag: String, message: String) = write("I", tag, message, null)
    fun w(tag: String, message: String) = write("W", tag, message, null)
    fun e(tag: String, message: String, throwable: Throwable? = null) = write("E", tag, message, throwable)

    fun test() {
        i("Log", "日志生成器测试：实时写入成功")
    }

    fun startHeartbeat(provider: () -> String) {
        heartbeatProvider = provider
        if (heartbeatStarted) return
        heartbeatStarted = true
        scope.launch {
            while (isActive) {
                delay(5_000)
                runCatching {
                    val state = heartbeatProvider?.invoke() ?: "unknown"
                    i("Heartbeat", state)
                }
            }
        }
    }

    private fun write(level: String, tag: String, message: String, throwable: Throwable?) {
        val line = buildString {
            append(lineTimeFormat.format(Date()))
            append(" ").append(level).append("/").append(tag)
            append(" [").append(Thread.currentThread().name).append("] ")
            append(message)
            if (throwable != null) {
                append('\n')
                append(Log.getStackTraceString(throwable))
            }
            append('\n')
        }
        when (level) {
            "D" -> Log.d("AstraNG", "$tag: $message")
            "W" -> Log.w("AstraNG", "$tag: $message")
            "E" -> Log.e("AstraNG", "$tag: $message", throwable)
            else -> Log.i("AstraNG", "$tag: $message")
        }
        val file = currentFile ?: return
        synchronized(lock) {
            runCatching {
                FileOutputStream(file, true).use { out ->
                    out.write(line.toByteArray(StandardCharsets.UTF_8))
                    out.flush()
                }
            }.onFailure { Log.e("AstraNG", "Log write failed", it) }
        }
    }
}
