package wrok.astra.vpn.core

import android.content.Context
import go.Seq
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import java.io.File

/**
 * V2Ray / Xray 原生核心桥接。
 *
 * APK 内置 `libv2ray.so`（由 AndroidLibXrayLite 的 Xray-core + TUN 栈构建而来），
 * 通过 gomobile 生成的 `libv2ray.*` 绑定启动核心：
 * - TUN 文件描述符通过 `startLoop(config, tunFd)` 注入（Go 侧写入 `xray.tun.fd`）；
 * - 规则数据 geoip.dat / geosite.dat 首次启动时从 assets 拷贝到 files/core-assets。
 */
object V2RayBridge {

    private val loadTried = BooleanArray(1)
    @Volatile
    private var loaded = false
    private val envLock = Any()
    @Volatile
    private var envReady = false
    @Volatile
    private var controller: CoreController? = null
    @Volatile
    private var appContext: Context? = null

    fun isCoreAvailable(): Boolean {
        if (!loadTried[0]) {
            loadTried[0] = true
            loaded = runCatching {
                Seq.touch()
                Libv2ray.checkVersionX().isNotEmpty()
            }.getOrElse {
                AstraLogger.e("Core", "libv2ray.so 加载失败", it)
                false
            }
        }
        return loaded
    }

    fun version(): String = runCatching { Libv2ray.checkVersionX() }.getOrDefault("unknown")

    /** 应用启动时调用：记录 Context 并在后台准备核心环境 */
    fun init(context: Context) {
        appContext = context.applicationContext
        if (!isCoreAvailable()) return
        val ctx = appContext ?: return
        Thread({ runCatching { prepareEnv(ctx) }.onFailure { AstraLogger.e("Core", "prepareEnv failed", it) } }, "astra-core-init").start()
    }

    private fun prepareEnv(ctx: Context) {
        synchronized(envLock) {
            if (envReady) return
            Seq.setContext(ctx)
            val assetDir = File(ctx.filesDir, "core-assets")
            if (!assetDir.exists()) assetDir.mkdirs()
            for (name in listOf("geoip.dat", "geosite.dat")) {
                val dst = File(assetDir, name)
                if (!dst.exists() || dst.length() == 0L) {
                    val tmp = File(assetDir, "$name.tmp")
                    ctx.assets.open(name).use { input ->
                        tmp.outputStream().use { output -> input.copyTo(output) }
                    }
                    if (dst.exists()) dst.delete()
                    tmp.renameTo(dst)
                }
            }
            Libv2ray.initCoreEnv(assetDir.absolutePath, "astra-ng-xudp-key")
            envReady = true
            AstraLogger.i("Core", "env ready assets=${assetDir.absolutePath} ${version()}")
        }
    }

    /** 启动核心：config 为 Xray 配置 JSON，fd 为 VpnService 建立的 TUN 描述符 */
    @Synchronized
    fun start(config: String, fd: Int): Boolean {
        if (!isCoreAvailable()) return false
        val ctx = appContext ?: return false
        runCatching { prepareEnv(ctx) }
        return runCatching {
            Seq.setContext(ctx)
            val c = controller ?: Libv2ray.newCoreController(object : CoreCallbackHandler {
                override fun startup(): Long {
                    AstraLogger.i("Core", "callback startup")
                    return 0
                }

                override fun shutdown(): Long {
                    AstraLogger.i("Core", "callback shutdown")
                    return 0
                }

                override fun onEmitStatus(code: Long, msg: String?): Long {
                    AstraLogger.i("Core", "callback status code=$code msg=${msg ?: ""}")
                    return 0
                }
            }).also { controller = it }
            c.startLoop(config, fd)
            true
        }.getOrElse {
            AstraLogger.e("Core", "startLoop failed", it)
            false
        }
    }

    @Synchronized
    fun stop() {
        runCatching { controller?.stopLoop() }.onFailure { AstraLogger.w("Core", "stopLoop failed: ${it.message}") }
    }

    /**
     * 读取并清零指定出站标签的累计流量。
     * Go 侧返回格式：`tag,uplink,123;tag,downlink,456;`
     */
    fun queryStats(tag: String): LongArray {
        val out = longArrayOf(0L, 0L)
        val payload = runCatching { controller?.queryAllOutboundTrafficStats() }.getOrNull() ?: return out
        for (entry in payload.split(';')) {
            val parts = entry.split(',', limit = 3)
            if (parts.size != 3 || parts[0] != tag) continue
            val value = parts[2].toLongOrNull() ?: 0L
            when (parts[1]) {
                "uplink" -> out[0] += value
                "downlink" -> out[1] += value
            }
        }
        return out
    }
}
