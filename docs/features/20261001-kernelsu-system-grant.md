# KernelSU 系统授权（替代越狱 CVE 提权段）

| 项 | 值 |
|----|-----|
| 开关 | `AURORA_KSU_GRANT=1` |
| 真相源 | `vendor/auroraos/ksu-grant/` |
| apply | `scripts/apply-aurora-ksu-grant.sh`（经 `apply-cerro-lunaris-build.sh`） |
| 流程对照 | **必读** [`20261001-kernelsu-jailbreak-flow-research.md`](20261001-kernelsu-jailbreak-flow-research.md)（GhostLock / DFRoot） |
| 与内核关系 | **不**刷 boot/init_boot、**不**内嵌 CVE；只替代越狱链路里的「提权 + 放宽」两段，装模块仍走 `ksud late-load` |

## 目标

对照 GhostLock / DFRoot 的越狱流水线：

`提权 → SELinux 放宽（或等价能力）→ ksud late-load 装 kernelsu.ko → 恢复 / 可选 soft-reboot`

本功能用 **init 正规能力** 替代 CVE 提权与「借漏洞 LKM 打 permissive」，最终仍调用同一套 `ksud late-load`。

成功标准：`status` 经 `module_live` 落到 `soft_reboot_ok`（或关软重启时的 `done_no_soft_reboot`）；logcat 见 `using manager libksud`、`kernelsu.ko loaded successfully`、`selinux_hide enabled`。  
**注意**：live 判据是 `/sys/module/kernelsu` 或 `ksud debug version != 0`（**不能**只看残留 `busybox`）。开机：未 live → late-load → 软重启一次；已 live **且** crowned 包名等于 Settings 所选 Manager → 只刷 `selinux_hide`、不再软重启。若 Settings 选了另一个 Manager（SukiSU / KernelSU / ksunext），则 `ksud unload`（**不要** `uninstall`）后用新 Manager `libksud` 再 late-load（并写 `/data/adb/ksu/aurora_crowned_pkg`）。检测顺序：`settings get` / `content query` / xml / drop-file，**最后**才是 persist。Hunter `KERNELSU_EXCLUSIVE_CONTEXT` 靠 `selinux_hide`（需 save + 那次软重启挂钩）。

## 加载页与禁启动（美观 + 安全）

未 live 的晚加载窗口：

| Prop | 含义 |
|------|------|
| `sys.aurora.ksu.loading=1` | `AuroraKsuLoading` 全屏：所选 Manager 图标 + 三点动画；**不盖住 Keyguard**（可先解锁解密 CE） |
| `sys.aurora.ksu.lockdown=1` | 加载窗硬锁定：`ActivityStarter` 拒启 + `setPackagesSuspended` + **force-stop / `kill -9`**（白名单：Manager + `org.auroraos.ksuloading`） |
| `sys.aurora.ksu.allow_pkg` | Manager 包名 |

加载窗内**不允许**第三方后台存活或新启：grant 在 late-load 前同步杀一遍；`AuroraKsuLoading` 在 `lockdown=1` 期间每秒再 `forceStopPackage`。  
**解冻只在 `lockdown=0`**（late-load 成功清窗 / `already_loaded` 的 sticky heal / `clear_lockdown` one-shot）。软重启前必须先清 lockdown，否则 prop 残留会把应用一直冻住。  
调试：`setprop debug.aurora.ksu.grant.run freeze_test`（杀窗约 3s 后自动清）；卡住时 `…=clear_lockdown`。

## Settings 页面

路径：**设置 → 系统 → 安装与调试 → KernelSU 系统晚加载**

| UI | 存储 |
|----|------|
| 启用系统晚加载 root（总开关，默认开） | `Settings.System` `aurora_ksu_grant_enabled` → `persist.sys.aurora.ksu.grant_enabled` |
| 管理器（应用列表单选） | `aurora_ksu_manager_pkg` + drop-file `/data/system/users/0/aurora_ksu_manager_pkg` + `sys.aurora.ksu.manager_pkg`。晚加载**只用**该包 `/data/app/…/lib/arm64/libksud.so` 拷到 `/data/adb/ksu/bin/ksud`（**不**预装 `/system_ext/bin/ksud`） |
| 授权后 1 秒软重启（默认开） | `aurora_ksu_soft_reboot`；**仅首次 late-load 成功**时 soft-reboot；`already_loaded` 绝不再软重启（防 boot_completed 死循环） |
| 立即授权并晚加载 | 写 `debug.plasma.ksu.grant.run`；成功后 `ksud feature set selinux_hide 1` + `feature save`（压 Hunter `KERNELSU_EXCLUSIVE_CONTEXT`） |
| 最近状态 | 读 `debug.plasma.ksu.grant.status`；点授权后设置页轮询 ~40s |

