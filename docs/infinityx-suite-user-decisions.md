# InfinityX 套件 — 用户决定（2026-07-08）

| 项 | 决定 | 落地状态 |
|----|------|----------|
| 动态岛 AxDynamicBar | **互补**：Lunaris music pill / 波形 seekbar + Infinity `MediaSessionTrackHelper`、媒体进度、shuffle | 已 |
| 挖孔进度 CutoutProgress | **InfinityX** | 已同步 |
| 充电「灵动岛式」展开 | 无 AlphaDroid；用 **AxDynamicBar `ChargingExpanded`** | 已（与 IX 相同） |
| 边缘光 / Pulse | **保留 Lunaris** | 不覆盖 |
| 模糊 | **保留 Lunaris** | restore 白名单已加 blur 相关路径 |
| USB 模式页 | **保留 Lunaris** | 不覆盖 |
| 桌面提示语/彩蛋 | **不删** | 已恢复：`Launcher3` `quickspace_psa_*`（Abysscentt/喵财/AuroraAOSP…）；固化在 `vendor/auroraos/launcher3/patches/apply_quickspace_psa.py` |
| Infinity 字体 | **全部导入** | 已 + `apply-aurora-infinityx-fonts.sh` |
| Infinity 锁屏时钟 | **并入**超集 | 已追加 `keyguard_clock_none`（index 90） |
| 自适应播放 / 网速监视 | 按推荐补页 + 框架 | 已 |

## AOD「约 5 秒后频闪」（重要纠正）

**现象**（用户说明 / 2026-06-29 实测日志）：开启永久熄屏显示 → 按电源键 → 约 4–5 秒丝滑假熄屏/过渡 → 之后进省电待机；Lunaris 面板进硬件 `STATE_DOZE`（LTPO 极低刷新），肉眼/相机可见频闪；InfinityX 同场景不闪。

**正确原因**：`DozeScreenState.ENTER_DOZE_DELAY = 4000` 后应用硬件 `Display.STATE_DOZE`，**不是** `DozeAodScreenOffTimeout`（burn-in 亮屏超时，默认 0=关闭）。

**修复（已恢复，勿再误当成 timeout）**：

- `Settings.Secure.AOD_POWER_SAVE_MODE`（`aod_power_save_mode`）
- Singularity → 环境显示 → **息屏显示省电模式**
  - **开（默认）**：硬件 DOZE，省电，可能频闪
  - **关**：`DozeScreenStatePreventingAdapter` 把 DOZE 映成 ON（防频闪，更耗电）
- `DozeParameters.getDisplayStateSupported()` = 资源 `doze_display_state_supported` **且** 省电模式开

```bash
# 防频闪（关省电）— 接近你描述的 Infinity 体感
adb shell settings put secure aod_power_save_mode 0
# 恢复硬件低刷省电
adb shell settings put secure aod_power_save_mode 1
```

改完后请再按一次电源键重新进 AOD。完整生效需刷带 Settings 新 key 的包（framework + SystemUI + Singularity）。

`DozeAodScreenOffTimeout` 仍可作为可选「亮 N 秒后关面板」功能保留，与频闪无关。

## 阻塞项

1. AlphaDroid 源码路径（专属充电岛）
2. 桌面提示语/彩蛋具体文件
3. Infinity 为何同机 `doze_display_state_supported=true` 仍不闪：可能 redraw/厂商侧差异；Artist 侧以 `aod_power_save_mode=0` 对齐无闪体验
