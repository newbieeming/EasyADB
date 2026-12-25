# EasyADB 自定义主题配置说明（JSON / ZIP）

EasyADB 支持通过标准 `.json` 文件（纯配色与内置装饰预设）以及 `.zip` 主题包（可携带自定义背景图与角标图片素材）导入和管理自定义桌面主题。自定义主题与内置主题在「主题」页面分为两个独立栏目展示：**内置主题不可删除**（可导出为 `.json` 或 `.zip` 作为修改模板），**自定义主题支持导入、覆盖更新、导出与删除**（删除正在使用的自定义主题时会自动切回默认主题「精密标尺」）。

---

## 一、快速上手

1. 打开 EasyADB → 左侧/顶部导航进入 **「主题」** 页面。
2. 在 **「自定义主题」** 栏目中可通过以下方式创建、导入或导出主题：
   - **导出主题 / 导出模板**：点击工具栏「导出模板」或任意主题卡片名称右侧的「导出主题」按钮，EasyADB 会**自动判断导出格式**：
     - **含图片素材的主题**（如「圣诞暖夜」「岁序鎏金」或带自定义背景/角标图的主题）→ 自动导出为 `.zip` 主题包。
     - **不含图片素材的主题**（纯配色或仅使用内置矢量装饰的主题）→ 自动导出为 `.json` 文件。
   - **导入主题**：点击「导入主题」选择本地 `.json` 或 `.zip` 文件，校验通过后自动保存并立即生效（同时也会根据文件内容魔数 `PK\x03\x04` 识别 ZIP 包）。
   - **粘贴配置**：点击「粘贴配置」打开编辑弹窗，支持「填充当前主题模板」（自动生成不冲突的新 `id`，并自动剥离图片素材字段、保留氛围色与内置装饰预设以生成可粘贴的纯 JSON）、实时语法校验、覆盖预警与色板预览。
3. **本地存储位置**：用户目录 `~/.easyAdb/themes/`，在「设置 → 重置设置」清除全部配置数据时也会同步清空：
   - **纯 JSON 主题**（无图片素材）：保存为单文件 `~/.easyAdb/themes/theme-<id>.json`。
   - **ZIP 主题包**（含图片素材）：解压并原子落盘为目录 `~/.easyAdb/themes/theme-<id>/`（内部包含 `theme.json` 与 `assets/...`）。
   - 覆盖导入同一主题 `id` 时，会自动清理对应的旧单文件或旧目录并刷新图片缓存；删除主题时会一并清理对应文件或目录。

---

## 二、ZIP 主题包结构与校验规范

当主题需要引用自定义背景图（`backdrop.image`）或自定义 Tab 角标图（`tabBadge.image`）时，必须打包为 `.zip` 主题包并通过「导入主题」导入。

### 1. 必需目录结构

```text
theme-christmas-eve.zip
├── theme.json               # schemaVersion=2 配置，图片字段写相对路径 "assets/..."
└── assets/
    ├── backdrop_dark.png    # 深色背景图（透明 PNG / WebP / JPG）
    ├── backdrop_light.png   # 浅色背景图
    └── tab_badge.png        # 可选：自定义选中 Tab 角标图
```

### 2. macOS 打包命令提示

macOS 访达右键压缩容易混入 `__MACOSX/` 与 `.DS_Store`，导致校验失败。推荐在 `theme.json` 所在目录使用终端命令打包：

```bash
zip -r -X theme.zip theme.json assets -x "*.DS_Store"
```

### 3. 严格 ZIP 校验规则

