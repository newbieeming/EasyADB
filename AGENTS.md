# EasyADB Project Guidelines

EasyADB 是一款基于 **Kotlin + Compose Multiplatform Desktop + DDMLib** 构建的跨平台桌面端 Android 设备管理工具（macOS / Windows / Linux），包含主模块、`ddmlib` 与 `theme` 三个 Gradle 模块。

## 必读文档指引

在阅读代码、设计方案或实施改动前，先按需查阅以下项目文档：

- **项目架构与模块全貌**：[docs/项目导读.md](docs/项目导读.md)
  - 快速了解 Gradle 模块划分、启动初始化、MVI 状态流、`:ddmlib` 设备能力、`:theme` 主题体系、7 大主页面职责及常见陷阱。
  - 进行跨模块改动、新增页面或排查架构边界问题前必须先读。
- **编码与维护规范**：[docs/代码规范.md](docs/代码规范.md)
  - 明确函数复杂度（`<= 100%` / 分值 `<= 15`，自行评估，不依赖特定脚本）、功能性/易读性/可维护性综合平衡、避免过度封装与过度防御、消除魔法值、命名规范、无句号注释与 KDoc 空行格式、内存泄漏与性能峰值防护。
  - 编写、重构或审查代码时必须遵守。
- **自定义主题规范**：[docs/custom-theme.md](docs/custom-theme.md)
  - 涉及主题令牌、内置预设或 JSON 自定义主题导入导出时查阅。

## 快速模块索引

| 路径                                        | 职责                                                                                                                       |
|---------------------------------------------|----------------------------------------------------------------------------------------------------------------------------|
| `src/main/kotlin/Main.kt`                   | 应用入口、主 `SwingWindow`、托盘、关闭策略与更新器挂载                                                                     |
| `src/main/kotlin/me/newbieeming/screen/`    | 各业务页面（遵循 `Screen` / `ViewModel` / `UiState` / `UiEvent` 的 MVI 结构，共享单一 `ViewModelStore`）                   |
| `src/main/kotlin/me/newbieeming/module/`    | 初始化、ADB 来源配置、托管工具（platform-tools / scrcpy）、scrcpy 会话、应用更新                                           |
| `src/main/kotlin/me/newbieeming/component/` | 通用桌面控件（`DesktopTextInput`、分割面板、弹窗、托盘、无线调试弹窗等）                                                   |
| `ddmlib/`                                   | 纯 JVM ADB 封装模块（无 UI）：`DeviceManager`、`DeviceOperate`、`DeviceRootAccess`、`AdbTransfer`、`UiHierarchyCapture` 等 |
| `theme/`                                    | 主题模块：`DesktopTokens`、`LocalDesktopTokens`、6 套内置预设与 JSON 自定义主题仓库                                        |

## 工程红线与约束

### 1. 代码质量与注释（详见 [docs/代码规范.md](docs/代码规范.md)）

- 追求**功能性、易读性、可维护性**的综合平衡，避免过度封装与过度防御；认知复杂度控制在 `<= 100%`（分值 `<= 15`，自行评估，不依赖外部检查脚本）。
- 禁止裸写魔法值；上限、超时、尺寸、容量使用具名常量。
- 注释不加句号（不含 `。` 或英文句末 `.`）；多参数或非显然返回值使用标准 KDoc `@param` / `@return`，且**描述行与 `@param` / `@return` 之间必须空一行**。
- 严防内存泄漏与性能峰值：禁止吞掉 `CancellationException`；切换设备/目录或关闭窗口时及时取消旧 `Job`、释放监听与临时文件；图片与文本读取必须有大小与尺寸上限。

### 2. 多设备、主题与生命周期安全

- 所有 ADB 命令必须定向到具体 `IDevice` 或 `-s <serial>`，禁止使用在多设备下会冲突的 `adb -d`。
- 订阅 `DeviceManager.device` 等设备状态流时使用 `collect`（避免 `collectLatest` 在断连瞬间残留旧状态），异步回写前校验上下文是否仍匹配当前设备/目录。
- UI 颜色、圆角、边框一律读取 `LocalDesktopTokens.current`，确保深色、浅色与自定义 JSON 主题均正常显示；新增主导航项需同时兼容顶部栏与左侧栏（`Config.NavBarPosition`）。

### 3. Localization

- Keep `src/main/resources/strings.properties`, `strings_en.properties`, and `strings_zh.properties` in strict key and format-specifier parity (`PropertiesLocalizationTest`).

### 4. Git Commit Convention

- Commit messages MUST use `type: [scope] description` (or `type: description` when there is no scope).
- **Do NOT put `()` before `:`** (never use `feat(scope): ...` or `fix(scope): ...`). Always place `[scope]` after `: `, directly before the description.
  - Correct: `fix: [adb] 优化 ADB 系统全路径检测与包管理器目录扫描，统一来源配置模型`
  - Correct: `feat: [debug] 为快捷指令、Logcat 与 scrcpy 配置增加本地偏好记忆`
  - Incorrect: `fix(adb): ...`

### 5. 验证方式

- 代码改动后优先运行针对性的单元测试（如改动文案必跑 `PropertiesLocalizationTest`），无明确要求时不执行完整构建或全量打包。
