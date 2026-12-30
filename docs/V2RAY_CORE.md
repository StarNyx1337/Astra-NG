# 集成 V2Ray 原生核心

AstraNG 只声明 JNI 契约，不随仓库分发任何预编译的 `libv2ray.so` / `libv2ray.aar`。

## 1. JNI 契约

类：`com.astrang.app.core.V2RayBridge`

```c
JNIEXPORT void JNICALL
Java_com_astrang_app_core_V2RayBridge_startV2Ray(JNIEnv *env, jclass clazz,
    jstring jsonConfig, jint fd, jstring sockPath);

JNIEXPORT void JNICALL
Java_com_astrang_app_core_V2RayBridge_stopV2Ray(JNIEnv *env, jclass clazz);

JNIEXPORT jlongArray JNICALL
Java_com_astrang_app_core_V2RayBridge_queryStats(JNIEnv *env, jclass clazz, jstring tag);
```

- `startV2Ray` 在独立线程中启动 v2ray-core，并将 Android `VpnService.Builder.establish()` 返回的 TUN 文件描述符 `fd` 接入 tun2socks / gVisor 栈；该 fd 的所有权会转移给 native 层。
- `stopV2Ray` 关闭核心实例并释放 TUN。
- `queryStats` 返回 `[uplinkBytes, downlinkBytes]` 累计值，对应配置中的 `policy.system.statsInboundUplink / statsInboundDownlink` 与 `inboundTag = "tun-in"`。

## 2. 获取核心

方式 A：从 [2dust/v2rayNG](https://github.com/2dust/v2rayNG) 的 Release 获取 `libv2ray.aar`，放入 `app/libs/`，并取消 `app/build.gradle.kts` 中 `implementation(files("libs/libv2ray.aar"))` 的注释；必要时调整 JNI 函数名或增加适配层（V2rayNG 的 JNI 包名不同）。

方式 B：使用 [v2ray-core](https://github.com/v2fly/v2ray-core)（MPL-2.0）配合 Go `mobile`/`gomobile` 或 cgo 自行编译 `libv2ray.so`，按上述签名导出 JNI 符号并放入 `app/src/main/jniLibs/{armeabi-v7a,arm64-v8a,x86,x86_64}/`。

## 3. 许可证注意

- v2ray-core：MPL-2.0
- v2rayNG 的 libv2ray 封装：GPL-3.0

将 GPL-3.0 产物与本应用一起分发时，整体作品需按 GPL-3.0 授权并开放对应源码；这与本项目自身的 MIT + NoClaude 条款存在冲突，请在上架或发布前完成合规评估。
