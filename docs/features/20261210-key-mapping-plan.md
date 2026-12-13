# 按键映射与实体键按压反馈：调研与方案（未实施）

| 项 | 内容 |
|----|------|
| 状态 | **源码接入 / 编译中 / 真机未验收** |
| 日期 | 2026-12-10 |
| 来源 | `mcode` 会话 `mvs_64a078171fe041eab116e8b35d553355`（2026-12-09 23:45 起） |
| 归档 | 会话与调研在 `backups/mcode-20261210/key-mapping/`；实现在 `vendor/auroraos/keymapper/` 与 `patches/uwu/keymapper/` |
| 关联 | 旧实现文档 [20261114-volume-key-mapping.md](20261114-volume-key-mapping.md)、[音量/电源菜单](20261206-volume-panel-and-power-menu-prism.md) |

> 本文只记录 mcode 会话中的目标、调研结论和待决问题，不代表功能已实现。当前 `source/` 没有这条线的代码改动。

## 1. 用户目标

1. **实体键按压的屏幕反馈**：类似 iOS 按下物理键时，屏幕边缘“鼓出一块黑色”，像按键真的按进屏幕里；不是普通液态玻璃高光。
2. **高度可自定义的按键映射**：
   - 系统级、低功耗、**不使用无障碍服务**；
   - 支持**息屏状态下监听并执行**；
   - 参考 Key Mapper，融合 crDroid / EvolutionX 的按键映射能力；
   - 参考一加 Alert Slider 的三态 UI/动画，尽量包含其功能；
   - 映射配置可导出/导入；
   - 视觉部分可接入 Prism 引擎。

最终要求完整实现后编译 OTA。

## 2. 调研结论

| 方向 | 结论 |
|------|------|
| iOS 式“屏幕边缘鼓出”效果 | **没有找到高星、协议宽松的现成开源实现**；搜到的同类项目要么 GPL-3.0，要么依赖无障碍/Xposed；Kyant0/AndroidLiquidGlass（Apache-2.0，本地已有 `reference/upstreams/backdrop`）是液态玻璃渲染，不是该效果 |
| 一加 Alert Slider | `reference/upstreams/penguin/frameworks-base` 已有 `AlertSliderObserver`；RR/crDroid 的三态滑块 UI 为 Apache-2.0，可借鉴 |
| Key Mapper | 已定位 `keymapperorg/KeyMapper`，许可证与可复用范围**待逐一核对**；不能直接假定可搬 |
| crDroid / EvolutionX | 已拉取 Settings / framework 侧按键相关实现作对照，需继续核对补丁与资源 |
| 现有工程落点 | `PhoneWindowManager` 的 `interceptKeyBeforeQueueing` / `interceptKeyBeforeDispatching`、`SingleKeyGestureDetector`、`DeviceKeyHandler`、`patches/uwu/volume-power-prism`、旧文档 `20261114-volume-key-mapping.md` |
| Prism 接入 | Prism 引擎可提供视觉层，但按键拦截/息屏执行不能依赖 UI 层 |

## 3. 候选架构（草案，未定）

- **输入层**：`PhoneWindowManager` / `SingleKeyGestureDetector` 拦截，配合设备 `keylayout` 和内核 input；息屏用 `DeviceKeyHandler` 或独立 system service，避免无障碍。
- **配置层**：`uwuSettingsExt` 增加按键映射页；配置存 `Settings.Secure`/JSON，支持导出导入。
- **执行层**：动作注册表（快捷方式/Intent/Shell/广播/媒体键/手电筒等），带白名单和失败回退。
- **视觉层**：按压边缘反馈单独做 SystemUI overlay/着色器，可复用 Prism 的玻璃渲染基础；不把逻辑绑在视觉上。
- **滑块**：cerro 没有一加式三段硬件开关，需要确认是否只做软件三态磁贴/设置项，避免写死硬件假设。

## 4. 待决问题

1. “边缘鼓出”效果用自定义 shader/SystemUI overlay 还是 SurfaceControl 形变？性能与功耗预算未定。
2. 息屏监听由 `PhoneWindowManager` 还是独立 native/service 承担？是否会与现有 `volume-power-prism` 冲突？
3. Key Mapper / crDroid / EvoX 的许可证与代码复用边界。
4. cerro 无 Alert Slider 硬件时，三态 UI 是否只作为软件开关/磁贴。
5. 配置导出格式、导入校验和失败恢复。
6. 与 Prism 引擎的接口边界（只消费视觉，不反向依赖）。

## 5. 下一步

1. 先定效果实现路线和按键拦截层（等用户确认）；
2. 核对上游许可证，输出可复用文件清单；
3. 在 `docs/features/` 写完整移植设计后再改代码；
4. 实现后补 `patches/uwu/...` series、设置页和导出导入；
5. 编译与真机验收（息屏、锁屏、亮屏、失败回退）。

## 6. 搜索关键词

`KeyMapper`、`AlertSlider`、`SingleKeyGestureDetector`、`PhoneWindowManager`、`DeviceKeyHandler`、`keylayout`、`volume-key`、`key remap`。

## 7. 实现落点（2026-12-10）

- 系统侧：`frameworks/base/services/core/java/com/android/server/policy/AuroraKeyMapper.java`；
  `PhoneWindowManager.interceptKeyBeforeQueueing` 在 `isInjected` 判断后调用，命中规则返回 0 消费按键。
- 配置：`Settings.Secure.aurora_keymap` JSON，系统侧缓存 1s；应用通过 `WRITE_SECURE_SETTINGS` 写入。
- 应用：`vendor/auroraos/keymapper/`（`AuroraKeyMapper`），platform 签名、product 特权应用；
  含设置页、反馈悬浮层、三态警报滑块 QS 磁贴、JSON 导出/导入。
- 重放：`patches/uwu/keymapper/frameworks-base-keymapper.patch`、`scripts/apply-aurora-keymapper.sh`。
- 未验收：真机按键消费、息屏动作、反馈悬浮层权限、QS 磁贴、导出/导入。
