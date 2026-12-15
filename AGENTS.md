# EasyADB Project Guidelines

## Git Commit Convention

- Commit messages MUST use `type: [scope] description` (or `type: description` when there is no scope).
- **Do NOT put `()` before `:`** (never use `feat(scope): ...` or `fix(scope): ...`). Always place `[scope]` after `: `, directly before the description.
  - Correct: `fix: [adb] 优化 ADB 系统全路径检测与包管理器目录扫描，统一来源配置模型`
  - Correct: `feat: [debug] 为快捷指令、Logcat 与 scrcpy 配置增加本地偏好记忆`
  - Incorrect: `fix(adb): ...`

## Localization

- Keep `src/main/resources/strings.properties`, `strings_en.properties`, and `strings_zh.properties` in strict key and format-specifier parity (`PropertiesLocalizationTest`).
