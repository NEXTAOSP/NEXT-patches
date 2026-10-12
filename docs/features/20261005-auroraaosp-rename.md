# AuroraAOSP 全量改名

| 项 | 内容 |
|----|------|
| 状态 | 进行中（真相源改名；需 apply + 重编 Settings/SystemUI/privexec/KSU 加载窗） |
| 日期 | 2026-10-05 |
| 开关 | `AURORA_*`（旧名 `PLASMA_*` 由 compat symlink 仍可读一轮） |
| 上游基线 | VoltageOS 17（`source/`） |

## 映射

| 旧 | 新 | 依赖 / 漏改后果 |
|----|----|----------------|
| 用户可见 **PlasmaAOSP** | **AuroraAOSP** | SetupWizard、Plus 标题、关于/版本、Launcher 名、PSA。漏改则混名 |
| **PlasmaOS** 注释/MARKER | **AuroraOS** | apply 幂等检测。只改 vendor 不改 `source/` 已打补丁处 → 重复打补丁 |
| `vendor/plasmaos/` | `vendor/auroraos/` | 全部 apply / inherit-product。漏改 → apply 找不到真相源 |
| `PLASMA_*` 开关 | `AURORA_*` | `docs/aurora-patch-toggles.md` + `load-aurora-patch-toggles.sh` + apply 链 |
| `org.plasmaos.privexec` | `org.auroraos.privexec` | Manifest、authority、permission、`original-package`、privapp、sepolicy、SystemUI stealth、Settings 排除、`plasma_privexec.sh`、InstallerX Shizuku 指向。漏一处 → 授权器 binder/权限/隐藏全挂 |
| `org.plasmaos.ksuloading` | `org.auroraos.ksuloading` | Manifest、whitelist、ActivityStarter 白名单、`SELF_PKG`。漏改 → 加载窗被 suspend 或拦启动 |
| `org.plasmaos.dolby`（idle 列表） | `org.auroraos.dolby` | 仅常量；无独立 APK 则无运行时影响 |
| `persist.sys.plasma.*` / `sys.plasma.*` | `persist.sys.aurora.*` / `sys.aurora.*` | grant/lockdown/loading/manager。脏刷旧 persist 会丢；grant 应回读旧键 |
| Settings `plasma_ksu_*` | `aurora_ksu_*` | SettingsProvider proto、grant `strings` 解析、drop-file。漏改 → 选了管理器开机仍用旧包 |
| `/data/misc/plasmaos` | `/data/misc/auroraos` | grant drop 文件 |
| `/system_ext/bin/plasma_ksu_grant.sh` + sepolicy `plasma_ksu_grant` | `aurora_ksu_grant` | init rc、`.te`、file_contexts。漏改 → init 转域失败 |
| `plasma_privexec` init 服务 | `aurora_privexec` | rc service 名、stop/start。漏改 → 授权器不拉起 |
| Soong `PlasmaPrivexec` / `PlasmaKsuLoading` / `PlasmaOsNetworkStackOverlay` / `PlasmaThermalProfiles` | `Aurora*` | PRODUCT_PACKAGES + Android.bp |
| Java `PlasmaOs*` / `PlasmaKsu*` | `AuroraOs*` / `AuroraKsu*` | Settings Personalizations 类名与文件名必须同步 |
| `scripts/apply-plasma-*.sh` | `apply-aurora-*.sh` | `apply-cerro-lunaris-build.sh` / validate / pack-reinstall |
| `ro.plasmaaosp.*` / `ro.plasma.build.status` | `ro.auroraaosp.*` / `ro.aurora.build.status` | branding.mk + About 读 prop |
| `devices/.../plasma_branding.mk` 等 | `aurora_branding.mk` | voltage_cerro inherit |

## 故意不改

- `backups/`、`source-lunaris/`、`source-ascp/`、`reference/`（历史/对照）
- Alpha 主题 **AuroraSignal / AuroraWiFi**（本来就叫 Aurora）
- `CERRO_*` 设备开关
- `com.android.systemui` / `com.android.settings` / `com.custom.settings` 包名
- VoltageOS 上游产品名 `voltage_cerro`（lunch 仍用这个，避免整树产品重配）

## 脏刷注意

已装机上的 `settings` / persist 仍是旧 key。grant 脚本对新旧 key 都读。InstallerX 必须按新 Shizuku 包名重编。
