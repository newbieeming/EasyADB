# EasyADB

基于 Kotlin + Compose Multiplatform (Material Design 3) 开发的跨平台桌面端 Android ADB 图形化管理工具，支持 Windows、macOS 和 Linux。

---

## 界面预览

### 主页概览与设备控制
![设备信息](docs/images/home.png)

### 应用管理
> 应用列表（支持 APK 元数据解析与快捷操作）

![应用管理](docs/images/app.png)

> 进程列表（支持自动刷新与进程终止）

![进程管理](docs/images/task.png)

### 文件管理
![文件管理](docs/images/filemanager.png)

### 调试工作区
> 快捷指令

![快捷指令](docs/images/customer.png)

> Logcat（AS 风格过滤、区段搜索、录屏与抓日志）

![Logcat](docs/images/logcat.png)

> 投屏（Scrcpy）

![Scrcpy 投屏](docs/images/scrcpy.png)

### 设置页面
![设置页面](docs/images/settings.png)

### 系统托盘快捷卡片
![系统托盘](docs/images/tray.png)

---

## 核心功能

### 1. 设备连接与无线 ADB
- **多设备管理**：顶部工具栏实时显示 ADB 就绪状态、端口与已连接设备数量，支持多设备下拉切换与断开连接；断开当前设备后自动切换至其他已连接设备。
- **无线 ADB 连接与配对**：
  - **扫码配对（Android 11+）**：内置 ZXing 二维码生成，支持手机开发者选项“无线调试”扫码配对。
  - **配对码配对**：输入配对 IP、端口与 6 位配对码完成无线配对。
  - **IP 直连与局域网扫描**：支持手动输入 IP/端口直连，或扫描同局域网内开放无线调试端口的设备一键连接。

### 2. 主页概览与设备控制
- **设备详情卡片**：展示设备型号、序列号、Android 版本与 API 级别、电量、屏幕分辨率/DPI、内存、CPU/ABI、IP 地址（支持一键复制）、编译信息以及内部存储空间进度条。
- **快捷操作**：一键执行屏幕截图、查看当前 Activity、打开系统原生设置、打开无线 ADB 弹窗、重启设备、清理 Logcat 缓存、跳转通知使用权设置与无障碍设置。
- **设备控制面板**：Material Design 3 风格方向盘（上/下/左/右/OK）、任务列表、返回桌面、返回上级、锁定屏幕、音量调节、亮度调节、状态栏显示/隐藏、指针位置与点按操作反馈开关。

### 3. 应用与进程管理
- **应用列表**：支持全部应用 / 仅三方应用筛选，支持按应用名或包名搜索（含正则匹配）；右侧详情面板展示 APK 元数据（包名、版本、最低/目标 SDK、更新时间、APK 路径），支持启动应用、强行停止、清除数据、卸载、复制包名及直接跳转到文件管理器对应目录。
- **进程列表**：查看运行中进程的 PID、用户、CPU 与内存占用，支持自动定时刷新、关键字/PID 筛选以及结束进程。
- **拖拽安装 APK**：支持将本地 `.apk` 文件直接拖入应用窗口触发安装，并支持覆盖安装、降级安装、授予所有权限等安装参数配置。

### 4. 文件管理
- **目录浏览与导航**：支持 `/sdcard` 等设备目录浏览、路径复制/粘贴、返回上级、刷新、目录收藏以及按文件名筛选。
- **文件操作**：支持单选与多选批量删除、新建文件/文件夹、上传本地文件/目录（含拖拽上传）、下载文件到本地。

### 5. 调试工作区
- **快捷指令**：支持文本输入发送至设备、系统设置快捷跳转、自定义 Shell 命令执行，以及自定义指令分组的添加、编辑与配置管理。
- **Logcat**：
  - 支持 Android Studio 风格过滤语法（`package:` / `package~:` / `tag:` / `tag~:` / `level:` / `pid:` / `is:crash`、`-` 排除及正则表达式），输入时提供关键词自动补全提示。
  - 内置日志区顶部搜索框（`Ctrl+F` 或按钮呼出），支持大小写敏感、全词匹配、正则表达式以及上/下定位匹配结果。
  - 支持自动滚底、暂停/恢复、清屏、导出日志文件、快速截图，以及 **独立抓日志、独立录屏、录屏时同时抓日志** 后台录制功能（切换页面时仅在录制/抓日志状态下保持后台运行）。
