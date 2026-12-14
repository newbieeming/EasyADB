# Changelog

All notable changes to this project will be documented in this file.

## [2.0.3] - 2026-12-14

### Added
- **应用管理增强**：新增提取安装包（APK）功能，以及应用权限列表解析展示与单条授权（`pm grant`）/ 取消授权（`pm revoke`）操作。
- **系统托盘黑白图标开关与角标升级**：
  - 在「设置 → 窗口与行为」新增「托盘图标黑白显示」开关（默认开启），支持黑白剪影与原版彩色图标实时切换。
  - 托盘数字角标改为「图标 + 右侧数字」并排样式；macOS 通过 `BaseMultiResolutionImage` 自适应变宽渲染以保持 Retina 清晰度与比例，Windows/Linux 保持正方形适配。
  - 新增 Windows 任务栏注册表 `SystemUsesLightTheme` 检测，独立适配任务栏深浅色模式。
- **托盘卡片增强**：托盘快捷卡片补充设备内存容量信息展示，并支持详情面板垂直滚动条（文件详情与 APK 详情同步补充）。

### Changed
- **托盘交互逻辑调整与失焦自动隐藏**：改为左键单击弹出托盘快捷卡片（再次左键可收起）、右键唤起主窗口；弹出时主动激活卡片窗口并监听失焦、切后台事件，点击桌面或其他窗口空白区域可自动隐藏。
- **国际化资源整理**：优化托盘快捷按钮文案并排序清理中英文冗余字符串键。

### Fixed
- 修复 `ddmlib:31.3.1` 在 JDK 21 下因缺少 `colorProfiles/*.icc` 资源导致截图抛出 `NullPointerException` 的问题（兼容转换 `RawImage` 为 `BufferedImage`）。
- 为应用更新检查增加 GitHub Releases 网页端无限流兜底通道，规避 API 限流导致检查失败。

---

## [2.0.2] - 2026-12-13

### Added
- **系统托盘设备数量角标**：支持在托盘图标右上角实时显示当前已连接的 ADB 设备数量（可在“设置 → 窗口与托盘”中开启或关闭）。
- **Material Design 3 托盘右键快捷卡片**：
  - 采用透明圆角 `DialogWindow` 实现横向双栏卡片，自动跟随系统深浅色模式并紧贴任务栏/状态栏安全区展示。
  - 顶栏支持 ADB 服务状态展示、多设备下拉切换、刷新设备、打开主界面与退出（纯图标按钮均配备 Tooltip 悬浮提示）。
  - 左栏展示当前设备型号、序列号、Android/API、电量、屏幕分辨率/DPI、IP 与内部存储，支持一键拉起系统终端进入设备 `adb shell`、启动/停止 Scrcpy 投屏及快速截图。
  - 右栏支持直达主页概览、应用管理、文件管理、调试工作区与系统设置。

### Fixed
- 修复 Release 模式启用 ProGuard 后 `com.google.zxing.qrcode.decoder.ErrorCorrectionLevel` 等枚举被裁剪导致无线扫码配对崩溃的问题。
- 修复 `settings.gradle.kts` / `build.gradle.kts` 残留失效 `maven.pkg.jetbrains.space` 仓库的问题，并在 CI 构建步骤新增重试机制以防止 Maven Central 429 限流。

---

## [2.0.1] - 2026-12-13

### Added
- **应用自动更新（基于 GitHub Releases）**：
  - 新增 `AppUpdater` 更新引擎，支持 SemVer 版本比对、GitHub API 限流/瞬时故障容错、自动识别运行形态（Windows 便携版 / MSI、macOS DMG / 便携版、Linux DEB / 便携版）并匹配对应架构安装包。
  - 支持流式断点清理下载、字节长度与 SHA-256 校验（自动读取 `asset.digest` 或 Release `checksums.txt`）、Windows 便携版原子替换自更新重启及安装包拉起。
  - 新增 Material Design 3 更新弹窗（支持版本对比、Release Notes 滚动查看、下载进度条、跳过此版本与直达 GitHub），并在设置页“关于”与启动后台静默检查中集成。
