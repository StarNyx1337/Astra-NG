package com.astrang.app.core

/**
 * V2Ray 原生核心 JNI 接口。
 *
 * 将 v2ray-core（Go）编译出的 libv2ray.so 打入 APK 后，以下符号由原生层实现。
 * 若未集成核心，[isCoreAvailable] 返回 false，应用会在界面中给出清晰提示。
 * 集成方式见 docs/V2RAY_CORE.md。
 */
object V2RayBridge {

    private var initialized = false
    @Volatile
    private var available = false

    @Synchronized
    fun isCoreAvailable(): Boolean {
        if (!initialized) {
            initialized = true
            available = runCatching { System.loadLibrary("v2ray") }.isSuccess
        }
        return available
    }

    /** 启动核心：jsonConfig 为 v2ray-core 配置，fd 为 TUN 文件描述符 */
    @JvmStatic
    external fun startV2Ray(jsonConfig: String, fd: Int, sockPath: String?)

    /** 停止核心并释放 TUN */
    @JvmStatic
    external fun stopV2Ray()

    /** 返回 [上行字节数, 下行字节数] */
    @JvmStatic
    external fun queryStats(tag: String): LongArray
}
