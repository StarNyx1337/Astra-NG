# AstraNG

一款面向 Android 的代理客户端：以 **V2rayNG** 的节点/配置体系为基础，采用 **KernelSU 风格的深色 Material 3 卡片式界面**重新设计。

- 应用名：**AstraNG**
- 包名：`wrok.astra.vpn`
- 协议：**MIT + NoClaude**（见 [LICENSE](LICENSE)）
- 最低 SDK：`minSdk 21`（Android 5.0）

## 界面与功能

界面按 **KernelSU Manager（Material 3 Expressive）** 重做：

- 每个页面使用 `LargeTopAppBar` 大标题折叠顶栏，内容区 16dp 边距、13dp 间距；
- `SegmentedColumn` 风格分段卡片（16dp 圆角、2dp 间隙、`surfaceBright` 容器）承载设置项与信息项；
- 首页状态卡根据连接状态切换 `primaryContainer` / `errorContainer` 容器色，右侧带 `StatusTag` 胶囊；
- 底部导航使用「填充 / 描边」成对图标 + `secondaryContainer` 选中指示器；
- 配色为 Material You TonalSpot：深色 `#111318` 中性底、深灰卡片 `#37393E`，支持浅色、跟随系统与 Android 12+ 动态取色。

| 标签页 | 功能 |
| --- | --- |
| 概览 | 电源按钮连接/断开、上传/下载/时长统计、扫码订阅与 TUN 设置快捷入口、核心状态只读总览 |
| 节点 | 导入 `vmess://`、`vless://`、`trojan://`、`ss://`、`socks://`、`http(s)://` 链接，搜索、选择、删除 |
| 订阅 | 顶部「扫码订阅 / 手动添加」、兼容 V2rayNG 与 Clash 订阅、拉取并解析节点、按订阅分组管理、文本批量导入 |
| 设置 | 完整的 TUN 隧道与路由设置、外观、开机自启、配置备份与恢复、运行日志、开源协议说明 |

顶栏常驻扫码按钮，任意页面可一键扫描订阅二维码。

## TUN 设置（设置页）

所有 TUN 参数均保存在 `ProxySettings` 并实际作用于 `AstraVpnService` 的 `VpnService.Builder` 与 `ConfigBuilder` 生成的 V2Ray JSON：

| 分组 | 项目 |
| --- | --- |
| TUN 隧道 | 启用 TUN 透明代理、MTU、IPv4 地址与前缀、IPv6 开关/地址/前缀、DNS 服务器、DNS 查询策略（默认 / UseIP / UseIPv4v6Only）、本地 SOCKS 与 HTTP 端口 |
| 路由与分流 | 路由模式（全局代理 / 绕过局域网 / 绕过中国大陆 / 绕过两者）、广告拦截、流量探测 Sniffer 与嗅探协议（HTTP / TLS）、TCP MPTCP、自定义路由规则（direct/block/proxy）、核心日志级别 |
| 分应用代理 | 总开关、白名单（仅代理所选）/ 黑名单（绕过所选）、已安装应用多选与搜索 |
| 通用 | 开机自动连接、配置备份与恢复、运行日志 |

其他能力：前台服务通知、Android 7.0+ 快速设置磁贴、开机自启广播 receiver、`VpnService` TUN 隧道与 per-app 白名单/绕过。

## 构建

需要 JDK 17 + Android SDK 35（Android Studio Ladybug 或更高）：

```bash
./gradlew :app:assembleDebug
```

## 关于 `minSdk`

先以 `minSdk 8`（Android 2.2）完成过一次完整 APK 编译验证（通过 MultiDex 与 `tools:overrideLibrary` 适配），随后按最终要求将 `minSdk` 调整为 **21**（Android 5.0），与 V2Ray 原生核心及 Jetpack Compose 的最低运行要求一致。

## 订阅格式兼容

`SubscriptionParser` 自动识别两种主流订阅格式，支持原文与 Base64（含 URL-safe）编码：

- **V2rayNG**：Base64 编码或明文的 `vmess://`、`vless://`、`trojan://`、`ss://`、`socks://`、`http(s)://` 分享链接列表；
- **Clash / Clash.Meta**：YAML 中的 `proxies` 列表（块风格与 `{...}` 行内风格），支持 `vmess`、`vless`（含 `reality-opts` / `flow`）、`trojan`、`ss` / `shadowsocks`、`socks5`、`http`，以及 `ws-opts`、`path`、`servername`、`sni` 等传输参数，转换为本应用的标准分享链接后由 `ConfigBuilder` 生成 v2ray-core 配置。

添加订阅地址、扫码识别订阅链接、粘贴导入内容均走同一解析器。

## 二维码扫码添加订阅

顶栏扫码按钮、首页「扫码订阅」与订阅页顶部「扫码订阅」共用同一入口，使用 `android.hardware.Camera` + ZXing Core 本地识别二维码，不上传任何数据：

