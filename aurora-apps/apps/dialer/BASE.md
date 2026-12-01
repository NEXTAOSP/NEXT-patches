# dialer — 电话（M3 Expressive 悬浮毛玻璃底栏）

| 项 | 内容 |
|----|------|
| 基座 | **VoltageOS packages_apps_Dialer**（随 `source/` 树构建，不走 Gradle clone） |
| 方式 | 树内补丁：`vendor/plasmaos/dialer-expressive/` + `scripts/apply-aurora-dialer-expressive.sh` |
| 开关 | `AURORA_DIALER_EXPRESSIVE=1` |
| 详见 | `docs/features/20261008-dialer-expressive.md`（架构/重放/验证清单全在那） |

要点：电话引擎/IMS/VT 零改动；BottomNavBar 换 Compose material3（树内 1.5.0-alpha16）
+ 自研快照式实时模糊底衬（Haze 不在树内 prebuilts）；玻璃四滑杆在 设置>显示选项，
与音乐应用语义一致；模糊=0 时切实底。重编 `mka Dialer`。
