# 优化 5G 信号显示

| 项 | 内容 |
|----|------|
| 状态 | 已接入 apply 链 |
| 日期 | 2026-08-30 |
| 开关 | `AURORA_NR_SIGNAL_DISPLAY=1` |
| 上游基线 | VoltageOS 17（`source/`） |

## 1. 用户能看到什么

- **设置 → AuroraAOSP Plus! → 优化 5G 信号显示**（默认开）。
- 开：状态栏 5G 格按努比亚一类 SSRSRP 阈值 **−105 / −95 / −85 / −75 dBm**（满格约 −75，不必到 AOSP 的 −65）。
- 关：AOSP/运营商默认 **−110 / −90 / −80 / −65**。
- 不改射频功率、不改实际 RSRP，只改格数。只动 NR（`CellSignalStrengthNr`）。NSA 若运营商配置「用 LTE 当主格」则仍看 LTE 阈值。

## 2. 为什么做成补丁

`CellSignalStrengthNr` 在 `frameworks/base`，sync 会丢。Plus 开关在 Personalizations。

## 3. 真相源与 apply

| 角色 | 路径 |
|------|------|
| 框架补丁 | `vendor/auroraos/telephony/patches/patch_nr_signal_display.py` |
| Plus 开关 | `vendor/auroraos/personalizations/res/xml/aurora_features_dashboard.xml` |
| apply | `scripts/apply-aurora-nr-signal.sh`（须在 `apply-aurora-system.sh` 之后） |
| 开关文件 | `docs/aurora-patch-toggles.md` → `AURORA_NR_SIGNAL_DISPLAY` |

```bash
bash scripts/apply-all.sh
```

幂等：MARKER `AuroraOS: nr signal display`；dashboard key `aurora_nr_signal_display`。

## 4. AOSP 落点

| 路径 | 改动 | 说明 |
|------|------|------|
| `frameworks/base/telephony/.../CellSignalStrengthNr.java` | python | `updateLevel` 末段覆盖 RSRP 阈值，并只用 SSRSRP 画格 |
| `Settings/Personalizations/.../aurora_features_dashboard.xml` | 拷贝/插入 | `SystemSettingSwitchPreference` |

不要改：modem、CarrierConfig XML 整表、LTE `CellSignalStrengthLte`（除非以后 NSA 主格仍偏严）。

## 5. 实现要点

- `Settings.System` key：`aurora_nr_signal_display`，默认 1。
- 读设置用 `ActivityThread.currentApplication()`（与 `CellLocation` 相同）。
- 阈值对照：AOSP GREAT=−65 接近「基站旁」；努比亚/ZTE 常见 overlay 为 −105/−95/−85/−75（满格落在「良好」）。1 格仍从约 −105 起，低于 −110 仍接近无信号。
- 开开关时 `mParametersUseForLevel = USE_SSRSRP`，避免 RSRQ/SINR 的 `min()` 把格数钉死。

## 6. 上游更新后怎么做

1. `bash scripts/apply-all.sh`
2. `updateLevel` 里 `ssRsrpLevel = SignalStrength.INVALID` 锚点漂了就改 python
3. 记 `docs/TROUBLESHOOTING.md`

## 7. 验证

- Plus 有开关且默认开
- `adb shell settings get system aurora_nr_signal_display` 为 1
- 同一 RSRP（例如 −80）开时格数应多于关时
- 关开关后应回到更苛刻的 AOSP 格

## 8. 搜索关键词

`AuroraOS: nr signal display`、`aurora_nr_signal_display`、`KEY_5G_NR_SSRSRP_THRESHOLDS_INT_ARRAY`、`CellSignalStrengthNr`

## 9. 相关文档

- `docs/TROUBLESHOOTING.md`：2026-08-30 优化 5G 信号显示