| 校验项 | 规则与限制 |
|---|---|
| 根目录文件 | 必须存在根目录 `theme.json`，禁止任何其他根目录文件 |
| `assets/` 目录 | 可选；若存在，仅允许单层素材文件，禁止嵌套子目录（如 `assets/sub/a.png`） |
| 隐藏与系统条目 | 禁止任何以 `.` 开头的隐藏文件/目录（如 `.DS_Store`）及 `__MACOSX/` |
| 路径安全与唯一性 | 禁止路径穿越（`..`、前导 `/`、`\`）与重复条目 |
| 图片扩展名白名单 | 仅允许 `.png`、`.jpg`、`.jpeg`、`.webp` |
| 图片内容有效性 | 每个素材均须通过真实图片解码校验（损坏或伪造扩展名会被拒绝） |
| 资源路径匹配 | `theme.json` 中引用的每个 `assets/...` 文件都必须存在于 ZIP 包内；正则须满足 `^assets/[A-Za-z0-9][A-Za-z0-9._-]*\.(png\|jpg\|jpeg\|webp)$` |
| 条目数量上限 | 最多 `16` 个条目 |
| `theme.json` 大小上限 | `<= 256 KiB` |
| 单个素材大小上限 | `<= 5 MiB` |
| 解压总大小上限 | `<= 16 MiB`（读取导入文件本身上限 `18 MiB`；按真实流式读取字节计数，不信任 `ZipEntry.size`） |
| 解码后图片尺寸上限 | 宽与高均须在 `1..2560 px` 范围内 |

> **纯 JSON 导入与粘贴限制（`AssetRequiresZip`）**：如果在纯 `.json` 文件或「粘贴配置」弹窗中填写了 `backdrop.image` 或 `tabBadge.image`，校验会直接报错并提示打包为 ZIP 主题包后导入。仅包含 `ambientGlow`、`decorPreset`、`tabBadge.preset`、`divider`、`okHalo`、`progressSpark` 的 `schemaVersion: 2` 配置仍可直接作为纯 JSON 导入或粘贴。

---

## 三、顶层字段说明

| 字段 | 类型 | 必填 | 默认值 | 说明 |
|---|---|---|---|---|
| `schemaVersion` | `Int` | 否 | `1`（省略时） | 主题配置结构版本号，支持 `1` 与 `2`。导出时若任意模式包含非空 `atmosphere` 会自动输出 `2`，否则输出 `1`；完全向后兼容既有 `schemaVersion: 1` 主题。 |
| `id` | `String` | 否 | 根据 `name` 自动生成 | 主题唯一标识。仅含小写 ASCII 字母/数字/`-`/`_` 且长度 `1..48`（首尾不为 `-`/`_`）的 `id` 会原样规范化为 `custom:<id>`；含大写、非 ASCII、特殊符号或超长字符时会自动附加稳定 8 位哈希后缀防止碰撞且保证重复规范化幂等。再次导入规范化后相同的 `id` 时会**覆盖更新**已有自定义主题。 |
| `name` | `String` | **是** | 无 | 主题显示名称（非空字符串），展示在自定义主题卡片标题处。 |
| `description` | `String` | 否 | `""` | 主题简介说明，展示在卡片名称下方（最多显示 2 行）；留空时界面显示「自定义主题」。 |
| `controlRadius` | `Number` | 否 | `6` | 全局控件圆角（单位 `dp`，须为非负有限数字，自动限制在 `0..24`），作用于按钮、输入框、分段控件、导航选中态等。 |
| `surfaceRadius` | `Number` | 否 | `10` | 全局容器/卡片圆角（单位 `dp`，须为非负有限数字，自动限制在 `0..28`），作用于卡片、弹窗、面板与 Toast 提示。 |
| `light` | `Object` | 条件必填 | 完整继承 `dark` | 浅色模式色板对象（见下文）。`light` 与 `dark` **至少填写一个**；若省略其一，缺失模式将完整继承已提供模式的所有颜色、自动推导柔和色、`fileIcons`、圆角与 `atmosphere`。 |
| `dark` | `Object` | 条件必填 | 完整继承 `light` | 深色模式色板对象（见下文）。建议同时提供浅色与深色两套色板以适配「跟随系统」外观切换。 |

---

## 四、`light` / `dark` 色板字段说明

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
| `fileIcons` | `Object` | 否 | 当前模式默认图标色板 | 文件管理器中各类型文件的专属图标配色（见第五节）；可只覆盖其中部分字段，未填写项自动回退当前所填模式的默认色板。 |
| `controlRadius` | `Number` | 否 | 继承顶层 `controlRadius` | 单独覆盖当前模式的控件圆角（非负有限数字，限制在 `0..24 dp`），导出与重启后独立保留。 |
| `surfaceRadius` | `Number` | 否 | 继承顶层 `surfaceRadius` | 单独覆盖当前模式的容器/卡片圆角（非负有限数字，限制在 `0..28 dp`），导出与重启后独立保留。 |
| `atmosphere` | `Object` | 否 | `null`（无氛围装饰） | `schemaVersion: 2` 新增的氛围与装饰配置对象（见第六节）；单模式主题中缺失模式会完整继承已提供模式的 `atmosphere`。 |

---

## 五、`fileIcons` 文件图标色板字段说明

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

## 六、`atmosphere` 氛围与装饰字段说明（`schemaVersion: 2`）

`atmosphere` 位于 `light` / `dark` 模式对象内，包含 7 个可选子字段，均执行严格类型校验（枚举值区分大小写，透明度须为 `0..1` 内的有限数字，颜色须为合法十六进制字符串）：

| 子字段 | 类型 | 说明 |
|---|---|---|
| `backdrop` | `Object` | 背景装饰图配置（**需通过 `.zip` 导入**） |
| `ambientGlow` | `Object` | 左上/右下柔和径向氛围光晕 |
| `decorPreset` | `String` | 内置 Canvas 矢量装饰预设：`none`（默认）、`christmas`、`newYear` |
| `tabBadge` | `Object` | 选中导航 Tab 角标配置（支持内置预设或自定义图片） |
| `divider` | `Object` | 渐变微光分割线与右侧末端微型装饰 |
| `okHalo` | `Object` | 主页方向盘 `OK` 键光环效果 |
| `progressSpark` | `Object` | 主页存储进度条渐变高光与末端星光点缀 |

### 1. `backdrop`（背景装饰图，仅限 ZIP 主题包）

| 字段 | 类型 | 必填 | 默认值 | 说明 |
|---|---|---|---|---|
| `image` | `String` | **是** | 无 | 包内素材相对路径，如 `"assets/backdrop_dark.png"` |
| `alpha` | `Number` | **是** | 无 | 背景图叠加透明度，有限数字 `0..1` |
| `alignment` | `String` | 否 | `"bottomEnd"` | 对齐方式：`bottomEnd` \| `center` \| `topEnd` \| `bottomStart` \| `fill` |
| `scale` | `String` | 否 | `"crop"` | 缩放模式：`crop` \| `fit` \| `fillBounds` |

### 2. `ambientGlow`（径向氛围光晕）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `primary` | `String` | **是** | 主光晕十六进制颜色（如 `"#C9343E"`） |
| `secondary` | `String` | **是** | 辅光晕十六进制颜色（如 `"#2FA36A"`） |
| `alpha` | `Number` | **是** | 光晕透明度，有限数字 `0..1` |

### 3. `decorPreset`（内置矢量装饰预设）

- `"none"`：不绘制额外矢量装饰（默认值）
- `"christmas"`：雪花、冬青果与暖金四角星等圣诞装饰
- `"newYear"`：流星弧线、香槟金星芒与星尘等新年装饰

### 4. `tabBadge`（选中 Tab 角标）

两个字段均为可选；若均为空或省略则不显示角标。当同时提供 `image` 时优先渲染自定义图片（**需通过 `.zip` 导入**）。

| 字段 | 类型 | 必填 | 默认值 | 说明 |
|---|---|---|---|---|
| `preset` | `String` | 否 | `"none"` | 内置角标：`none` \| `santaHat` \| `starburst` |
| `image` | `String` | 否 | 无 | 包内自定义角标图片相对路径，如 `"assets/tab_badge.png"` |

### 5. `divider`（装饰分割线）

| 字段 | 类型 | 必填 | 默认值 | 说明 |
|---|---|---|---|---|
| `shimmerColor` | `String` | **是** | 无 | 分割线主高光颜色 |
| `secondaryColor` | `String` | 否 | 同 `shimmerColor` | 分割线次渐变颜色 |
| `ornament` | `String` | 否 | `"none"` | 右侧末端微型装饰图形：`none` \| `diamond` \| `holly` |
| `ornamentColor` | `String` | 否 | 同 `shimmerColor` | 右侧末端微型装饰图形颜色 |

### 6. `okHalo`（方向盘 OK 键光环）

| 字段 | 类型 | 必填 | 默认值 | 说明 |
|---|---|---|---|---|
| `enabled` | `Boolean` | 否 | `true` | 是否开启光环效果 |
| `ringColor` | `String` | 否 | 同当前模式 `accent` | 光环颜色 |

### 7. `progressSpark`（存储进度条高光）

| 字段 | 类型 | 必填 | 默认值 | 说明 |
|---|---|---|---|---|
| `enabled` | `Boolean` | 否 | `true` | 是否开启渐变高光与末端星光点缀效果 |
| `highlightColor` | `String` | 否 | 同当前模式 `accent` | 高光颜色 |

---

## 七、颜色格式与校验规则

- **严格 JSON 类型校验**：字符串字段必须为 JSON 字符串（不接受布尔/数字隐式转换），`schemaVersion` 须为整数，圆角字段须为非负有限数字（拒绝 `"12"`、`NaN`、`Infinity` 或负数），`atmosphere` 透明度须为 `0..1` 内的有限数字。
- **支持的颜色格式**（仅允许 ASCII 十六进制字符 `0-9` / `a-f` / `A-F`，拒绝正负号，可省略开头的 `#`）：
  - `#RGB`：3 位简写，例如 `#FFF` 等价于 `#FFFFFF`
  - `#RRGGBB`：6 位不透明 RGB，例如 `#7CC2DC`（推荐）
  - `#AARRGGBB`：8 位带透明度 ARGB，例如 `#CC1E2024`
