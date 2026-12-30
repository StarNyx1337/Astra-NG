package wrok.astra.vpn.core

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.ParcelFileDescriptor
import wrok.astra.vpn.data.AstraRepository
import wrok.astra.vpn.data.ConfigBuilder
import wrok.astra.vpn.data.ProxyProfile
import wrok.astra.vpn.data.ProxySettings
import wrok.astra.vpn.service.AstraVpnService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

object AstraController {

    enum class Status { DISCONNECTED, CONNECTING, CONNECTED, ERROR }

    data class State(
        val status: Status = Status.DISCONNECTED,
        val profileName: String? = null,
        val uptimeMillis: Long = 0L,
        val uploadBytes: Long = 0L,
        val downloadBytes: Long = 0L,
        val message: String? = null,
        val coreAvailable: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var appContext: Context
    private var statsJob: Job? = null
    private var startedAt = 0L
    private var currentProfile: ProxyProfile? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        val available = V2RayBridge.isCoreAvailable()
        if (available) V2RayBridge.init(appContext)
        _state.value = _state.value.copy(coreAvailable = available)
        AstraLogger.i("Core", "init coreAvailable=$available")
    }

    fun onSettingsChanged(settings: ProxySettings) {
        // 保留当前连接状态，下一次连接使用新配置
        _state.value = _state.value.copy()
    }

    fun selectedProfile(): ProxyProfile? {
        val repo = AstraRepository.get()
        val settings = repo.loadSettings()
        val profiles = repo.loadProfiles()
        return profiles.firstOrNull { it.id == settings.selectedProfileId }
            ?: profiles.firstOrNull()
    }

    fun selectProfile(id: String) {
        val repo = AstraRepository.get()
        repo.saveSettings(repo.loadSettings().copy(selectedProfileId = id))
    }

    fun connect(context: Context) {
        val repo = AstraRepository.get()
        val profile = selectedProfile()
        if (profile == null) {
            reportError("请先导入或添加一个代理节点")
            return
        }
        if (!V2RayBridge.isCoreAvailable()) {
            reportError("原生核心 libv2ray.so 加载失败（当前设备 ABI 不支持或安装包损坏）")
            return
        }
        AstraLogger.i("Core", "connect profile=${profile.name} type=${profile.type}")
        currentProfile = profile
        _state.value = _state.value.copy(
            status = Status.CONNECTING,
            profileName = profile.name,
            message = null,
        )
        val intent = Intent(context, AstraVpnService::class.java).apply {
            action = AstraVpnService.ACTION_CONNECT
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }

    fun disconnect(context: Context) {
        AstraLogger.i("Core", "disconnect requested")
        val intent = Intent(context, AstraVpnService::class.java).apply {
            action = AstraVpnService.ACTION_DISCONNECT
        }
        context.startService(intent)
        onCoreStopped()
    }

    /** 由 AstraVpnService 在建立 TUN 后调用 */
    fun onCoreStarted(fd: ParcelFileDescriptor) {
        val profile = currentProfile ?: selectedProfile()
        val settings = AstraRepository.get().loadSettings()
        if (profile == null) {
            reportError("没有可用的节点")
            return
        }
        val config = ConfigBuilder.build(profile, settings)
        val rawFd = runCatching { fd.detachFd() }.getOrElse { return reportError(it.message ?: "无法获取 TUN 文件描述符") }
        try {
            fd.close()
        } catch (_: Exception) {
            // ignore
        }
        scope.launch(Dispatchers.IO) {
            val ok = runCatching { V2RayBridge.start(config, rawFd) }
                .getOrElse {
                    reportError("启动核心失败：${it.message ?: "未知错误"}")
                    return@launch
                }
            if (ok) {
                AstraLogger.i("Core", "core started profile=${profile.name} version=${V2RayBridge.version()}")
                startedAt = System.currentTimeMillis()
                _state.value = _state.value.copy(
                    status = Status.CONNECTED,
                    profileName = profile.name,
                    message = null,
                )
                startStatsLoop()
            } else {
                reportError("启动核心失败：请查看运行日志")
            }
        }
    }

    fun onCoreStopped() {
        AstraLogger.i("Core", "core stopped")
        statsJob?.cancel()
        statsJob = null
        runCatching { V2RayBridge.stop() }
        startedAt = 0L
        _state.value = _state.value.copy(
            status = Status.DISCONNECTED,
            uptimeMillis = 0L,
            uploadBytes = 0L,
            downloadBytes = 0L,
            message = null,
        )
    }

    fun reportError(message: String) {
        AstraLogger.w("Core", message)
        _state.value = _state.value.copy(status = Status.ERROR, message = message)
    }

    private fun startStatsLoop() {
        statsJob?.cancel()
        statsJob = scope.launch {
            while (isActive) {
                delay(2_000)
                val stats = runCatching { V2RayBridge.queryStats("proxy") }.getOrDefault(longArrayOf(0, 0))
                val up = if (stats.size > 0) stats[0].coerceAtLeast(0) else 0
                val down = if (stats.size > 1) stats[1].coerceAtLeast(0) else 0
                _state.value = _state.value.copy(
                    uptimeMillis = if (startedAt > 0) System.currentTimeMillis() - startedAt else 0,
                    uploadBytes = up,
                    downloadBytes = down,
                )
            }
        }
    }
}
