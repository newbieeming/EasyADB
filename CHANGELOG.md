# Changelog

All notable changes to this project will be documented in this file.

## [2.0.7] - 2026-12-17

### Added
- **无线调试端口**。主页可查看设备的 TCP/IP 调试状态、开启或切换自定义端口、复制连接地址、发起无线连接，以及一键切回 USB 模式。
- **Windows 安装包**。新增 Inno Setup 安装包，MSI 和 Inno Setup 均支持简体中文、繁体中文和英文。

### Changed
- **主页、应用和设置布局**。主页与应用页支持拖动分栏边界、双击恢复默认比例，并记住调整结果。设置页采用双栏分类导航，统一桌面控件样式及更新状态展示。
- **应用内更新**。启动时检查更新并清理超过 7 天的旧版本安装包。更新窗口可拖动，关闭后下载继续，顶部可查看进度并重新打开窗口。更新安装前校验系统架构及 SHA-256。
- **Windows 安装与包体积**。优化 MSI 安装流程并抑制安装完成后的系统重启提示，压缩随应用分发的 Java 运行时。

### Fixed
- **安装形态识别与覆盖更新**。Windows 和 Linux 便携包增加 `.portable` 标记。Windows 可通过注册表识别 MSI 安装，升级时保留自定义安装目录。便携版目标只读时可转到文件管理器，Linux 便携更新保护同名目录。
- **Windows 任务栏与托盘图标**。适配不同 DPI 下的图标尺寸和清晰度，修复托盘图标变形及数字角标裁切。

---

## [2.0.6] - 2026-12-16

### Added
- **独立主题子模块、六套内置主题与 JSON 自定义主题**：
  - 将桌面端主题体系拆分为独立 `:theme` 子模块（包含主题 Token、内置预设、自定义主题仓库与 `ThemeScreen` UI），主工程通过宿主适配桥接文件选择与多语言资源。
  - 新增「原钛极简」「极地冰雾」「松烟青瓷」三套独立浅 / 深色内置主题（内置主题增至六套）。
  - 支持 JSON 自定义主题的导入、模板导出与删除管理，并补充 `docs/custom-theme.md` 配置说明与单元测试。

### Changed
- **文件列表排版、宽屏快捷操作与字节单位优化**：
  - 优化文件列表行排版与分隔线边距，宽屏状态下支持行内快捷操作展示。
  - 统一中文环境字节单位格式为 `B`，文件详情中小于 1024 字节时直接展示格式化大小，避免重复显示字节数。

---

## [2.0.5] - 2026-12-16

### Added
- **应用更新弹窗重构与自更新缓存复用**：
  - 重构 `AppUpdateDialog` 为跟随主题的更新日志弹窗，支持结构化 Markdown 分节渲染（新增功能 / 优化与变更 / 问题修复等）、预发布标识与发布时间展示。
  - `AppUpdater` 新增本地已下载安装包校验与缓存复用（避免重复下载，支持重新下载与打开所在目录），并支持 macOS 应用（`.dmg` / `.zip`）与 Windows 便携版的原子替换自更新重启；更新退出前自动停止所有 Scrcpy 会话。
- **窗口活跃态联动休眠与 G1 内存归还**：
  - 新增 `LocalWindowActive` 联动窗口前台活跃态：窗口最小化或隐藏到系统托盘时，自动暂停进程轮询（`top`）、APK 元数据扫描及非录日志状态下的 `adb logcat` / `ps` 子进程（录日志时后台仅落盘并延迟缓存，恢复窗口后自动补齐），同时降低 ADB 服务探测频率并在切回前台时即时唤醒。
  - 桌面端 JVM 默认启用 G1 周期并发回收（`-XX:+UseG1GC`、`-XX:MinHeapFreeRatio=15`、`-XX:MaxHeapFreeRatio=35`、`-XX:G1PeriodicGCInterval=60000`），后台静置时自动缩容归还空闲堆内存。

### Changed
- **Logcat、APK 与设备概览性能优化**：
  - Logcat 改为 150ms 限频环形缓冲与惰性补全，暂停或切离时立即清理子进程并维持 2500 行定长；APK 元数据采用分批提交与预分配缓冲；标准截图采用 `DataBufferInt` 直写快路径。
  - 新增 `DeviceOverviewCache` 复用单次并发设备概览拉取，供主页与系统托盘共享，减少重复 ADB Shell 查询。
