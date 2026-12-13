# Prism Pack v1

一个未加密 ZIP，根目录必含 `manifest.json`、`archetype.json`、`motion.json`、`tokens.json`、`properties.json`。用 [JSON Schema](prism-pack-v1.schema.json) 验证解包后的聚合对象，或用其中对应的 `$defs` 验证单个文档。运行时额外校验跨文档绑定、树深度、重复键、严格 JSON 值类型、字节码预算和资源哈希。

- `manifest` 声明格式版本、最低引擎版本、作者和许可。v1 支持 `archetype.layout.v1`、`motion.vm.v1` 和 `editor.properties.v1`。未知必需能力生成明确诊断和 MD3E 回退。
- `archetype` 选择壳、默认集合容器、可选语义集合覆写、控件风格（`controls`：`expressive` / `angular_flat`）与弹层风格（`overlays`：`expressive` / `full_bleed_band`）。每个 NodeKind 都定义一棵槽位树，`Slider` 与 `Choice` 必须保留 `@control`。磁贴依据宿主的 `LiveTileMeta`、主题类型跨度与稳定语义顺序排版。
- `motion` 可以声明有名函数、参数常量、入场与退场曲线、错峰表达式及硬件通道。表达式只接受有限算术、规范函数和标准输入，编译到最多 64 条指令。不存在主题可控循环。时间 `t` 在缓动中是归一化进度，在 `spring` 与 `decay` 内是秒。平移通道单位为 dp，速度通道以组件宽度或高度为单位计算每秒速度。声明 `FlipY` 及周期后，带有指标的磁贴可通过该通道翻面。
- `tokens` 可使用 Android 动态角色、`MaterialKolor` 种子或 `Exact` 原色强调色，并能分别覆盖浅色、深色角色。布局尺寸以 dp 表示，章节标题以 sp 表示；`label` 留空时自动显示当前宿主名称；可选 `text` 区块提供**全局标准正则表达式文本变换管道**（`rules`: `pattern` + `replacement` 支持 `$0`/`$1` 捕获组与 `ignoreCase`，`scope` 支持 `All`/`AppTitle`/`Section`/`Heading`/`Title`/`Subtitle`/`Value`/`Button`，配合 `defaultCase`/`scopeCases` 大小写变换，最多 32 条规则，加载期预编译并拦截嵌套量词回溯攻击），可对全界面任意文字统一修饰（如给中文末尾统一追加 `"$1 喵～"` 或批量词汇替换）。
- `apps/<packageName>/(archetype|motion|tokens).json` 为可选的单应用定向定制层。引擎按当前宿主包名自动匹配预编译好的专属覆写（可只覆写其中一两项，其余自动继承全局层）；未单独适配的应用 100% 继承全局主题。包名须符合标准 Android 包名规范，拒绝路径穿越与未知文件名。
- `properties` 声明六种强类型作者属性、默认值、可选范围和步长、选项、显示分组及依赖。绑定路径从 `tokens`、`motion` 或 `archetype` 起始，直接修改现有标量，可用十进制索引进入数组。
- `resources/<SHA-256>.<扩展名>` 是可选静态资源池。当前实现保留并校验 PNG、JPEG、WebP、TTF、OTF 资源，路径摘要使用小写十六进制。可执行文件、未识别条目与路径穿越直接拒绝。
- 每个 JSON 上限 128 KiB，每个资源上限 4 MiB，压缩与解压总量均受 24 MiB 限制。会话使用同目录原子替换，仅观察写入提交与删除事件。

源包可从 [MD3 Expressive](../prism-studio/themes/md3-expressive/) 与 [Metro · Panorama](../prism-studio/themes/win10-metro/) 开始。Gradle `:prism-studio:bundlePrismThemes` 将源目录打包成可导入的 `.prism` 文件。
