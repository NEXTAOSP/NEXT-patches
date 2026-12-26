# KernelSU 早加载（`post-fs-data`）方案可行性调研与设计

- **日期**：2026-12-22
- **目标基线**：NEXTAOSP（VoltageOS 6.4 / Android 17，`source-voltageos/`）
- **补丁目录**：`patches/nextaosp/ksu-grant/`
- **应用脚本**：`scripts/apply-nextaosp-ksu-grant.sh`
- **前序参考**：[`20261001-kernelsu-system-grant.md`](20261001-kernelsu-system-grant.md)
- **核心约束**：不修补 `boot` / `init_boot`，不内置 GKI 内核，不做热切换/热重启；保留用户自由选择管理器的能力与 `/data/adb/modules`。

---

## 1. 背景：旧版晚加载为何触发春秋 4.6.2 检测

春秋 4.6.2 的两条本地判据（任一命中即报异常）：

1. **`getppid() > 5000`**
   - **代码级确认**：旧版 [aurora_ksu_grant.rc](../../vendor/auroraos/ksu-grant/aurora_ksu_grant.rc) 在 `on property:sys.boot_completed=1` 触发，此时 `zygote`、`system_server`、SystemUI 与各类服务已启动完毕，内核 PID 计数远超 5000。
   - 随后 [aurora_ksu_grant.sh](../../vendor/auroraos/ksu-grant/aurora_ksu_grant.sh) 默认执行 `$KSUD soft-reboot`（或回退 `ctl.restart zygote`），导致新的 `zygote` PID > 5000，其后所有 App 的 `getppid()` 必然 > 5000。
2. **`/proc/self/status` 中 `Seccomp: 0`**
   - **待真机确认**：正常由 `zygote` fork 出的 App 应为 `Seccomp: 2`。本会话未采集真机 `/proc/<pid>/status`，因此无法断定旧版为何或是否在当前设备触发 `Seccomp: 0`；早加载方案实机验收时必须同时核查此字段。

---

## 2. 可行性分析

### 2.1 `init` 启动时序（已源码核实）

在 `source-voltageos/system/core/rootdir/init.rc` 中：

- 第 586 行：`trigger post-fs-data`
- 第 592 行：`trigger zygote-start`
- 第 1135 行：`on zygote-start` 依次执行 `wait_for_prop odsign.verification.done 1`、`start statsd`、`start zygote`、`start zygote_secondary`

结论：在 `/system_ext/etc/init/aurora_ksu_grant.rc` 中通过 `on post-fs-data` 执行 `exec u:r:aurora_ksu_grant:s0 root root -- ...`，**确实可以在 `zygote` 首次启动前完成 `kernelsu.ko` 加载**。此时内核 PID 计数仍在数百至一千余量级，且**无需 `soft-reboot`**。

### 2.2 user 构建 `permissive` 域白名单（已源码核实）

VoltageOS 17 已内置 `backuptool` 的 user 构建 permissive 白名单：

- `system/sepolicy/Android.bp`（第 683、718、762 行：`precompiled_sepolicy_without_vendor`、`precompiled_sepolicy`、`sepolicy.recovery`）
- `system/sepolicy/build/soong/compat_cil.go`（第 171 行：`Permissive_domains_on_user_builds: []string{"backuptool"}`）

将 `"aurora_ksu_grant"` 加入上述 4 处，并在共享目录 `device/voltage/sepolicy/common/private/` 放置 `aurora_ksu_grant.te`、`aurora_ksu_prop.te` 与 `property_contexts`，即可在不修改单机设备树的情况下通用于 `cerro`、`waffle` 等机型。

`aurora_ksu_prop` 使用 `system_internal_prop(aurora_ksu_prop)`，第三方未信任应用无法读取 `sys.aurora.ksu.*`、`persist.sys.aurora.ksu.*`、`debug.aurora.ksu.*`。

### 2.3 FBE / `/data` 路径与无 `system_server` 限制（已核实）

在 `on post-fs-data` 阶段：

