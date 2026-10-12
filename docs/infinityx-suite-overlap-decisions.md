# InfinityX 套件移植：重叠项（需你决定）

> Gboard：已从 `InfinityX_cerro_src/.../LatinImeGoogle.apk` 拷入 `devices/.../Gboard/gboard.apk`（包名 `com.google.android.inputmethod.latin`，与开机 Receiver 一致）。

## 已自动落地 / 不需你选

| 项 | 状态 |
|----|------|
| **Gboard (LatinImeGoogle)** | 已接入；`fetch-gboard-prebuilt.sh` 优先用 InfinityX APK；含 Hidden API allowlist |
| **Infinity QS + 亮度 + volume.dialog** | 已全量替换 Lunaris QS/亮度 |
| **系统动画 / QQ StrictMode** | `AURORA_INFINITY_*` 开关 |
| **actioncorner / smartpixel / ambientcue / applocker(SystemUI)** | 与 InfinityX **完全一致**，无需覆盖 |

## 请你决定（有改动或两侧都有定制）

回复例如：`动态岛=IX`、`边缘光=保留L`、`全部IX除了锁屏` 即可。

| 代号 | 功能 | Lunaris / Artist 现状 | InfinityX | 差异大致 |
|------|------|------------------------|-----------|----------|
| **动态岛** | AxDynamicBar | Singularity 有设置；SystemUI `axdynamicbar/` | 同名 | **多文件不同**；Artist 侧 settings 更长 |
| **边缘光** | EdgeLight | `edgelight/` + Singularity | 同名 | **全部 Kotlin 不同**；Artist View 更长 |
| **Pulse** | 音乐可视化 | `pulse/` + Singularity | 同名 | **6 文件不同** |
| **挖孔进度** | CutoutProgress | `cutoutprogress/` | 同名 | **轻微差异**（2 文件） |
| **音量面板** | Axion volume | `RESTORE_LUNARIS` 强制保留 Lunaris/`axion/volume`（触感） | Infinity 另有 volume.dialog（已同步） | **建议保留 Lunaris 触感**；已叠 Infinity volume.dialog |
| **电池条 / 空闲 / Logo / OnTheGo** | lunaris/ ↔ infinity/ | restore 白名单保留 Lunaris | Infinity 包名不同 | **建议保留 Lunaris**（省电/品牌相关） |
| **锁屏小部件** | Lockscreen widgets | Lunaris Java + **Avium** 锁屏 | Infinity 为 Kotlin | **建议保留 Avium**，勿 IX 覆盖 |
| **UDFPS** | 指纹图标 | `AURORA_UDFPS` Personalizations | InfinitySuite udfps 页 | **建议保留 Artist** |
| **QS 外观设置页** | scrim α / blur | Artist Personalizations QS 预设；无 Infinity 那页 | `qs_panel_appearance_settings.xml` | **可单独加页，不碰预设** |
| **自适应播放 / 流量监控 / 熄屏氛围** | 设置 UI | Singularity **仅有字符串**，缺 XML/Fragment | InfinitySuite 有完整页 | **建议移植设置页**（不换 SystemUI 运行时名） |
| **InfinitySuite 整包 App** | 设置入口 | Singularity + Artist Personalizations | `packages/apps/InfinitySuite` | **建议不整包植入**，按页并入 Singularity/Personalizations |

## 下一步（你拍板后我做）

1. 按你的表：SystemUI 目录 `rsync` InfinityX 覆盖 / 保留。  
2. 移植 InfinitySuite 独有设置页到 Singularity（adaptive playback、network traffic、ambient、可选 QS appearance）。  
3. 再跑 apply + SystemUI / 全量编译验证。
