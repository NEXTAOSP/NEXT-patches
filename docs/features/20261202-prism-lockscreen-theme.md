# Prism 锁屏主题协议（system.lockscreen.v1）

> 状态：源码接入 / AuroraPrismStudio 与 SystemUI 构建通过 / 真机待验收
> 关联：[Axion 锁屏小组件](20261202-axion-lockscreen-port.md)、[PrismEngine 修复](20261202-prism-engine-repair.md)

## 目的

把 Axion 锁屏小组件从“系统设置里的一组固定参数”提升为 Prism 主题包的声明式能力。主题包不携带设备相关的 AppWidget ID，只声明锁屏小组件区域的**语义布局**，实际小组件绑定仍由用户在本机选择。

这样同一份 `.prism` 包可以：

- 在支持锁屏小组件的设备上把区域排成 4 列/2 行/居中，换到 Metro 主题后变成 0 圆角/左对齐/紧凑间距；
- 在不支持或未启用锁屏小组件的设备上被忽略；
- 任意单项回退：删除 `system/lockscreen.json` 即回到 AOSP 默认布局。

## 协议

`system/lockscreen.json`，能力 `system.lockscreen.v1`：

```json
{
  "widgets": {
    "enabled": true,
    "gridColumns": 4,
    "maxRows": 2,
    "cellGapDp": 8,
    "sidePaddingDp": 16,
    "cornerRadiusDp": 24,
    "maxHeightDp": 200,
    "alignment": "center"
  },
  "clock": {
    "seedColor": "#4059A9"
  }
}
```

约束：

| 字段 | 范围/取值 | 说明 |
|---|---|---|
| `enabled` | bool | 关闭时锁屏小组件区域隐藏，但用户绑定不删除 |
| `gridColumns` | 2–6 | 网格列数 |
| `maxRows` | 1–4 | 最大行数 |
| `cellGapDp` | 0–24 | 单元格间距 |
| `sidePaddingDp` | 0–48 | 左右内边距 |
| `cornerRadiusDp` | 0–48 | 小组件圆角 |
| `maxHeightDp` | 80–400 | 区域最大高度 |
| `alignment` | `start` / `center` / `end` | 语义对齐，不是写死坐标 |
| `clock.clockId` | 可选，已安装的 AOSP/plugin ClockProvider id | 不声明则保留用户当前表盘 |
| `clock.seedColor` | 可选 `#RRGGBB` | 不声明则保留当前表盘颜色 |

校验在 `:prism-runtime` 的 `compileSystemTheme()` 完成；SystemUI 读取时再做一次 clamp，损坏文件回退默认值，不会让锁屏崩溃。

## 数据流

```text
.prism 包 system/lockscreen.json
  → PrismSystemBridge 校验并暂存 /data/system/prism/active/lockscreen.json
  → SystemUI PrismLockScreenConfig 读取（缺失/损坏回退默认）
  → KeyguardWidgetHostController 使用列数/行数/间距/圆角/对齐/最大高度
  → 收到 org.prismengine.action.THEME_CHANGED 后重新读取并刷新锁屏
```

SystemUI 不链接整个 `:prism-runtime`，只读取桥接层已经校验过的 JSON；这保持了 Prism “core 纯净、系统桥接受控”的分层。

## 构建与当前状态

2026-12-02：`AuroraPrismStudio` 与 `SystemUI` 均 `build completed successfully`；新增的 `PrismClockThemeStartable` 已进入 SystemUI APK，内置主题的 `clock.seedColor` 通过 Studio 包校验。测试机安装新 Studio 后切换 MD3/Metro 均未再出现 `Unsupported ZIP entry: system/lockscreen.json`，说明内置主题包与 `PackIo` 校验已接受该文档；锁屏小组件实际绑定与主题切换后的布局刷新仍需在 cerro/目标 ROM 上验证。

## 时钟主题

`clock` 段写入 AOSP 的 `Settings.Secure.LOCK_SCREEN_CUSTOM_CLOCK_FACE`，因此可以选择设备上已安装的 ClockProvider（默认表盘、FlexClock 或插件表盘）并设置 seed color。首次应用会保存用户原设置，主题不再声明 `clock` 或恢复默认时还原。

这不是 Axion AxClock 的 15 款内置表盘：AxClock 仍需作为 ClockProvider 插件逐个移植；本协议保证的是“主题包能声明表盘/颜色，系统不需写死枚举”。未安装对应 `clockId` 时由 AOSP ClockRegistry 回退，不伪造表盘。

## 内置主题

- `md3-expressive`：4 列 / 2 行 / 8dp 间距 / 24dp 圆角 / 居中，时钟 seed color `#4059A9`。
- `win10-metro`：4 列 / 2 行 / 2dp 间距 / 0dp 圆角 / 起点对齐，时钟 seed color `#0078D7`。

两套主题的 `manifest.json` 都声明 `system.lockscreen.v1`；没有该能力的旧主题包继续使用 AOSP 默认锁屏布局。

## 验收

- 应用 MD3 主题 → 添加两个锁屏小组件 → 区域为居中、24dp 圆角；
- 切到 Metro → 小组件区域变成直角、紧间距、左对齐，且已绑定小组件不丢失；
- 删除活动主题或恢复默认 → 回到 AOSP 默认布局；
- 删除/损坏 `lockscreen.json` → 锁屏仍可用，仅布局回退；
- 横竖屏/分屏/平板形态下不溢出，触摸与无障碍语义保持。

## 后续扩展

同一文档可继续增加经实现后再声明的字段，例如 `clock.*`（字体/颜色/对齐/双行）、`aod.*`、`smartspace.*`。在没有实际 SystemUI 消费端前不会先把字段写进协议，避免“主题包声明了但系统不生效”。
