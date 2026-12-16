# EasyADB 自定义主题配置说明（JSON）

EasyADB 支持通过标准 JSON 文件导入和管理自定义桌面主题。自定义主题与内置主题在「主题」页面分为两个独立栏目展示：**内置主题不可删除**（可导出 JSON 作为修改模板），**自定义主题支持导入、覆盖更新、导出与删除**（删除正在使用的自定义主题时会自动切回默认主题「精密标尺」）。

---

## 一、快速上手

1. 打开 EasyADB → 左侧/顶部导航进入 **「主题」** 页面。
2. 在 **「自定义主题（JSON）」** 栏目中可通过以下方式创建或导入主题：
   - **导出模板**：点击工具栏「导出模板」或任意主题卡片**名称右侧**的导出按钮，将现有主题导出为 `.json` 文件再按需修改。
   - **导入 JSON**：点击「导入 JSON」选择本地 `.json` 文件，校验通过后自动保存并立即生效。
   - **粘贴 JSON**：点击「粘贴 JSON」打开编辑弹窗，支持一键填充当前主题模板（自动生成不冲突的新 `id`）、实时语法校验、覆盖预警与色板预览。
3. **本地存储位置**：导入后的自定义主题会以 `theme-<id>.json` 文件名（规避 Windows 保留文件名）保存在用户目录 `~/.easyAdb/themes/` 下，应用重启后自动加载；在「设置 → 重置设置」清除全部配置数据时也会同步清空。

---

## 二、顶层字段说明

| 字段 | 类型 | 必填 | 默认值 | 说明 |
|---|---|---|---|---|
| `schemaVersion` | `Int` | 否 | `1` | 主题 JSON 结构版本号，当前仅支持 `1`。 |
| `id` | `String` | 否 | 根据 `name` 自动生成 | 主题唯一标识。仅含小写 ASCII 字母/数字/`-`/`_` 且长度 `1..48`（首尾不为 `-`/`_`）的 `id` 会原样规范化为 `custom:<id>`；含大写、非 ASCII、特殊符号或超长字符时会自动附加稳定 8 位哈希后缀防止碰撞且保证重复规范化幂等。再次导入规范化后相同的 `id` 时会**覆盖更新**已有自定义主题。 |
| `name` | `String` | **是** | 无 | 主题显示名称（非空字符串），展示在自定义主题卡片标题处。 |
| `description` | `String` | 否 | `""` | 主题简介说明，展示在卡片名称下方（最多显示 2 行）；留空时界面显示「自定义 JSON 主题」。 |
| `controlRadius` | `Number` | 否 | `6` | 全局控件圆角（单位 `dp`，须为非负有限数字，自动限制在 `0..24`），作用于按钮、输入框、分段控件、导航选中态等。 |
| `surfaceRadius` | `Number` | 否 | `10` | 全局容器/卡片圆角（单位 `dp`，须为非负有限数字，自动限制在 `0..28`），作用于卡片、弹窗、面板与 Toast 提示。 |
| `light` | `Object` | 条件必填 | 完整继承 `dark` | 浅色模式色板对象（见下文）。`light` 与 `dark` **至少填写一个**；若省略其一，缺失模式将完整继承已提供模式的所有颜色、自动推导柔和色、`fileIcons` 与圆角。 |
| `dark` | `Object` | 条件必填 | 完整继承 `light` | 深色模式色板对象（见下文）。建议同时提供浅色与深色两套色板以适配「跟随系统」外观切换。 |

---

## 三、`light` / `dark` 色板字段说明

`light` 和 `dark` 均使用相同的色板对象结构，颜色值支持十六进制字符串。

### 1. 基础界面层级（必填）

| 字段 | 必填 | 说明 |
|---|---|---|
| `canvas` | **是** | 主工作区画布背景色（如主页左栏、文件列表底色、主题页背景及窗口初始底色）。 |
| `chrome` | **是** | 窗口外框与导航底色，用于顶部标题栏与左侧竖向导航栏。 |
| `panel` | **是** | 次级功能面板底色（如主页右侧「设备控制」面板、文件页左侧快捷目录栏、调试页工具条）。 |
| `card` | **是** | 卡片与按钮默认表面色（如主题卡片、设置分组卡片、快捷操作按钮、方向盘底盘）。 |
| `controlFill` | **是** | 控件次级填充色（如顶栏设备选择胶囊、未开启开关轨道、进度条剩余轨道、徽章底色、悬停态填充）。 |
| `rule` | **是** | 全局 `1dp` 分割线与控件描边颜色（标尺线、表格边线、按钮边框、导航栏分割线）。 |

