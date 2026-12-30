# EasyADB

基于 Kotlin + Compose Multiplatform 开发的跨平台桌面端 Android ADB 图形化管理工具，支持 Windows、macOS 和 Linux。

---

## 运行截图

### 系统托盘快捷卡片（常驻控制）
> 常驻菜单栏/系统托盘，实时显示已连接设备数量；支持一键切设备、`adb shell`、Scrcpy 投屏、快速截图与直达五大工作区。

![系统托盘](docs/images/tray.png)

### 主页概览与设备控制
![设备信息](docs/images/home.png)

### 应用管理
> 应用列表（APK 元数据、运行时与 AppOps 特殊权限管理、快捷操作）

![应用管理](docs/images/app.png)

> 进程列表（自动刷新、CPU/内存监控与进程终止）

![进程管理](docs/images/task.png)

### 文件管理
> 支持列表与图标视图、目录前进和后退，以及独立的文本、代码和图片预览窗口。

![文件管理](docs/images/filemanager.png)

### UI 层级查看器
> 抓取设备截图与多窗口节点树。可在截图上点选节点，或从节点树定位截图中的控件，并查看和复制节点属性。

![UI 层级查看器](docs/images/ui-hierarchy.png)

### 调试工作区
> 快捷指令

![快捷指令](docs/images/customer.png)

> Logcat（结构化列视图、AS 风格过滤、区段搜索、录屏与抓日志）

![Logcat](docs/images/logcat.png)

> 投屏（Scrcpy）

![Scrcpy 投屏](docs/images/scrcpy.png)

### 主题方案
> 内置八套浅 / 深色主题，包含「圣诞暖夜」与「岁序鎏金」。支持导入和导出 JSON 配置及带图片素材的 ZIP 主题包。详见 [自定义主题配置说明](docs/custom-theme.md)。

![主题方案](docs/images/theme.png)

### 设置页面
![设置页面](docs/images/settings.png)

---

## 核心功能

### 1. 系统托盘快捷卡片（优先入口）
- **常驻轻量面板**：横向双栏透明圆角卡片，自动跟随当前桌面主题浅/深色配色并贴合状态栏/任务栏安全区展示。
- **实时角标与自适应图标**：支持图标旁并排显示已连接设备数量角标；内置「托盘图标黑白显示」开关，并支持 Windows 任务栏深浅色独立适配。
- **跨平台点击交互**：macOS 支持左键单击弹出/收起托盘卡片、右键唤起主窗口，点击外部空白区域自动隐藏；Windows 支持左键唤回主窗口、右键呼出托盘卡片菜单。
- **高频设备直控**：无需打开主窗口即可查看设备型号、系统版本、电量、分辨率/DPI、IP、内存与存储，并支持多设备切换、刷新列表、一键拉起系统终端进入 `adb shell`、启停 Scrcpy 投屏、快速截图及五大页面直达。

### 2. 设备连接与无线 ADB
- **多设备管理**：一体化单行顶栏实时显示 ADB 就绪状态、端口与已连接设备数量，支持多设备下拉切换与断开连接；断开当前设备后自动切换至其他已连接设备。
- **无线 ADB 连接与配对**：
  - **扫码配对（Android 11+）**：内置 ZXing 二维码生成，支持手机开发者选项「无线调试」扫码配对。
  - **配对码配对**：输入配对 IP、端口与 6 位配对码完成无线配对。
  - **IP 直连与局域网扫描**：支持手动输入 IP/端口直连，或扫描同局域网内开放无线调试端口的设备一键连接。

### 3. 主页概览与设备控制
- **设备详情卡片**：展示设备型号、序列号、Android 版本与 API 级别、电量、屏幕分辨率/DPI、内存、CPU/ABI、IP 地址（一键复制）、编译信息以及内部存储进度条。
- **快捷操作**：一键屏幕截图、查看当前 Activity、打开系统原生设置、打开无线 ADB 弹窗、重启设备、清理 Logcat 缓存、跳转通知使用权设置与无障碍设置。
- **设备控制面板**：方向盘（上/下/左/右/OK）、任务列表、返回桌面、返回上级、锁定屏幕、音量调节、亮度调节、状态栏显示/隐藏、指针位置与点按操作反馈开关（支持状态回读校验）。