- **投屏（Scrcpy）**：
  - 封装 Scrcpy 常用控制能力：投屏启停与“投屏中”状态提示、最大分辨率/码率/帧率限制、画面旋转与方向锁定、关闭设备屏幕、保持唤醒、显示触摸轨迹、只读模式、音频转发与编解码参数配置。

### 6. 设置与桌面体验
- **工具链管理**：支持应用内一键下载并自动解压安装 ADB（`platform-tools`）与 Scrcpy 至 `.easyAdb/tools/`（失败自动清理无残留），同时支持手动选择本地已安装的 ADB / Scrcpy 目录。
- **个性化设置**：支持配置调试默认页（快捷指令 / Logcat / Scrcpy）、启动动画时长滑块、托盘图标设备数量角标开关、界面语言与主题配置。
- **系统托盘与关闭确认**：
  - 跨平台系统托盘常驻图标，支持右上角实时显示已连接设备数量角标。
  - 右键弹出 Material Design 3 横向圆角卡片（自动跟随系统深浅色）：支持 ADB 状态展示、多设备下拉切换、当前设备概览（Android 版本 / 电量 / 屏幕 / IP / 存储）、一键拉起系统终端进入 `adb shell`、启动/停止 Scrcpy 投屏、快速截图以及五大页面直达。
  - 点击窗口关闭按钮时弹出 Material 3 确认弹窗（最小化到托盘 / 退出应用）。
- **应用自动更新**：支持基于 GitHub Releases 自动检查更新、展示更新日志、SHA-256 校验下载并支持 Windows 便携版自更新重启及各平台安装包拉起。

---

## 技术栈

- **语言**：Kotlin `2.4.20`
- **UI 框架**：Compose Multiplatform `1.13.0` / Material Design 3 `1.13.0`
- **导航与状态**：Navigation3 `1.1.1` / Lifecycle ViewModel Compose `2.11.0-beta01` / Kotlin Coroutines
- **ADB 通信**：定制 `ddmlib`（基于 `31.3.1`）
- **本地存储与工具库**：`multiplatform-settings` `1.3.0`、`FileKit` `0.13.0`、`ZXing` `3.5.3`、`Apache Commons Compress` `1.28.0`、`JNA` `5.17.0`、`Gson` `2.10`

---

## 项目结构

```text
EasyADB/
├── build.gradle.kts              # 主项目构建与打包配置
├── gradle.properties             # 依赖版本配置
├── ddmlib/                       # 定制 Android ddmlib 子模块
├── docs/images/                  # README 预览截图
└── src/main/kotlin/me/newbieeming/
    ├── Main.kt                   # 应用入口、窗口、托盘与关闭弹窗
    ├── Config.kt                 # 全局配置与持久化设置
    ├── ddmlib/                   # ADB 连接、设备管理、文件/应用/进程/无线配对封装
    ├── module/                   # ADB/Scrcpy 安装管理、Logcat 解析、Scrcpy 会话管理
    ├── component/                # 通用 M3 UI 组件、弹窗、搜索栏、无线 ADB 弹窗
    ├── screen/
    │   ├── navigation/           # 侧边导航栏、顶栏、设备切换、任务面板
    │   ├── home/                 # 主页概览与设备控制面板
    │   ├── app/                  # 应用列表与进程管理
    │   ├── file/                 # 文件管理器
    │   ├── customer/             # 快捷指令
    │   ├── debug/                # 调试工作区（快捷指令 / Logcat / Scrcpy）
    │   ├── settings/             # 设置页面
    │   └── tasks/                # 后台任务与 APK 安装弹窗
    └── theme/                    # Material 3 主题配色与排版
```

---

## 本地运行与打包

> 需要 JDK 17 环境。

### 运行桌面端
```bash
./gradlew :run
```

### 打包各平台安装包与便携包
```bash
# Windows MSI 安装包
./gradlew packageReleaseMsi

# macOS DMG 安装包
./gradlew packageReleaseDmg

# Linux DEB 安装包
./gradlew packageReleaseDeb

# 当前平台免安装便携 ZIP 包（含 ProGuard 混淆与精简）
./gradlew packageReleasePortable
```

更新记录请参阅 [CHANGELOG.md](CHANGELOG.md)。