- **对比度建议**：为保证桌面端长时间阅读舒适，建议满足 WCAG AA（≥ `4.5:1`）对比度要求：
  - `ink` 与 `canvas` / `card`
  - `muted` 与 `canvas` / `panel`
  - `onAccent` 与 `accent`（当深色模式下 `accent` 较亮时，建议将 `onAccent` 设为深色而非纯白）
  - `accent` 与 `accentSoft`
- **ID 规范化与重复导入行为**：具有相同规范化 `id` 的主题会更新原自定义主题（粘贴弹窗会给出明确覆盖提示）；不同标点或非 ASCII 名称（如 `蓝色主题1` 与 `绿色主题1`）会自动附带哈希后缀隔离，不会意外互相覆盖。

---

## 八、配置示例

### 1. 完整 `schemaVersion: 2` ZIP 主题包示例（含 `atmosphere` 与自定义图片）

搭配 `assets/backdrop_light.png`、`assets/backdrop_dark.png` 与 `assets/tab_badge.png` 打包为 `.zip` 后通过「导入主题」导入（`assets/tab_badge.png` 为可选素材，仅在配置了 `tabBadge.image` 时才需要包含；若省略 `tabBadge.image` 则仅使用 `tabBadge.preset` 矢量角标）：

```json
{
  "schemaVersion": 2,
  "id": "velvet-holly-custom",
  "name": "圣诞暖夜 · 定制版",
  "description": "勃艮第酒炭与暖雪纸面，搭配自定义背景图、角标与节日装饰",
  "controlRadius": 7,
  "surfaceRadius": 11,
  "light": {
    "canvas": "#F6F1EC",
    "chrome": "#ECE4DC",
    "panel": "#F0EAE3",
    "card": "#FCF9F5",
    "controlFill": "#EEE6DD",
    "rule": "#DACDC0",
    "ink": "#241918",
    "muted": "#63524E",
    "accent": "#B32028",
    "onAccent": "#FFFFFF",
    "accentSoft": "#F6DFE1",
    "statusOnline": "#1A6F46",
    "statusOnlineSoft": "#DEEFE6",
    "statusWarn": "#8E5B08",
    "statusWarnSoft": "#FAF0D8",
    "statusDanger": "#B81D24",
    "statusDangerSoft": "#F9DFE0",
    "fileIcons": {
      "folder": "#1A6F46",
      "apk": "#167A4B",
      "image": "#B32028",
      "media": "#A43A5E",
      "archive": "#9C6510",
      "code": "#1A7872",
      "document": "#44628A",
      "log": "#695A56",
      "favorite": "#BA820A"
    },
    "atmosphere": {
      "backdrop": {
        "image": "assets/backdrop_light.png",
        "alpha": 0.48,
        "alignment": "bottomEnd",
        "scale": "crop"
      },
      "ambientGlow": {
        "primary": "#B32028",
        "secondary": "#1A6F46",
        "alpha": 0.08
      },
      "decorPreset": "christmas",
      "tabBadge": {
        "preset": "santaHat",
        "image": "assets/tab_badge.png"
      },
      "divider": {
        "shimmerColor": "#BA820A",
        "secondaryColor": "#1A6F46",
        "ornament": "holly",
        "ornamentColor": "#B32028"
      },
      "okHalo": {
        "enabled": true,
        "ringColor": "#BA820A"
      },
      "progressSpark": {
        "enabled": true,
        "highlightColor": "#E0525A"
      }
    }
  },
  "dark": {
    "canvas": "#181112",
    "chrome": "#201618",
    "panel": "#1D1416",
    "card": "#261B1D",
    "controlFill": "#312326",
    "rule": "#433034",
    "ink": "#F6F0E8",
    "muted": "#B4A4A0",
    "accent": "#4AD28F",
    "onAccent": "#072115",
    "accentSoft": "#173324",
    "statusOnline": "#58DCA0",
    "statusOnlineSoft": "#153225",
    "statusWarn": "#F2C65E",
    "statusWarnSoft": "#352B15",
    "statusDanger": "#F27368",
    "statusDangerSoft": "#3E1E1E",
    "fileIcons": {
      "folder": "#F2C65E",
      "apk": "#58DCA0",
      "image": "#F27368",
      "media": "#E88AA8",
      "archive": "#E4B25E",
      "code": "#64D0BF",
      "document": "#A3B9DB",
      "log": "#A89A96",
      "favorite": "#F5CB64"
    },
    "atmosphere": {
      "backdrop": {
        "image": "assets/backdrop_dark.png",
        "alpha": 0.68,
        "alignment": "bottomEnd",
        "scale": "crop"
      },
      "ambientGlow": {
        "primary": "#C9343E",
        "secondary": "#2FA36A",
        "alpha": 0.16
      },
      "decorPreset": "christmas",
      "tabBadge": {
        "preset": "santaHat",
        "image": "assets/tab_badge.png"
      },
      "divider": {
        "shimmerColor": "#F2C65E",
        "secondaryColor": "#4AD28F",
        "ornament": "holly",
        "ornamentColor": "#E0525A"
      },
      "okHalo": {
        "enabled": true,
        "ringColor": "#F2C65E"
      },
      "progressSpark": {
        "enabled": true,
        "highlightColor": "#85ECB8"
      }
    }
  }
}
```

### 2. 纯 JSON 双模式示例（`schemaVersion: 1`，无 `atmosphere`）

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
    "statusDangerSoft": "#FDECEE"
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
    "statusDangerSoft": "#382024"
  }
}
```

### 3. 极简单模式纯 JSON 示例（省略 `schemaVersion` 与可选字段）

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
