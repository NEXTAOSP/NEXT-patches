# 春秋检测「找到了Fgetpriority」与「隐藏应用列表」完整过滤修复

Date: 2026-12-22
Target: `source-voltageos` (`bionic` + `frameworks/base`)
Status: 根因已定位，源码修复待编译与真机复测

---

## 1. 「找到了Fgetpriority」根因与修复

### 1.1 现象与检测方式
春秋检测报告「找到了Fgetpriority」。官方文档说明其通过两个隔离服务进程：
- `:fgp_probe`（`FgpPriorityProbeService`，基于 Messenger）
- `:fgetpriority_probe`（`FgetpriorityProbeService`，基于裸 Binder `onTransact`）

跨进程调用 `getpriority` / `fgetpriority` 获取调度优先级（nice 值）与进程组状态，识别异常返回值或优先级偏移，并建议更换为 HMA UID Fake。

### 1.2 源码根因
在 [getpriority.cpp](file:///data/AuroraAOSP/source-voltageos/bionic/libc/bionic/getpriority.cpp) 与 [custom_rom_hide.cpp](file:///data/AuroraAOSP/source-voltageos/bionic/libc/bionic/custom_rom_hide.cpp#L1404-L1412) 中：
- `getpriority()` 接入了 `custom_rom_hide_should_hide_priority(which, who)`，返回 `true` 时直接伪造 `errno = ESRCH; return -1;`。
- `custom_rom_hide_should_hide_priority()` **未检查任何 hide 位掩码**，对所有普通应用进程查询其他应用 UID（`PRIO_USER`）一律无条件返回 `ESRCH`。
- 这导致 `:fgp_probe` / `:fgetpriority_probe` 在探测已知存活应用 UID 时拿到异常 `ESRCH`，直接命中「找到了Fgetpriority」。

### 1.3 修复方案
- 恢复 `bionic/libc/bionic/getpriority.cpp` 为 AOSP 原生实现（移除 `custom_rom_hide_should_hide_priority` 拦截，不再在 libc 层伪造 `ESRCH`）。
- 将 `custom_rom_hide_should_hide_priority()` 改为默认返回 `false`（保留函数符号避免 ABI/头文件断链，后续若需清理可连同 `0001-bionic-per-app-env-hide-bitmask.patch` 同步移除）。
- 若真机仍需隐藏存活应用 UID 探测，按春秋文档建议在用户态使用 HMA / HMA-OSS UID Fake，而不在系统 libc 强行篡改 `getpriority`。

---

## 2. 「检测到隐藏应用列表」（`intent` / `intent-profile` / `receiver` 泄漏）根因与修复

### 2.1 现象
实机测试发现：
- 隐藏前：`com.sukisu.ultra [gpi,intent,intent-profile,pm,receiver]`
- 隐藏后：`com.sukisu.ultra [intent,intent-profile,receiver]`
- 若不隐藏（直接被检出 `com.sukisu.ultra`），则不报「检测到隐藏应用列表」。

这证明隐藏应用列表只拦住了 `gpi`（`getPackageInfo`）和 `pm`（`getInstalledPackages` / `getApplicationInfo`），但 **`intent`、`intent-profile`、`receiver`** 三个查询通道全部泄漏，导致检测器通过跨通道差异判定存在隐藏应用列表。

### 2.2 全通道调用链排查（`ComputerEngine.java` / `ResolveIntentHelper.java`）

| 检测通道 | 入口 / 处理方法 | 原先过滤调用 | 是否走 `HideAppListCache` |
| :--- | :--- | :--- | :--- |
| `gpi` (`getPackageInfo`) | `ComputerEngine.getPackageInfoInternalBody` | `shouldFilterApplication(...)` | 是 |
| `pm` (`getInstalledPackages` / `getApplicationInfo`) | `ComputerEngine.recreatePackageList` / `shouldFilterApplication` | `HideAppListCache` + `shouldFilterApplication(...)` | 是 |
| `receiver` (显式组件) | `ComputerEngine.getReceiverInfo` | `shouldFilterApplication(...)` | 是 |
| `provider` | `ResolveIntentHelper.applyPostContentProviderResolutionFilter` | `computer.shouldFilterApplication(...)` | 是 |
| `intent` (隐式 Activity) | `ComputerEngine.applyPostResolutionFilter` (L1562) | **`mAppsFilter.shouldFilterApplication(...)`** | **否（泄漏）** |
| `intent-profile` (Launcher/Main Intent) | `LauncherAppsService.queryIntentLauncherActivities` → `queryIntentActivitiesInternal` → `applyPostResolutionFilter` (L1562) | **`mAppsFilter.shouldFilterApplication(...)`** | **否（泄漏）** |
| `receiver` (隐式/按包名 BroadcastReceiver) | `ResolveIntentHelper.queryIntentReceiversInternal` → `ComputerEngine.applyPostResolutionFilter` (L1562) | **`mAppsFilter.shouldFilterApplication(...)`** | **否（泄漏）** |
| `service` (隐式 Service) | `ComputerEngine.applyPostServiceResolutionFilter` (L1596) | **`mAppsFilter.shouldFilterApplication(...)`** | **否（泄漏）** |

此外，`getPackagesForUidInternalBody` 已走 `shouldFilterApplication(...)`，`queryIntentActivitiesInternal` 显式组件分支（L739）也已走 `shouldFilterApplication(...)`。

### 2.3 修复方案
在 `frameworks/base/services/core/java/com/android/server/pm/ComputerEngine.java` 中：
1. `applyPostResolutionFilter`（L1562）：
   - 将 `!mAppsFilter.shouldFilterApplication(this, filterCallingUid, callingSetting, resolvedSetting, userId)` 改为 `!shouldFilterApplication(resolvedSetting, filterCallingUid, userId)`（同时清理不再使用的局部变量 `callingSetting`）。
   - 该改动一次补齐 **`intent`**、**`intent-profile`**、**`receiver`** 全部隐式与按包名查询通道，且同步让 `AxSandbox` 的隐藏策略在后置过滤阶段生效。
2. `applyPostServiceResolutionFilter`（L1596）：
   - 将 `!mAppsFilter.shouldFilterApplication(this, filterCallingUid, callingSetting, resolvedSetting, userId)` 改为 `!shouldFilterApplication(resolvedSetting, filterCallingUid, userId)`。
   - 补齐隐式 **`service`** 查询通道。

`ComputerEngine.shouldFilterApplication(resolvedSetting, filterCallingUid, userId)` 内部会依次执行：
1. `axSandboxIsAppDetached` / `axSandboxShouldHideFromCaller`
2. `shouldFilterApplicationCustom`（含 `isCallerSameApp` / `isCallerSystem` / `isCallerHome` / `voltageIsCallerIsolated` 豁免与 `HideAppListCache.shouldHide(packageName)`）
3. Instant App / Archived / Uninstalled 规则
4. `mAppsFilter.shouldFilterApplication(...)`

因此不会丢失任何原有 AOSP `AppsFilter` 语义，也不会破坏调用方豁免（系统/root/shell/默认桌面/应用自身）。

---

## 3. 验证计划
- 核对 `bionic` 与 `frameworks/base` 的 `git diff`。
- 后续按设备流程编译 `libc` / `services`（或完整刷机包）并上机复测春秋检测：
  1. 确认不再报「找到了Fgetpriority」。
  2. 将 `com.sukisu.ultra` 加入隐藏应用列表，确认 `gpi, intent, intent-profile, pm, receiver` 五项全部隐藏。
  3. 确认不再报「检测到隐藏应用列表」。
  4. 清空隐藏名单后确认恢复正常可见，默认桌面与系统应用不受影响。