总开关=0 时脚本直接 `status=disabled`，开机/按钮都不装模块。

## 触发与状态

| 方式 | 行为 |
|------|------|
| 开机 / 按钮 | `aurora_ksu_grant.rc`：`write kptr_restrict 0` → `exec u:r:aurora_ksu_grant`（**permissive 域**，与 Voltage `backuptool` 同套路）→ 恢复 kptr。**禁止**在 rc 里写死 `soft_reboot=0`。`write selinuxfs enforce` 无效：撞 `neverallow * kernel:security setenforce`。user 白名单见 `system/sepolicy/Android.bp` 与 `build/soong/compat_cil.go` 的 `permissive_domains_on_user_builds`（compat_test 硬编码列表，见 `patch_sepolicy_android_bp.py`） |
| Settings 页面按钮 | `aurora_ksu_grant_pending=1` + `debug.plasma.ksu.grant.run=<token>` |
| 状态 prop | `disabled` / `missing_ksud` / `need_permissive_ctx` / `module_live` / `late_load_fail` / `done_no_soft_reboot` / … |
| 软重启 | 成功后清 lockdown → `sleep 1` → soft-reboot（**默认开**）；loading 页保持到重启前 |

## 文件

| 路径 | 说明 |
|------|------|
| `vendor/auroraos/ksu-grant/aurora_ksu_grant.sh` | B→C→断言→E |
| `vendor/auroraos/ksu-grant/aurora_ksu_grant.rc` | init 触发 |
| `vendor/auroraos/ksu-grant/loading/` | `AuroraKsuLoading` 加载页 + suspend |
| `vendor/auroraos/ksu-grant/patches/patch_activity_starter_ksu_lockdown.py` | AMS 禁启动 |
| `vendor/auroraos/ksu-grant/settings/…/AuroraKsuGrantFragment.java` | 设置页 |
| `vendor/auroraos/ksu-grant/settings/…/AuroraKsuManagerPickerSettings.kt` | 管理器单选列表 |
| `vendor/auroraos/ksu-grant/patches/patch_settings_ksu_grant.py` | SettingsGateway 注册 |

## 验证

1. 关总开关 → 触发 → status=`disabled`
2. 开总开关 + 列表选 Manager → prop 有包名 → late-load 优先用该包 `libksud.so`（log：`using manager libksud`）
3. 点授权 → 先杀/冻 uid≥10000 → late-load → `selinux_hide=1` → 默认约 1s soft-reboot
4. 无 Manager `libksud` 时用 `/data/adb/ksu/bin/ksud`（adb 从管理器拷出的）；**不再**带系统内置 ksud
5. Hunter `KERNELSU_EXCLUSIVE_CONTEXT`：确认 `ksud feature get selinux_hide` 为 enabled；必要时再软重启一次后复测

## 禁止

- 为测通路刷 `init_boot` / 嵌入 GhostLock·DirtyFrag payload
- 在 shell 域假装 `setenforce 0` 成功后继续报 `late_load_ok`

## init_boot 修补标记（还原原厂后清残留）

- 检测当前槽 `init_boot`/`boot` 是否含 `sevenk.ko` / `kernelsu.ko` / `7kimisupatched_`
- **已修补** → 写 `/data/misc/auroraos/ksu_initboot_patched`（在 data 上，还原 init_boot 后仍在）
- **未修补 + 模块未 live**，且满足其一 → 删 `/data/adb/ksu`、`/data/adb/ksud`（**保留 modules**），再清标记：
  1. 有上述标记（正规路径）
  2. `/data/adb/ksu` 仍是 symlink（管理器 GKI 残留布局；覆盖「还原前从未跑过 grant」）
- **未修补 + 条件成立 + 模块已 live** → 只清标记，不碰 data
- late-load 的 `ksud` 从 `/data/misc/auroraos/ksud` 执行（避开 `/data/adb` 上残留的 `ksu_file` 标签）

## 与 privexec

不依赖 Shizuku。`privexec` 仍给 InstallerX。**不要**在 `aurora_privexec.rc` 里用 shell 域 `exec_background` 再跑 grant（会跟 init wrap 抢、且读不了 kallsyms）。勿为消症状关 `AURORA_PRIVEXEC`。
