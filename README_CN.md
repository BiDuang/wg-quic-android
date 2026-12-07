# wg-quic Android

[English](README.md) | 简体中文

面向 [`wg-quic`](https://github.com/RC-CHN/wg-quic) 的原生 Android 客户端。基于 Android `VpnService`（免 Root）与 Go CGO/JNI 原生桥接层，直接复用上游完整的 `wg-quic` 用户态数据面（WireGuard + QUIC DATAGRAM + 自适应 FEC + Salamander 混淆）。

## 功能特性

- **完整 `wg-quic` 协议支持**：支持所有 `# wg-quic:` 传输指令（`congestion`、`fec`、`fec-data-shards`、`fec-interleave`、`obfs`、每节点 `peer.fec-latency`）。
- **现代 Material 3 界面与交互**：
  - Jetpack Compose + Material 3，Edge-to-Edge 全面屏适配。
  - **自适应明暗主题**：支持「跟随系统 / 浅色 / 深色」以及 Android 12+ **Material You 动态取色**。
  - **完整国际化 (i18n)**：原生支持 **简体中文 / English**，可在应用设置内即时切换或跟随系统语言。
- **完善的配置管理**：
  - 多隧道管理、新建/编辑/复制/删除、表单模式与原文 `.conf` 双向切换编辑。
  - 支持导入 `.conf` 文件、剪贴板导入、**离线二维码扫描（CameraX + ZXing）** 与二维码分享。
  - 内置 WireGuard 私钥 / 预共享密钥生成与公钥自动派生。
  - 本地配置采用 **Android Keystore AES-256-GCM** 加密存储，并禁用云端自动备份。
- **移动端网络体验优化**：
  - **分应用代理（Split Tunneling）**：全部应用 / 排除所选 / 仅代理所选（客户端自身始终绕过 VPN，杜绝路由回环）。
  - **DDNS 与切网自愈**：通过物理底层网络解析域名 Endpoint，支持 60s 定期刷新及 Wi-Fi / 5G 切换自动重连。
  - **系统集成**：实时速率前台通知、下拉快捷开关磁贴（Quick Settings Tile）、Always-on VPN、可选开机自启。
- **实时遥测与排障**：
  - 实时展示收发流量与速率、QUIC Smoothed/Min RTT、FEC 恢复包数、估计丢包率、拥塞窗口与活跃会话。
  - 内置日志查看器（支持关键词搜索、级别筛选、复制与分享）。

## 目录结构

```text
wg-quic-android/
├── third_party/wg-quic/        # 上游 wg-quic Git Submodule
├── native-bridge/              # Go CGO/JNI 桥接层 (TUN FD 适配、控制面、日志)
├── scripts/
│   ├── build-native.ps1        # Windows 编译 libwgquic.so
│   ├── build-native.sh         # Linux/macOS/CI 编译 libwgquic.so
│   └── build-apk.ps1           # Windows 一键编译原生库 + APK
├── .github/workflows/          # GitHub Actions 自动编译 APK
└── app/                        # Kotlin + Jetpack Compose Android 工程
```

## 本地编译与调试（Android Studio + Go）

### 1. 环境准备

1. **安装 Go 1.25+**：
   ```powershell
   winget install GoLang.Go
   ```
2. **安装 Android Studio**：
   - 打开 **SDK Manager → SDK Tools**，勾选安装：
     - **Android SDK Platform 35**
     - **NDK (Side by side)**（推荐 27.x）
     - **Android SDK Command-line Tools**

### 2. 初始化子模块并编译原生库 `libwgquic.so`

```powershell
git submodule update --init --recursive
.\scripts\build-native.ps1
```

> 若只想针对主流 64 位真机快速编译：
> ```powershell
> .\scripts\build-native.ps1 -Abis @("arm64-v8a")
> ```

脚本会自动把 `native-bridge/` 临时挂载进 `third_party/wg-quic/cmd/wg-quic-android-jni` 编译出支持 Android 15 16KB 页对齐的 `libwgquic.so`，输出到 `app/src/main/jniLibs/<abi>/libwgquic.so`，并在结束后自动清理临时目录。

### 3. 用 Android Studio 调试或命令行打包 APK

- **Android Studio**：直接 `Open` 本仓库根目录，等待 Gradle Sync 完成，连接手机即可点击 **Run / Debug**（可在 Logcat 筛选 `wg-quic-go` 和 `WgQuicVpnService` 查看实时日志）。
- **命令行一键出包**：
  ```powershell
  .\scripts\build-apk.ps1
  ```

## 连接家里网关示例配置

假设家里网关（OpenWrt / OPNsense / Linux）已运行 `wg-quic` 服务端，内网网段为 `192.168.1.0/24`，隧道地址为 `10.203.0.1/32`：

```ini
[Interface]
PrivateKey = <手机端私钥>
Address = 10.203.0.2/32
DNS = 192.168.1.1
MTU = 1280

[Peer]
# wg-quic: peer.fec-latency = balanced
PublicKey = <家里网关公钥>
Endpoint = home.example.com:51820
AllowedIPs = 192.168.1.0/24, 10.203.0.1/32
PersistentKeepalive = 25
```

- 仅访问家里网关及内网设备：`AllowedIPs = 192.168.1.0/24, 10.203.0.1/32`
- 全局流量走家里网关：`AllowedIPs = 0.0.0.0/0, ::/0`（家里网关需开启转发与 NAT）

## 许可证

遵循仓库根目录 `LICENSE` 文件。