### 2. 文字与交互主色（核心必填）

| 字段 | 必填 | 说明 |
|---|---|---|
| `ink` | **是** | 主前景色，用于标题、正文、设备参数值、按钮文字与主要图标。 |
| `muted` | **是** | 次级文字与图标色，用于标签说明、次要元数据、未选中导航项与关闭态开关滑块。 |
| `accent` | **是** | 主题强调主色，用于主操作按钮、方向盘 `OK` 键、存储进度条、已开启开关轨道、滑块及选中边框。 |
| `onAccent` | **是** | 叠加在 `accent` 实心背景上的前景文字/图标颜色（如 `OK` 文字、选中标签文字、已开启开关滑块）。 |
| `accentSoft` | 否 | 柔和强调底色，用于左侧导航选中态背景、分段控件选中项底色、存储百分比徽章底色。省略时自动按 `canvas` 与 `accent` 混色推导。 |

### 3. 语义状态色

| 字段 | 必填 | 说明 |
|---|---|---|
| `statusOnline` | **是** | 在线/成功状态前景色（如 `USB 在线`、`ADB 就绪`、Logcat `I` 级别、导入成功提示点）。 |
| `statusOnlineSoft` | 否 | 在线/成功状态柔和底色（如 `USB 在线` 胶囊背景）。省略时自动按 `canvas` 与 `statusOnline` 混色推导。 |
| `statusWarn` | **是** | 警告/注意状态前景色（如设备未选择提示点、Logcat `W` 级别、未授权状态）。 |
| `statusWarnSoft` | 否 | 警告状态柔和底色（如 Logcat 警告行高亮底色）。省略时自动按 `canvas` 与 `statusWarn` 混色推导。 |
| `statusDanger` | **是** | 危险/错误状态前景色（如「重启」「卸载」「删除」按钮、高存储占用警示、Logcat `E` 级别）。 |
| `statusDangerSoft` | 否 | 危险/错误状态柔和底色（如「重启」按钮底色、删除按钮悬停底色、高存储徽章底色）。省略时自动按 `canvas` 与 `statusDanger` 混色推导。 |

### 4. 可选模式级扩展字段

| 字段 | 类型 | 必填 | 默认值 | 说明 |
|---|---|---|---|---|
| `fileIcons` | `Object` | 否 | 当前模式默认图标色板 | 文件管理器中各类型文件的专属图标配色（见第四节）；可只覆盖其中部分字段，未填写项自动回退当前所填模式的默认色板（单模式主题中缺失模式会完整继承已提供模式的图标配色）。 |
| `controlRadius` | `Number` | 否 | 继承顶层 `controlRadius` | 单独覆盖当前模式的控件圆角（非负有限数字，限制在 `0..24 dp`），导出与重启后独立保留。 |
| `surfaceRadius` | `Number` | 否 | 继承顶层 `surfaceRadius` | 单独覆盖当前模式的容器/卡片圆角（非负有限数字，限制在 `0..28 dp`），导出与重启后独立保留。 |

---

## 四、`fileIcons` 文件图标色板字段说明

所有字段均为可选；在已填写的模式中省略某字段时，自动使用该模式对应的内置默认图标色（若为单模式主题，则缺失模式完整继承已提供模式的 `fileIcons` 配色）：

| 字段 | 说明 |
|---|---|
| `folder` | 文件夹图标颜色 |
| `apk` | `.apk` 安装包图标颜色 |
| `image` | 图片文件（png/jpg/webp 等）图标颜色 |
| `media` | 音视频媒体文件（mp4/mp3/wav 等）图标颜色 |
| `archive` | 压缩包文件（zip/tar/gz 等）图标颜色 |
| `code` | 代码与脚本文件（kt/java/xml/json/sh 等）图标颜色 |
| `document` | 文档与文本文件（txt/md/pdf 等）图标颜色 |
| `log` | 日志文件（`.log` 等）图标颜色 |
| `favorite` | 文件管理器收藏夹星标颜色 |

---

## 五、颜色格式与校验规则