- **界面布局与图标微调**：
  - 快捷指令页将快捷按钮组置顶双栏排布并增加主题色悬停高光，下方依次分层展示文本输入与自定义 Shell 命令；精简主题页标题栏排版。
  - 更新 macOS 应用图标（`logo_macos.png`），并仅在开发环境（`DevOrUnknown`）动态设置 Dock 图标，避免正式打包版重复覆盖；更新 `README.md` 与深色主题运行预览截图。

---

## [2.0.4] - 2026-12-15

### Added
- **桌面端主题体系与一体化顶栏**：
  - 新增「精密标尺（Precision Ruled）」「曜石灰蓝（Obsidian Blue）」「轨道导视（Transit Indigo）」三套独立浅/深色桌面主题与专属主题设置页（`ThemeScreen`），移除旧版 Material 2 遗留样式。
  - 新增顶栏左上角一键切换顶部 / 左侧导航栏入口（配置归入「设置 → 窗口与行为」），支持 900×600 最小窗口限制以及 Windows 最大化防拖离与双击还原。
- **Scrcpy 自动检测与工具来源切换**：新增 Scrcpy 系统环境自动检测（覆盖 `PATH` 及 Homebrew / Scoop / WinGet / Chocolatey / Linux 常见安装目录）与 `系统环境 / 应用内下载 / 自定义路径` 三态切换。
- **调试工作区本地偏好记忆**：为「快捷指令」输入值（确定性 ID）、Logcat 过滤/等级/自动滚动/录屏同步抓日志/输出目录/查找栏匹配选项（`Cc` / `W` / `.*`），以及 Scrcpy 全部 17 项视频与行为配置增加本地持久化（并在「重置偏好设置」时一并重置）。
- **AppOps 特殊权限识别与开关控制**：支持并发读取 `appops get` 真实状态并直接通过 `appops set` 授权/取消（覆盖 `MANAGE_EXTERNAL_STORAGE`、`SYSTEM_ALERT_WINDOW`、`WRITE_SETTINGS`、`REQUEST_INSTALL_PACKAGES`、`PACKAGE_USAGE_STATS`、`SCHEDULE_EXACT_ALARM` 等特殊权限）。
- **工程规范文档**：新增 `AGENTS.md`，统一 `type: [scope] description` 提交规范与多语言文件校验要求。

### Changed
- **全站视觉与交互打磨**：
  - 按 Apple HIG 比例重制 macOS 应用与 Dock 图标；通过 JNA 适配 macOS Unified 风格顶栏，解决顶部导航栏被原生窗口标题遮挡并实现交通灯同轴对齐。
  - 重构 Logcat 结构化列布局与查找栏聚焦/下拉交互，修复关闭查找栏残留高亮的问题；宽屏下任务面板与详情面板支持互斥展示；主页保留重启按钮风格并支持触摸调试开关回读校验与无线状态同步；文件页快捷目录按目录名精简展示并修复滚动条列对齐。
  - 设置页与主题页去重整合（外观配置收拢至主题页，菜单栏位置归入窗口设置），并将 ADB 与 Scrcpy 环境卡片统一为对称布局。
- **应用管理权限与元数据精简**：
  - 过滤默认授予的普通安装时权限与框架模板权限（如 `ACCESS_NETWORK_STATE`、`FOREGROUND_SERVICE`、`DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` 等），聚焦运行时权限与高敏/特殊权限。
  - 重设计 `AndroidManifest.xml · meta-data` 展示：去除冗赘 `Key:` / `Value:` 前缀，改为卡片化排版与一键复制，新增 `资源引用` 与组件作用域徽章，过滤 Play 分包及 Firebase `ComponentRegistrar` 等内部样板条目。

### Fixed
- **ADB 与 Scrcpy 系统路径检测修复**：调整 ADB 探测优先级为实时环境扫描（`PATH`、`ANDROID_HOME`、`ANDROID_SDK_ROOT` 及各平台包管理器/默认 SDK 目录）优先、缓存路径仅作兜底，兼容迁移旧版 `PREFERENCES_ADB_PATH` 至 `PREFERENCES_ADB_SOURCE` 与自定义路径，并修复空路径/文件名校验及 Windows 非法路径问题；将调试页偏好写入移出 `StateFlow` CAS 更新闭包。
- **托盘与窗口交互修复**：修复 Windows 最小化到托盘后左键唤回主窗口、右键呼出托盘卡片的交互逻辑；托盘「打开 Shell」在未就绪时改为跳转设置页。

---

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