### 4. 应用、权限与进程管理
- **应用列表与详情**。支持全部应用 / 仅三方应用筛选与关键字 / 正则搜索。详情面板支持提取 APK、启动、强停、清除数据和卸载，也可复制 APK 路径与数据目录，或在文件管理中打开对应位置。
- **精简权限与 AppOps 管理**：自动过滤默认安装时权限与框架冗余权限，聚焦运行时权限及高敏特殊权限（支持通过 `appops get/set` 读取并切换 `MANAGE_EXTERNAL_STORAGE`、`SYSTEM_ALERT_WINDOW`、`WRITE_SETTINGS`、`REQUEST_INSTALL_PACKAGES`、`PACKAGE_USAGE_STATS` 等特殊权限）。
- **清晰元数据展示**：卡片化呈现 `AndroidManifest.xml · meta-data`，支持一键复制、区分 `资源引用`（`android:resource`）与组件作用域，并过滤 Play 分包与内部样板条目。
- **进程列表与拖拽安装**：查看进程 PID、用户、CPU 与内存占用，支持结束进程；将本地 `.apk` 拖入窗口即可配置覆盖/降级/全权限参数安装。

### 5. 文件管理
- **目录浏览与搜索**。支持快捷目录、收藏夹、路径复制和粘贴，以及按文件名搜索。可用工具栏或鼠标侧键在访问过的目录间前进和后退。
- **列表与图标视图**。记住上次使用的视图。图标视图支持 `⌘/Ctrl` + 滚轮连续缩放。两种视图均支持 `Shift` 连选、`⌘/Ctrl` 点选和 `Esc` 退出选择。
- **独立文件预览**。双击支持的文件可在独立窗口预览文本、代码和图片。文本预览支持查找、语法高亮与代码缩略图，可编辑的文件支持保存回设备。
- **文件传输**：支持多选批量删除、新建文件/文件夹、拖拽或弹窗上传本地文件/目录、下载文件到本地。
- **受限目录**。从收藏夹或剪贴板打开受限目录时，会在目标目录显示权限提示。设备支持时，可切换到 `adb root` 或启用临时 `su` 模式浏览目录并中转传输文件。

### 6. UI 层级查看器

- **截图与节点联动**。在导航栏打开「UI 层级」，点击「截图抓取」查看当前页面截图、前台 Activity 和多窗口节点树。点选树中的节点会高亮截图中的对应区域。
- **检索与节点详情**。可按资源 ID、文本、内容描述和类名搜索，逐项跳转匹配结果，并复制节点属性。
- **默认模式与增强模式**。默认模式通过 UiAutomation 获取层级，增强模式可补充部分窗口与控件信息。页面会显示采集来源。

### 7. 调试工作区
- **快捷指令**：快捷按钮组置顶双栏排布（带主题色悬停高光），下方依次分层展示文本输入与自定义 Shell 命令；支持 JSON 配置导入导出，并自动记忆输入内容。
- **Logcat**：结构化列视图，采用 150ms 限频环形缓冲与惰性补全，支持 AS 风格过滤语法（`package:` / `tag:` / `level:` / `pid:` / `is:crash` / `-` 排除 / 正则）、顶部查找栏（`Ctrl/Cmd+F`，支持 `Cc` / `W` / `.*` 与高亮清理）、**独立抓日志、独立录屏与录屏同步抓日志**；过滤表达式、等级、目录与查找选项自动持久化。
- **投屏（Scrcpy）**：支持分辨率、码率、帧率、旋转锁定、息屏、保持唤醒、置顶/无边框/全屏、显示触摸、只读、音频控制与自定义参数，并本地记忆全部配置。
- **广播调试**。按 Action 发送带参数的广播，并查看设备上的广播记录。

### 8. 主题、设置与自动更新
- **八套内置主题与自定义主题包**。内置「精密标尺」「曜石灰蓝」「轨道导视」「原钛极简」「极地冰雾」「松烟青瓷」「圣诞暖夜」和「岁序鎏金」，均支持浅色与深色模式。支持导入、导出 JSON 和 ZIP 主题包，自定义背景、导航角标等装饰。详见 [自定义主题配置说明](docs/custom-theme.md)。
- **窗口与原生弹窗**。支持顶部导航与左侧导航切换、记住窗口尺寸和设置关闭行为。文件与目录选择弹窗使用系统语言并跟随系统外观。
- **统一工具环境管理**：ADB 与 Scrcpy 均支持「系统环境（实时扫描 `PATH`、`ANDROID_HOME` 及 Homebrew / Scoop / WinGet 等包管理器目录）/ 应用内下载（`.easyAdb/tools/`）/ 自定义路径」三态切换。
- **应用自动更新**：支持基于 GitHub Releases（含网页兜底通道）检查更新、跟随主题的 Markdown 更新日志弹窗、本地已下载安装包校验复用（避免重复下载），以及 macOS 应用（`.dmg`/`.zip`）与 Windows 便携版的原子替换自更新重启。