- 二维码内容为 `http(s)://` 订阅地址：自动创建订阅（去重）、立即拉取节点并通过 Snackbar 反馈结果；
- 二维码内容为 `vmess://`、`vless://`、`trojan://`、`ss://` 等分享链接：自动导入为节点；
- 区分订阅地址与 HTTP 代理分享链接：带 `user:pass@` 和 `#名称` 的才识别为节点，普通订阅 URL 不会再被误存成假节点；
- 需要相机权限（Android 6.0+ 运行时申请），无相机设备不影响其他功能（`android:required="false"`）。

## 实时日志生成器

`AstraLogger` 在应用启动时创建日志文件并实时追加写入（每条事件立即 flush，另有 5 秒心跳）：

- 目录：`/sdcard/Android/data/wrok.astra.vpn/files/logs/`（即 `Android/data/<applicationId>/files/logs/`）
- 文件名：`yyyyMMdd_HHmmss.log`（启动时间戳，即 `%time%.log`）
- 记录内容：启动信息、节点/订阅变更、连接与 VPN 服务状态、扫码结果、崩溃堆栈与周期心跳
- 设置页「运行日志」可查看路径并写入一条测试日志

> 你这次写的是 `work.astra.vpn`，而当前应用包名按此前要求是 `wrok.astra.vpn`，因此实际目录为 `Android/data/wrok.astra.vpn/files/logs/`。若需要统一为 `work.astra.vpn`，修改 `applicationId` 与源码包名即可。

## 启动稳定性

- `MainActivity` 直接作为 LAUNCHER 入口，移除了额外的中转 Activity 与 `values-v21` 主题分叉。
- `AstraApplication` 注册全局未捕获异常处理器：任何初始化异常都会写入 logcat，并在独立进程 `:crash` 中显示堆栈诊断页，不会静默闪退。
- `AstraTileService` 移除了监听回调中的自触发循环调用。
- Compose 顶栏使用独立的纯 PNG 资源 `drawable-nodpi/ic_astrang_mark.png`，不再加载 `mipmap-anydpi-v26/ic_launcher.xml`：修复 Android 8.x（API 26/27）上 `painterResource` 解析自适应图标 XML 抛出 `IllegalArgumentException: Only VectorDrawables and rasterized asset types are supported` 导致的启动崩溃。通知小图标同时改为多密度 PNG，规避部分厂商 ROM 对 vector small icon 的兼容问题。
- `AstraCard` 内容容器由 `Box` 改为 `Column`：修复设置页与订阅页多个设置行叠在同一坐标导致的文字重叠。

## 内置原生核心 libv2ray.so

APK 已内置真实核心，无需额外集成即可连接：

- `app/src/main/jniLibs/arm64-v8a/libv2ray.so` 与 `app/src/main/jniLibs/armeabi-v7a/libv2ray.so`：由 [AndroidLibXrayLite](https://github.com/2dust/AndroidLibXrayLite)（Xray-core 26.12.22 + TUN 栈 + gomobile 绑定）构建的原生库，文件名为 `libv2ray.so`；
- `app/src/main/java/libv2ray/*.java`、`app/src/main/java/go/*.java`：gomobile 生成的 Java 绑定，`go/Seq.java` 中加载库名已改为 `System.loadLibrary("v2ray")`；
- `app/src/main/assets/geoip.dat`、`geosite.dat`：分流与广告拦截规则数据，首次启动拷贝到 `files/core-assets/` 并交给 `Libv2ray.initCoreEnv`；
- `wrok.astra.vpn.core.V2RayBridge` 负责 `Seq.setContext` → `initCoreEnv` → `newCoreController` → `startLoop(config, tunFd)` / `stopLoop`，并通过 `queryAllOutboundTrafficStats` 读取 `proxy` 出站的上/下行流量；
- `ConfigBuilder` 输出新版 Xray 扁平出站格式与 `protocol: "tun"` 入站（TUN fd 由 `startLoop` 注入 `xray.tun.fd`），已用官方 Xray 26.12.22 二进制对 VLESS / VMess / Trojan / Shadowsocks / SOCKS / HTTP 六种配置逐一 `-test` 校验通过。

细节见 [docs/V2RAY_CORE.md](docs/V2RAY_CORE.md)。

## 应用图标

使用提供的 AstraNG 星轨图标原图（`docs/astrang-icon.png`），已生成各密度启动器图标 `app/src/main/res/mipmap-*/ic_launcher.png`、`ic_launcher_round.png` 及自适应图标前景 `drawable-xxxhdpi/ic_launcher_foreground.png`。

## 许可与合规提示

本项目自身代码使用 **MIT + NoClaude**（`MIT AND LicenseRef-NoClaude`）：在 MIT 条款基础上禁止 Anthropic / Claude 系列工具使用与训练本代码。

APK 内置的 `libv2ray.so` 来自 **AndroidLibXrayLite（GPL-3.0）**，其底层 Xray-core 为 MPL-2.0；`geoip.dat` / `geosite.dat` 为上游规则数据。因此**分发包含这些组件的 APK 时需遵守 GPL-3.0**（提供对应源码与许可声明），详见 [NOTICE](NOTICE) 与 [docs/V2RAY_CORE.md](docs/V2RAY_CORE.md)。
