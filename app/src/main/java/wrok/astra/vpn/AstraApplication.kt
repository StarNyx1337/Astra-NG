package wrok.astra.vpn

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.util.Log
import wrok.astra.vpn.core.AstraController
import wrok.astra.vpn.core.AstraLogger
import wrok.astra.vpn.data.AstraRepository
import java.io.PrintWriter
import java.io.StringWriter

class AstraApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        // 诊断进程只显示纯原生页面，不执行任何可能引发原始崩溃的初始化
        if (isCrashProcess()) return
        installCrashHandler()
        val logFile = AstraLogger.init(this)
        AstraRepository.init(this)
        AstraController.init(this)
        createNotificationChannel()
        AstraLogger.i("App", "started v${BuildConfig.VERSION_NAME} log=${logFile?.absolutePath}")
        AstraLogger.startHeartbeat {
            val s = AstraController.state.value
            "status=${s.status} profile=${s.profileName ?: "-"} up=${s.uploadBytes} down=${s.downloadBytes}"
        }
    }

    private fun isCrashProcess(): Boolean = runCatching {
        val name = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Application.getProcessName()
        } else {
            val bytes = java.io.FileInputStream("/proc/self/cmdline").use { it.readBytes() }
            String(bytes, Charsets.UTF_8).substringBefore('\u0000')
        }
        name.endsWith(":crash")
    }.getOrDefault(false)

    /**
     * 全局异常兜底：写入 logcat 并启动独立进程的诊断页，
     * 避免任何初始化异常导致点击图标后无声闪退。
     */
    private fun installCrashHandler() {
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val sw = StringWriter()
            throwable.printStackTrace(PrintWriter(sw))
            val report = buildString {
                append("Device: ").append(Build.MANUFACTURER).append(' ')
                append(Build.MODEL).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
                append("Thread: ").append(thread.name).append('\n')
                append(sw.toString())
            }
            Log.e("AstraNG", "Fatal crash: $report")
            runCatching { AstraLogger.e("Crash", "Fatal crash on ${thread.name}", throwable) }
            runCatching {
                startActivity(
                    Intent(this, CrashActivity::class.java)
                        .putExtra("crash", report)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
                )
            }
            Process.killProcess(Process.myPid())
            kotlin.system.exitProcess(10)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.notification_title)
                setShowBadge(false)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_ID = "wrok_astra_vpn_channel"
        const val NOTIFICATION_ID = 2026
    }
}