- `system_server` 尚未启动，**不能**调用 `cmd settings`、`settings get`、`content query`、`am broadcast`，也**不能**拉起任何加载遮罩 UI（如旧版 `AuroraKsuLoading`）。
- 仅依赖以下在 `post-fs-data` 可直接访问的持久化状态：
  - `persist.sys.aurora.ksu.grant_enabled`（缺省 `1`，`0` 表示关闭）
  - `persist.sys.aurora.ksu.kmi`（未设置时自动从 `uname -r` 推导，回退 `android14-6.1`）
  - `/data/misc/auroraos/manager_pkg`（所选管理器包名）
  - `/data/misc/auroraos/ksud`（预先提取自所选管理器 `lib/arm64/libksud.so` 的加载器）
- 所有状态文件通过 `chmod 777 /data/misc/auroraos`（`system:system`）及 `chcon u:object_r:system_data_file:s0` 确保兼容。

### 2.4 风险点与必须真机验证项

| 风险 | 说明 | 当前缓解措施 |
|------|------|--------------|
| **`exec` 同步阻塞卡第一屏** | `on post-fs-data` 中的 `exec` 为同步阻塞；若 `ksud late-load` 挂死，将阻塞 `zygote-start` | 使用 `timeout 25` 包裹 `ksud late-load`，失败或超时立即退出并放行开机 |
| **`ksud late-load` 对启动阶段的隐含假设** | 不同版本 KernelSU / SukiSU / KSU-Next 的 `ksud` 在 `late-load` 时可能尝试访问 binder、挂载模块或触发 `post-fs-data` 阶段脚本 | 需在 `waffle` / `cerro` 真机上实测具体管理器版本；确认不挂起、不重复触发阶段脚本 |
| **`Seccomp: 0` 仍可能出现** | 若问题来自特定 `ksud` / LKM 或模块本身而非 `soft-reboot`，仅提前加载未必能消除 | 真机实测加载前后的 `cat /proc/<app_pid>/status \| grep Seccomp` 与 `getppid()` |
| **`data` 上残留 GKI 修补状态** | 用户从 GKI 修补 `init_boot` 还原为原厂后，`/data/adb/ksu` 可能残留旧 symlink | 保留旧版 `sync_init_boot_patch_marker` 检测与清理逻辑（保留 `/data/adb/modules`） |
| **KMI 不匹配** | `waffle` / `cerro` 等机型内核版本不同时硬编码 `android14-6.1` 会失败 | 优先读取 `persist.sys.aurora.ksu.kmi`，否则按 `uname -r`（如 `6.1.*-android14*` → `android14-6.1`）自动解析 |
| **SELinux `neverallow` / `system_app` 写属性** | 部分构建配置下新增 `property_contexts` 需通过 `sepolicy_neverallows` 与 `compat_test` 检查 | 已按 `system_internal_prop` 与最小授权编写，编译时须验证 `sepolicy` 目标 |

> **结论**：从 AOSP/VoltageOS 架构和 SELinux 规则看，**方案可行**；但 `ksud late-load` 在 `post-fs-data` 阶段的行为、`timeout` 边界与 `Seccomp: 2` 保持情况属于**必须真机实测确认**的项目。

---

## 3. 架构设计（仅选项 1：无热切、无 `soft-reboot`）