- **CI 自动发版流水线**：`.github/workflows/ci.yml` 新增 Tag 触发的 `release` Job，自动汇总全平台产物、生成 `checksums.txt`、从 `CHANGELOG.md` 提取对应版本说明并发布 GitHub Release。

### Fixed
- 修复 ProGuard 混淆可能裁剪 `GitHubRelease` / `GitHubAsset` 反序列化字段的问题，并在开发环境运行参数中同步注入 `-Dbuild_version`。

---

## [2.0.0] - 2026-12-13

### Added
- **调试工作区（Debug Workspace）**：重构原“快捷”页面为“调试”工作区，整合 **快捷指令**、**Logcat** 与 **投屏（Scrcpy）** 三大标签页，并支持在设置中配置默认打开页面。
- **AS 风格 Logcat 与录制联动**：
  - 支持 `package:` / `package~:` / `tag:` / `tag~:` / `level:` / `pid:` / `is:crash`、`-` 排除及正则匹配过滤，提供输入自动补全提示。
  - 新增日志区顶部搜索栏（`Ctrl+F` 或按钮呼出），支持大小写敏感、全词匹配、正则表达式及上下跳转定位。
  - 新增独立抓日志、独立录屏、**录屏时同时抓日志** 以及快捷截图按钮，支持后台持续录制与页面切换生命周期管理。
- **Scrcpy 投屏增强与本地目录配置**：完善分辨率、码率、帧率、旋转方向、息屏控制、保持唤醒、显示触摸与编解码配置；支持“投屏中”设备状态展示，并支持在设置中手动选择本地已安装的 Scrcpy/ADB 目录。
- **无线 ADB 配对与局域网扫描**：在设备列表新增无线连接入口，支持 Android 11+ 二维码扫码配对、配对码配对、IP 直连及局域网扫描发现；断开当前设备时自动切换至其余已连接设备。
- **应用内工具链安装**：支持一键下载并自动解压安装 ADB（`platform-tools`）与 Scrcpy 至 `.easyAdb/tools/`，并在下载失败时自动清理残留。
- **跨平台系统托盘与关闭确认弹窗**：新增系统托盘常驻图标与右键菜单，点击窗口关闭按钮时弹出 Material 3 确认弹窗（最小化到托盘 / 退出应用）。
- **免安装便携包构建**：新增各平台 `packageReleasePortable` Gradle 任务，支持生成经 ProGuard 优化后的免安装 ZIP 便携包。

### Changed
- **全站 Material Design 3 规范统一**：优化所有页面的视觉层级、间距分组、滚轮/滚动条（`VerticalScrollbar`）与 Tooltip 提示；设置页改为单栏结构，启动动画时长改为滑块调节。
- **主页布局与设备控制重设计**：将通知使用权设置、无障碍设置迁移至主页快捷操作，将指针位置与点按操作反馈迁移至右侧控制面板，并按 Material 3 重新设计方向盘与高度对齐。
- **文件管理与 APK 安装完善**：增强文件浏览、批量操作与拖拽上传/安装 APK 选项体验，为 ADB 连接状态增加颜色指示。
- **核心依赖升级**：升级 Kotlin 至 `2.4.20`、Compose Multiplatform 至 `1.13.0`、Material 3 至 `1.13.0`、Navigation3 至 `1.1.1`。

### Fixed
- 修复 Release ProGuard 打包警告与打包失败问题。
- 修复工具解压安装多出一层冗余目录的问题，统一直接解压至 `tools/` 下对应目录。
- 修复系统托盘菜单字符编码与右键定位偏移问题。
- 修复文件管理与 ADB 操作部分异常情况。

---

## [1.0.x] - 历史版本里程碑

### Highlights
- **桌面窗口与关闭体验**：支持配置窗口关闭行为、最小化快捷键以及跨平台关闭快捷键适配。
- **核心基础能力**：完成设备概览、应用管理与进程列表、文件管理、自定义快捷操作与基础设置页，支持 Windows / macOS / Linux 打包发布。