### 9. 性能与后台低占用
- **窗口活跃态联动休眠**：窗口隐藏到系统托盘或最小化时，自动暂停进程轮询（`top`）、APK 元数据扫描以及非录日志状态下的 `adb logcat` / `ps` 子进程（录制日志时后台仅落盘并延迟缓存，恢复窗口自动补齐），同时降低 ADB 服务探测频率并在切回前台时即时唤醒，后台常驻 CPU 趋近 `0%`。
- **G1 空闲堆归还与查询复用**：桌面端默认启用 G1 周期并发回收（`G1PeriodicGCInterval=60000`），高峰操作后后台静置可自动缩容归还空闲堆内存；主页与系统托盘复用单次并发设备概览拉取，避免重复执行 ADB Shell 查询。
- **热点链路分配优化**：APK 元数据采用分批提交与预分配缓冲，标准截图走 `DataBufferInt` 直写快路径，Logcat 暂停/切走立即清理子进程并保持 2500 行定长无泄漏运行。

---

## 技术栈

- **语言**：Kotlin `2.4.20`
- **UI 框架**：Compose Multiplatform `1.13.0` / Material Design 3 `1.13.0`
- **导航与状态**：Navigation3 `1.1.1` / Lifecycle ViewModel Compose `2.11.0-beta01` / Kotlin Coroutines
- **ADB 通信**：定制 `ddmlib`（基于 `31.3.1`）
- **本地存储与工具库**：`multiplatform-settings` `1.3.0`、`FileKit` `0.10.0`、`ZXing` `3.5.3`、`Apache Commons Compress` `1.28.0`、`JNA` `5.17.0`、`Gson` `2.10`

---

## 项目结构

```text
EasyADB/
├── AGENTS.md                     # 项目协作与提交规范
├── build.gradle.kts              # 主项目构建与打包配置
├── gradle.properties             # 依赖版本配置
├── ddmlib/                       # 定制 Android ddmlib 子模块（ADB 路径、AppOps、元数据等）
├── theme/                        # 桌面主题、JSON / ZIP 主题包与主题页
├── docs/
│   ├── custom-theme.md           # 自定义主题 JSON 与 ZIP 格式说明
│   └── images/                   # README 运行截图
└── src/main/kotlin/me/newbieeming/
    ├── Main.kt                   # 应用入口、窗口、系统托盘与关闭弹窗
    ├── Config.kt                 # 全局配置、主题仓库桥接与持久化设置
    ├── module/                   # ADB/Scrcpy 来源管理、安装、初始化与自动更新
    ├── component/                # 通用桌面 UI 组件、托盘支持、弹窗、无线 ADB
    ├── screen/
    │   ├── navigation/           # 一体化顶栏/侧边栏导航、设备切换、任务面板
    │   ├── home/                 # 主页概览与设备控制面板
    │   ├── app/                  # 应用/权限/元数据详情与进程管理
    │   ├── file/                 # 文件管理与独立预览窗口
    │   ├── uihierarchy/          # 截图、节点树与 UI 层级查看器
    │   ├── customer/             # 快捷指令
    │   ├── debug/                # 调试工作区（快捷指令 / Logcat / Scrcpy / 广播）
    │   ├── theme/                # 主题页宿主适配（桥接 FileKit 与多语言）
    │   ├── settings/             # 工具链、窗口、文件与关于设置页
    │   └── tasks/                # 后台任务与 APK 安装弹窗
    └── util/                     # Preferences、截图、日志及 macOS/Windows 原生适配
```

---

## 本地运行与打包

> 建议使用 JDK 17 / JDK 21（GitHub Actions CI 使用 JetBrains Runtime 21）。

### 运行桌面端
```bash
./gradlew :run
```

### 打包各平台安装包与便携包
```bash
# Windows EXE 安装包（Inno Setup）
./gradlew packageReleaseInnoSetup

# macOS DMG 安装包
./gradlew packageReleaseDmg

# Linux DEB 安装包
./gradlew packageReleaseDeb

# 当前平台免安装便携 ZIP/tar.gz 包（含 ProGuard 混淆与精简）
./gradlew packageReleasePortable
```

- 自定义主题 JSON 与 ZIP 格式请参阅 [docs/custom-theme.md](docs/custom-theme.md)。
- 更新记录请参阅 [CHANGELOG.md](CHANGELOG.md)。