```text
[用户操作]
  选管理器 / 切换管理器
    -> 写 /data/misc/auroraos/manager_pkg 与 persist.sys.aurora.ksu.grant_enabled=1
    -> setprop debug.aurora.ksu.grant.run stage
    -> aurora_ksu_grant.sh stage: 从所选包 /data/app/.../lib/arm64/libksud.so
       提取至 /data/misc/auroraos/ksud（镜像至 /data/adb/ksu/bin/ksud）
    -> 提示用户冷重启（不执行 unload，不执行 late-load，不执行 soft-reboot）

[冷重启 post-fs-data]
  init -> exec u:r:aurora_ksu_grant:s0 root root -- /system_ext/bin/aurora_ksu_grant.sh early
    1. 读取 persist.sys.aurora.ksu.grant_enabled；为 0 直接退出（status=disabled）
    2. 执行 init_boot 修补检测与还原后残留清理（保留 /data/adb/modules）
    3. 若模块已 live -> 仅刷新 selinux_hide（及支持的 avc_spoof），退出
    4. 若缺少 /data/misc/auroraos/manager_pkg 或 /data/misc/auroraos/ksud -> 跳过放行开机（status=not_staged）
    5. 校验 /proc/kallsyms 可读
    6. timeout 25 "$KSUD" late-load --allow-shell --kmi "$KMI" --package-name "$PKG"
    7. 有界轮询 kernelsu_is_live（最长 10s）
    8. 成功后写 /data/adb/ksu/aurora_crowned_pkg，启用并保存 selinux_hide / avc_spoof
    9. 恢复 kptr_restrict=2，直接退出 -> init 继续执行 zygote-start
```

### 相比旧版的删减

- 移除 `AuroraKsuLoading` 加载遮罩 App 与 `ActivityStarter` 禁启动/suspend/kill 锁窗补丁。
- 移除 `on property:sys.boot_completed=1` 自动加载与 `soft-reboot` / `ctl.restart zygote`。
- 移除运行时热切换管理器（`unload_kernelsu` → `late-load`）逻辑；切换管理器改为 **stage + 下次冷启生效**。

---

## 4. 接入位置

- `system/sepolicy/Android.bp`、`system/sepolicy/build/soong/compat_cil.go`：`permissive_domains_on_user_builds` 加入 `"aurora_ksu_grant"`
- `device/voltage/sepolicy/common/private/aurora_ksu_grant.te`
- `device/voltage/sepolicy/common/private/aurora_ksu_prop.te`
- `device/voltage/sepolicy/common/private/property_contexts`（追加 `sys.aurora.ksu.*`、`persist.sys.aurora.ksu.*`、`debug.aurora.ksu.*`）
- `vendor/voltage/prebuilt/common/etc/init/aurora_ksu_grant.rc` → `system_ext/etc/init/aurora_ksu_grant.rc`
- `vendor/voltage/prebuilt/common/bin/aurora_ksu_grant.sh` → `system_ext/bin/aurora_ksu_grant.sh`
- `vendor/voltage/config/common.mk`：追加 `PRODUCT_COPY_FILES`

## 5. 待办与验收清单

- [ ] **Powerhub 设置页接入**（后续独立补丁）：管理器列表单选、总开关、触发 `stage` 并提示重启、展示 `sys.aurora.ksu.grant.status`。
- [ ] **编译验证**：`mka precompiled_sepolicy sepolicy_neverallows` + 整包编译（`user` 构建）。
- [ ] **真机验证（逐机型）**：
  - [ ] 关闭开关（`persist.sys.aurora.ksu.grant_enabled=0`）→ 重启后模块未加载，状态 `disabled`。
  - [ ] 首次 stage（指定管理器包名触发 `debug.aurora.ksu.grant.run=stage`）→ `/data/misc/auroraos/ksud` 就绪，当次不加载、不重启。
  - [ ] 冷启早加载 → 检查 `logcat -s aurora_ksu_grant`、`ksud debug version`、`/data/adb/ksu/log/late-load.out`。
  - [ ] 进程特征核查：春秋 4.6.2 实测 + `cat /proc/<app_pid>/status | grep -E 'PPid|Seccomp'`（确认 `PPid < 5000` 且 `Seccomp: 2`）。
  - [ ] 切换管理器 → `stage` 新包名并冷启 → 模块生效且 `/data/adb/modules` 保留。
  - [ ] 异常容错：删除 `/data/misc/auroraos/ksud` 或写错 KMI → 不卡开机，`status` 正确记录 `not_staged` / `late_load_fail`。


## 6. 管理器识别与切换修复（2026-12-24）

Powerhub 早加载页和 `aurora_ksu_grant.sh` 最初只查找固定文件名 `libksud.so`，并按包名 glob 取第一个匹配目录。核对上游源码后确认以下会造成“只认 ReSukiSU”的链路：