- **严格 JSON 类型校验**：字符串字段必须为 JSON 字符串（不接受布尔/数字隐式转换），`schemaVersion` 须为整数，圆角字段须为非负有限数字（拒绝 `"12"`、`NaN`、`Infinity` 或负数）。
- **支持的颜色格式**（仅允许 ASCII 十六进制字符 `0-9` / `a-f` / `A-F`，拒绝正负号，可省略开头的 `#`）：
  - `#RGB`：3 位简写，例如 `#FFF` 等价于 `#FFFFFF`
  - `#RRGGBB`：6 位不透明 RGB，例如 `#7CC2DC`（推荐）
  - `#AARRGGBB`：8 位带透明度 ARGB，例如 `#CC1E2024`
- **对比度建议**：为保证桌面端长时间阅读舒适，建议满足 WCAG AA（≥ `4.5:1`）对比度要求：
  - `ink` 与 `canvas` / `card`
  - `muted` 与 `canvas` / `panel`
  - `onAccent` 与 `accent`（当深色模式下 `accent` 较亮时，建议将 `onAccent` 设为深色而非纯白）
  - `accent` 与 `accentSoft`
- **ID 规范化与重复导入行为**：具有相同规范化 `id` 的 JSON 会更新原自定义主题（粘贴弹窗会给出明确覆盖提示）；不同标点或非 ASCII 名称（如 `蓝色主题1` 与 `绿色主题1`）会自动附带哈希后缀隔离，不会意外互相覆盖。

---

## 六、配置示例

### 1. 完整双模式示例（含 `fileIcons`）

```json
{
  "schemaVersion": 1,
  "id": "nordic-mist-custom",
  "name": "极地冰雾 · 定制版",
  "description": "北欧冰川灰雾与低饱和钢青蓝双模式自定义主题",
  "controlRadius": 5,
  "surfaceRadius": 9,
  "light": {
    "canvas": "#F4F7FA",
    "chrome": "#E8EEF4",
    "panel": "#EDF2F7",
    "card": "#FFFFFF",
    "controlFill": "#EFF4F8",
    "rule": "#D1DCE6",
    "ink": "#16202A",
    "muted": "#556575",
    "accent": "#246680",
    "onAccent": "#FFFFFF",
    "accentSoft": "#E2F0F6",
    "statusOnline": "#157A48",
    "statusOnlineSoft": "#E2F5EB",
    "statusWarn": "#A65A0A",
    "statusWarnSoft": "#FEF3D6",
    "statusDanger": "#C52B33",
    "statusDangerSoft": "#FDECEE",
    "fileIcons": {
      "folder": "#246680",
      "apk": "#157A48",
      "image": "#3E66A8",
      "media": "#A63F68",
      "archive": "#A66A14",
      "code": "#187A82",
      "document": "#455D8C",
      "log": "#5C6D80",
      "favorite": "#C27B0A"
    }
  },
  "dark": {
    "canvas": "#171B21",
    "chrome": "#1D222A",
    "panel": "#1B2027",
    "card": "#222832",
    "controlFill": "#2A313D",
    "rule": "#36404F",
    "ink": "#EBF0F6",
    "muted": "#99A6B8",
    "accent": "#7CC2DC",
    "onAccent": "#0D1C24",
    "accentSoft": "#1D313C",
    "statusOnline": "#58CF95",
    "statusOnlineSoft": "#173228",
    "statusWarn": "#E8B85A",
    "statusWarnSoft": "#332B19",
    "statusDanger": "#ED7272",
    "statusDangerSoft": "#382024",
    "fileIcons": {
      "folder": "#7CC2DC",
      "apk": "#58CF95",
      "image": "#8FAEE8",
      "media": "#D98AA8",
      "archive": "#E5B869",
      "code": "#6AD0D0",
      "document": "#9AAFD4",
      "log": "#8D9BAE",
      "favorite": "#ECC25A"
    }
  }
}
```

### 2. 极简单模式示例（省略可选字段，自动推导柔和底色与文件图标色）

```json
{
  "name": "午夜终端",
  "description": "极简深色主题示例",
  "dark": {
    "canvas": "#111317",
    "chrome": "#171A20",
    "panel": "#15181E",
    "card": "#1D2129",
    "controlFill": "#262B35",
    "rule": "#343B48",
    "ink": "#EEF2F7",
    "muted": "#9AA4B2",
    "accent": "#66B2FF",
    "onAccent": "#0B1624",
    "statusOnline": "#3FD08B",
    "statusWarn": "#EAB308",
    "statusDanger": "#F16A6A"
  }
}
```
