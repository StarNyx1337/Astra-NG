# 内置原生核心 libv2ray.so

AstraNG 已内置可用的 V2Ray / Xray 核心，无需手动集成，安装后即可建立 TUN 隧道并连接节点。

## 1. 文件组成

| 路径 | 说明 |
| --- | --- |
| `app/src/main/jniLibs/arm64-v8a/libv2ray.so` | Xray-core 26.12.22 + TUN 栈 + gomobile JNI（64 位设备） |
| `app/src/main/jniLibs/armeabi-v7a/libv2ray.so` | 同上（32 位设备） |
| `app/src/main/java/libv2ray/*.java` | gomobile 生成的 `Libv2ray`、`CoreController`、`CoreCallbackHandler`、`ProcessFinder` 绑定 |
| `app/src/main/java/go/*.java` | gomobile 运行时（`Seq`、`Universe`、`error`），`Seq` 中加载库名改为 `System.loadLibrary("v2ray")` |
| `app/src/main/assets/geoip.dat` | GeoIP 规则库（`geoip:cn`、`geoip:private` 等） |
| `app/src/main/assets/geosite.dat` | GeoSite 规则库（`geosite:cn`、`geosite:category-ads-all` 等） |

以上二进制与规则数据来自 [2dust/AndroidLibXrayLite](https://github.com/2dust/AndroidLibXrayLite) v26.12.22（`libv2ray.aar`），其底层为 [XTLS/Xray-core](https://github.com/XTLS/Xray-core)（MPL-2.0），AndroidLibXrayLite 本身以 GPL-3.0 发布。

## 2. 启动流程

1. `AstraApplication` → `AstraController.init` → `V2RayBridge.isCoreAvailable()`：加载 `libv2ray.so` 并调用 `Libv2ray.checkVersionX()` 验证核心可用。
2. `V2RayBridge.init(context)`：后台线程把 `geoip.dat` / `geosite.dat` 从 APK assets 拷贝到 `files/core-assets/`，再调用
   `Seq.setContext(app)` 与 `Libv2ray.initCoreEnv(assetsDir, "astra-ng-xudp-key")`。
3. 用户点击连接 → `AstraVpnService` 用 `VpnService.Builder` 建立 TUN，拿到 `ParcelFileDescriptor` 后交给 `AstraController.onCoreStarted(fd)`。
4. `V2RayBridge.start(config, fd)`：创建 `CoreController` 并调用 `startLoop(configJson, fd)`。Go 侧把 `fd` 写入环境变量 `xray.tun.fd`，Xray 的 `protocol: "tun"` 入站直接接管该 TUN。
5. 断开连接 → `V2RayBridge.stop()` → `CoreController.stopLoop()`。
6. 流量统计：配置中开启 `policy.system.statsOutboundUplink / statsOutboundDownlink`，每 2 秒读取 `CoreController.queryAllOutboundTrafficStats()`，解析 `proxy,uplink,N;proxy,downlink,M;` 得到实时速率/累计值。

## 3. 配置格式

`ConfigBuilder.build(profile, settings)` 生成新版 Xray（26.x）配置：

- **入站**：`protocol: "tun"`（`settings.name = xray0`、`settings.MTU = tunMtu`，并带 `sniffing`）；本地 `socks`（默认 10808）与 `http`（默认 10809）入站，均带 `sniffing.destOverride = [http, tls]`。
- **出站**：新版扁平 `settings`（`address` / `port` / `id` 等直接放在 `settings` 下，不再使用 `vnext` / `servers` 嵌套），支持 VLESS（含 Reality、XTLS Vision flow）、VMess、Trojan、Shadowsocks、SOCKS、HTTP；`direct`（freedom + `domainStrategy: UseIP`）与 `block`（blackhole）固定存在。
- **路由**：`geosite:category-ads-all → block`、`geoip:private → direct`、`geosite:cn` / `geoip:cn → direct` 以及用户自定义规则（`direct:` / `block:` / `proxy:` 前缀）。
- **DNS**：`servers` + 可选 `queryStrategy`（`UseIP` / `UseIPv4v6Only`）。

已使用官方 `Xray 26.12.22` Linux 版对六种协议生成结果执行 `xray run -test`，全部返回 `Configuration OK`。

## 4. 许可证注意

- Xray-core：MPL-2.0
- AndroidLibXrayLite 及其 `libv2ray.so` 封装：GPL-3.0
- 规则数据：对应上游数据仓库许可

将 GPL-3.0 产物与 AstraNG 一起分发时，包含这些组件的整体 APK 需按 GPL-3.0 提供对应源码；AstraNG 自身编写的 Kotlin/Java 代码仍可按 MIT + NoClaude 获取。详见仓库根目录 `NOTICE`。