1. **SukiSU Nova 改名 daemon**：Nova v3.0.0 的 manager APK 会按构建随机化 ksud 与 JNI 库名（`lib<random>.so`，见 SukiSU-Nova/SukiSU-Nova PR #1009），不再提供 `libksud.so`。原 UI 的 `hasLibKsud()` 因此把 Nova 判为“无 ksud”，管理器列表里看不到。
2. **FinaSU 改装包使用 `libsud.so`**：FinaSU 官方 APK 仍使用 `libksud.so`，但已见改装包把 daemon 命名为 `libsud.so`（Shark-en #122）；固定名检测会漏检，stage 也会直接失败。
3. **stage 失败留下旧加载器**：旧逻辑 stage 失败时不清除 `/data/misc/auroraos/ksud`。切换到新管理器时若 stage 失败，下一次冷启仍会用**上一个管理器**的 ksud + 新包名执行 late-load，实际加载的仍是旧管理器的模块；表现就是“选谁都没用，只有原来的管理器正常”。
4. **stale `/data/app` 目录**：按包名 glob 取第一个 `lib/arm64` 可能在管理器更新后选到旧版本目录，ksud 与管理器 UAPI 不一致。

本次修改：

- `KsuEarlyLoadFragment`：保留常规 `libksud.so` 检测，增加 `libsud.so`；对已知管理器包（ReSukiSU/BakaSU、SukiSU Ultra/Nova、FinaSU、KernelSU、SuperManager）直接列入候选，由脚本解析实际 daemon；移除“没有候选时列出全部用户应用”的兜底，避免把非管理器应用显示为“已识别”；选择时把当前 `ApplicationInfo.nativeLibraryDir` 写入 `/data/misc/auroraos/manager_lib`。
- `aurora_ksu_grant.sh`：stage 优先使用 `manager_lib` 指定的当前 native 目录，否则在 `/data/app` 中选**最新**匹配目录；先在目录内找 `libksud.so`/`libsud.so`，再按 `userspace/ksud/src` 标记找随机命名的 ksud，最后才用 ≥1 MiB 的最大 `.so` 兜底；成功时记录 `/data/misc/auroraos/staged_pkg`。
- stage 失败会删除已暂存 ksud 与 `staged_pkg`，不再把旧加载器留给下一次启动。
- 早加载前校验 `staged_pkg` 与当前 `manager_pkg` 一致；不一致时拒绝加载并记 `stale_staged`，Powerhub 状态页显示为早加载失败。旧版本没有 `staged_pkg` 时，从已暂存 ksud 内的管理器包名（如 `me.yuki.fina`、`com.sukisu.nova`、`com.resukisu.resukisu`）推断归属，同样拒绝选错加载器。
- 重复操作改用 `stage`/`stage2`、`clear`/`clear2` 交替写属性，避免 `set("")` 后立即 `set("stage")` 被属性服务合并时漏触发 init 的 property trigger；rc 同时保留原值触发以兼容手动 setprop。
- Powerhub 读取管理器包名时增加 `/data/misc/auroraos/manager_pkg` 文件回退。

验证（2026-12-24，静态/脚本级）：

- `sh -n` 通过；用临时 `/data/app` 目录模拟 Nova 随机名、FinaSU `libsud.so`、ReSukiSU `libksud.so` 与 `manager_lib` 精确目录，均解析到正确 daemon。
- 真机切换（Nova/FinaSU/ReSukiSU × cerro/waffle）待连接设备后验收；若 FinaSU 模块已 loaded 但管理器首页仍无驱动，优先检查 APK 签名是否被改装（官方签名固定为 `me.yuki.fina` 发布密钥），以及 UI 是否有 `late_load_fail` / `stale_staged`。

### 真机排查命令

```sh
getprop sys.aurora.ksu.grant.status
getprop persist.sys.aurora.ksu.manager_pkg
cat /data/misc/auroraos/staged_pkg
cat /data/misc/auroraos/manager_lib
cat /data/adb/ksu/log/late-load.out
logcat -s aurora_ksu_grant
```
