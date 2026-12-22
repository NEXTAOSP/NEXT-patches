# NEXTAOSP 系统级 VPN 透明代理接管与逐应用 VPN 隐藏设计（方案 A）

- **日期**：2026-12-22
- **基线**：VoltageOS 6.4 / Android 17（`source-voltageos/`，APEX `com.android.tethering.capex` 源码联编）
- **背景与合规目标**：
  - 原 `AuroraProxy` 方案内置 Mihomo / FlClash 相关组件，受 **GPL-3.0** 协议约束（传染性、对应完整源码分发及 anti-Tivoization 义务）。
  - 本方案将代理核心**完全剥离出 ROM**，系统仅保留 **Apache-2.0** 的框架层、libc 隐藏层与轻量控制中心；用户可自行安装任意合规/偏好的 VPN 代理客户端（FlClash、Clash Meta、sing-box、v2rayNG 等）。
  - 系统在框架层与 `netd` 路由层接管任意已激活的第三方 `VpnService`（`tun`），实现：
    1. **系统级分应用代理策略覆盖**（跟随 VPN / 强制代理 / 强制直连 / 系统禁网），**切换立即生效，不重启外部 VPN 客户端**；
    2. **完整的逐应用 VPN 隐藏**（框架层 API 实时生效 + libc/bionic 接口层屏蔽），使目标应用无法探测系统已开启 VPN/代理；
    3. **与 Aurora/NEXTAOSP ZeroTier 完全隔离**，互不干扰。

---

## 1. 总体架构与数据流

```
用户自装代理 App（FlClash / sing-box / v2rayNG 等）
        │  VpnService.Builder.establish()
        ▼
┌──────────────────────────────────────────────────────────┐
│ frameworks/base: VpnManagerService + Vpn.java            │
│  1. 维护每个 User 的 VpnConfig 原始黑白名单              │
│  2. 监听 NEXTAOSP 分应用策略配置（Settings.Secure）      │
│  3. 合并计算最终有效 UID Ranges（系统策略优先级最高）    │
│  4. 策略变更时调用 doSendNetworkCapabilities() 热更新    │
│  5. 强制排除：VPN 客户端自身 UID + ZeroTier 守护进程 UID │
└──────────────────────────┬───────────────────────────────┘
                           │ NetworkAgent.sendNetworkCapabilities(newCaps)
                           ▼
┌──────────────────────────────────────────────────────────┐
│ packages/modules/Connectivity: ConnectivityService.java  │
│  A. 路由热更新（即时生效）：                             │
│     maybeUpdateVpnUids() -> mNetd.networkAdd/RemoveUid   │
│     RangesParcel() + mPermissionMonitor + 切流关旧连接   │
│  B. 逐应用 VPN 隐藏（Binder 实时生效）：                 │
│     拦截 NetworkCapabilities / LinkProperties /          │
│     NetworkInfo / getAllNetworks / NetworkCallback       │
│     对命中隐藏名单的非特权 UID 返回底层真实网络视图      │
└──────────────────────────┬───────────────────────────────┘
                           │
┌──────────────────────────┴───────────────────────────────┐
│ bionic + Zygote (env-hide-v2 扩展):                      │
│  新增位掩码 CUSTOM_ROM_HIDE_VPN (1u << 6)                │
│  拦截 ifaddrs.cpp (getifaddrs) 与 custom_rom_hide.cpp    │
│  (/sys/class/net/tun*, /proc/net/route, /proc/net/dev)   │
│  自动覆盖 NDK 与 Java NetworkInterface.getNetworkInterfaces│
└──────────────────────────────────────────────────────────┘
```

---

## 2. 持久化配置契约（Settings.Secure）

统一使用 `Settings.Secure`（支持多用户隔离、备份与 `ContentObserver` 实时通知，所有读取方在 `system_server` 内缓存为 `ArraySet<String>` / `SparseIntArray` 避免热路径 Binder 开销）：

| Key | 类型 / 格式 | 默认值 | 说明 |
|---|---|---|---|
| `nextaosp_vpn_proxy_override_enabled` | `int` (`0`/`1`) | `0` | 总开关：关闭时完全恢复 AOSP/VoltageOS 原生 VPN 行为 |
| `nextaosp_vpn_proxy_force_proxy_pkgs` | 逗号分隔包名列表 | `""` | 强制走 VPN 代理的应用包名（即使外部 VPN 客户端排除了它） |
| `nextaosp_vpn_proxy_force_direct_pkgs` | 逗号分隔包名列表 | `""` | 强制直连绕过 VPN 的应用包名（即使外部 VPN 客户端包含了它） |
| `nextaosp_vpn_hide_pkgs` | 逗号分隔包名列表 | `""` | 开启 VPN 隐藏的应用包名（逐应用独立开关） |
| `nextaosp_vpn_hide_native_pkgs` | 逗号分隔包名列表（可选，默认复用 `nextaosp_vpn_hide_pkgs`） | 复用上项 | 透传给 Zygote `CUSTOM_ROM_HIDE_VPN` 位掩码 |

**互斥与优先级规则**：
1. **系统安全/防回环保护（最高优先级，不可被用户覆盖）**：
   - 当前活跃 VPN 客户端自身包名/UID（`mPackage` / `mOwnerUID`）永远强制直连，防止路由环路死锁；
   - ZeroTier 守护进程 UID 与系统核心网络 UID 永远强制直连。
2. **VoltageOS 防火墙禁网（`POLICY_REJECT_ALL`）**：
   - 继续由 VoltageOS 原生 `NetworkPolicyManagerService` + `netd` BPF 阻断；若某应用同时开启了 `POLICY_REJECT_ALL`，直接从 VPN UID 集合中剔除或保持被 BPF 拦截，避免任何借道绕行。
3. **用户逐应用覆盖策略**：
   - 若包名同时出现在两个列表中，以 `force_direct` 优先（Fail-Safe，防误代理导致关键业务异常）。
   - 未出现在两个列表中的包名，完全遵循外部 VPN 客户端原始的 `allowedApplications` / `disallowedApplications` 配置。

---

## 3. 核心模块 1：分应用代理接管与“立即生效”热更新

### 3.1 `Vpn.java`（`frameworks/base/services/core/java/com/android/server/connectivity/Vpn.java`）

**现有调用链确认**：
- `agentConnect()`（约 L1668）调用 `createUserAndRestrictedProfilesRanges(mUserId, mConfig.allowedApplications, mConfig.disallowedApplications)` 并通过 `capsBuilder.setUids(...)` 注册到 `mNetworkAgent`。
- `onUserAdded()` / `onUserRemoved()`（L2060–2115）已验证：只需在持有 `synchronized (Vpn.this)` 锁的前提下重建 `mNetworkCapabilities`（带新 `setUids(...)`）并调用 `doSendNetworkCapabilities(mNetworkAgent, mNetworkCapabilities)`，即可在不重启 `VpnRunner` / `tun0` 的情况下把新 UID 集合推送到 `ConnectivityService`。

**改造点**：
1. 在 `Vpn.java` 中新增 `applySystemProxyOverrides(Set<Range<Integer>> baseRanges, int userId)`：
   - 当 `nextaosp_vpn_proxy_override_enabled == 1` 且当前为第三方 `VpnService`（非 `Lockdown` 或按配置处理）时：
     - 将 `baseRanges` 展开/运算，加入 `force_proxy` 解析出的 UID，移除 `force_direct` 解析出的 UID；
     - 始终移除 `mOwnerUID`（VPN 自身）以及 ZeroTier 豁免 UID；
     - 重新归并为无重叠、有序的 `Set<Range<Integer>>`。
2. 在 `VpnManagerService.java` 中注册 `ContentObserver` 监听上述 `Settings.Secure` 键，以及监听 `ACTION_PACKAGE_ADDED` / `ACTION_PACKAGE_REMOVED`（新装/重装应用 UID 变化时自动刷新）：
   - 回调触发 `vpn.refreshProxyPolicyUids()`；
   - 若当前 `mNetworkAgent != null` 且 `mConfig != null`，重新计算 UID Ranges，对比旧集合有变化则调用 `doSendNetworkCapabilities(mNetworkAgent, mNetworkCapabilities)`。
3. **长连接立即切换（Socket 清理）**：
   - 检查 `ConnectivityService.maybeUpdateVpnUids()`（L12653–12715）：当 UID 从 VPN 集合移出或加入时，通知 `netd` 更新 `networkAddUidRangesParcel` / `networkRemoveUidRangesParcel` 与 `mPermissionMonitor`。
   - 为确保**已建立的长连接（如 TCP / HTTP2 / QUIC）在切换开关后立即生效**而不是继续沿用旧路由，在 `ConnectivityService` 计算出“状态发生翻转的精确差集 UID（`addedUids ∪ removedUids`）”后，仅对这些**发生切换的目标 UID** 调用 `mNetd.socketDestroy(...)`（只杀被用户刚切换开关的那一个 App 的旧 socket，绝不影响其他正在跑代理的应用）。

### 3.2 ZeroTier 隔离保障
- ZeroTier（`aurora_zerotier_system` / `aurorazt0`）不走 `VpnService`，只添加私网地址与托管路由。
- 在 `Vpn.java` 中：
  1. 将 ZeroTier 守护进程包名/UID 加入强制排除列表（不进 `tun0`）；
  2. 确保外部 VPN 不会接管 ZeroTier 私网路由表（`netd` 中 `aurorazt0` 的明细私网路由优先级高于 VPN 默认路由，且在开启 `excludeLocalRoutes` 或策略路由表顺序中保持 `aurorazt0` 直达）。

---

## 4. 核心模块 2：完整的逐应用 VPN 隐藏

VPN 隐藏拆分为**框架层（即时生效）**与**Native/libc 层（进程位掩码）**两层协同，**严格只对 `nextaosp_vpn_hide_pkgs` 中的普通应用（`uid >= FIRST_APPLICATION_UID`）生效**；系统进程、SystemUI、Settings、VPN 客户端自身（`uid == nc.getOwnerUid()`）永远看到真实网络状态。

### 4.1 框架层隐藏（`ConnectivityService.java` & `VpnManagerService.java`）—— 切换后即时生效

`packages/modules/Connectivity` 在当前 VoltageOS 17 源码树中通过 `com.android.tethering.capex` 源码编译，具备完整的修改条件。

在 `ConnectivityService` 中维护 `ContentObserver` 同步的 `Set<Integer> mVpnHiddenUids`（由 `nextaosp_vpn_hide_pkgs` 按用户解析并随包变更自动更新），并在以下 6 个出口统一做逐 UID 脱敏：

1. **`createWithSensitiveInfoSanitizedIfNecessaryWhenParceled()`**（L3831）：
   - 覆盖 `getNetworkCapabilities()`、`NetworkCallback.onCapabilitiesChanged()`、`getDefaultNetworkCapabilitiesForUser()` 等全部 `NetworkCapabilities` 出口。
   - 若 `isVpnHiddenForUid(callingUid, nc)` 为真且 `nc.hasTransport(TRANSPORT_VPN)`：
     - 查找该 VPN 的 `underlyingNetworks`（或当前系统默认底层物理网络 `wlan0`/`cell`）；
     - 构造伪装 `NetworkCapabilities`：移除 `TRANSPORT_VPN`，补回 `NET_CAPABILITY_NOT_VPN`，清空 `VpnTransportInfo`（替换为底层网络的 `TransportInfo` 或 `null`），拷贝底层网络的 transport（`TRANSPORT_WIFI` / `TRANSPORT_CELLULAR` / `TRANSPORT_ETHERNET`）与基础能力（`INTERNET`、`VALIDATED`、`NOT_METERED` 等）。
2. **`linkPropertiesRestrictedForCallerPermissions()`**（L3912）：
   - 覆盖 `getLinkProperties()` 与 `NetworkCallback.onLinkPropertiesChanged()`。
   - 若调用方命中隐藏且该 `LinkProperties` 属于 VPN（接口名为 `tun*` / 所属 `nai.isVPN()`）：
     - 返回底层物理网络的 `LinkProperties` 副本（隐藏 `tun0` 接口名与虚拟内网段 `172.19.x.x` / `198.18.x.x`，仅保留底层网卡视图）。
3. **遗留 `NetworkInfo` 接口**（L3242–3370：`getActiveNetworkInfo()`、`getNetworkInfo(int)`、`getAllNetworkInfo()`、`getNetworkInfoForUid()`）：
   - 当调用方命中隐藏时：
     - `getNetworkInfo(TYPE_VPN)` 返回 `makeFakeNetworkInfo(TYPE_VPN, uid)`（`DISCONNECTED`）；
     - `getActiveNetworkInfo()` 若命中的是 VPN，改返回底层物理网络的 `NetworkInfo`（`TYPE_WIFI` / `TYPE_MOBILE`）；
     - `getAllNetworkInfo()` 过滤掉已连接的 `TYPE_VPN`。
4. **`getAllNetworks()`**（L3393）：
   - 当调用方命中隐藏时，从返回的 `Network[]` 中过滤掉 `nai.isVPN()` 的网络对象（注：`getActiveNetwork()` 返回的网络句柄若是 VPN，由于 `bindProcessToNetwork(getActiveNetwork())` 需保证流量继续走通，不能返回无效 `Network`，应保留句柄并在 `getNetworkCapabilities`/`getLinkProperties` 返回伪装底层视图；仅对遍历所有网络找 `TRANSPORT_VPN` 的扫描做脱敏）。
5. **`NetworkCallback` 实时刷新（立即生效）**：
   - 当用户在 UI 中对某个已运行的应用开启/关闭「VPN 隐藏」时，`ConnectivityService` 可主动对该 UID 已注册的 `NetworkCallback` 触发一次 `CALLBACK_CAP_CHANGED` / `CALLBACK_IP_CHANGED` 推送，让监听 `NetworkCallback` 的应用立即收到新的伪装/真实状态。
6. **`VpnManagerService.java`**：
   - 对命中隐藏的非特权调用方，查询 `getVpnConfig()` / `getLegacyVpnInfo()` 返回 `null`（本身已受权限保护，做纵深兜底）。

### 4.2 Native / `libcore` 层隐藏（复用 `env-hide-v2` Zygote 位掩码）

`source-voltageos/bionic/libc/bionic/custom_rom_hide.h` 已定义 Bits 0–5，`com_android_internal_os_Zygote.cpp:3145` 已通过 `dlsym` 注入 `custom_rom_hide_set_mask()`。

**扩展方式（零新增 Zygote IPC 通道）**：
1. 在 `bionic/libc/bionic/custom_rom_hide.h` 新增：
   ```c
   #define CUSTOM_ROM_HIDE_VPN (1u << 6)
   ```
2. **Zygote 注入**：在计算应用 `custom_rom_hide` 位掩码处（`ProcessList` / `EnvHide` 配置读取逻辑），若该应用包名在 `nextaosp_vpn_hide_pkgs` 中，则置位 `CUSTOM_ROM_HIDE_VPN`。
3. **屏蔽 `getifaddrs()`**（`bionic/libc/bionic/ifaddrs.cpp`）：
   - 在 `__getifaddrs_callback`（L162）构建链表时，若进程置位 `CUSTOM_ROM_HIDE_VPN` 且接口名匹配 `tun*` / `tap*` / `ppp*` / `wg*`（**明确放行 `aurorazt*`，不隐藏 ZeroTier**），直接跳过该接口。
   - **一举两得**：Java 层的 `java.net.NetworkInterface.getNetworkInterfaces()` 与 `NetworkInterface.getByName("tun0")` 底层全部调用 `Libcore.os.getifaddrs()`，因此无需修改 `libcore` 即可同时屏蔽 Java 与 NDK/C++ 扫描！
4. **屏蔽 `/sys/class/net` 与 `/proc/net` 探测**（`bionic/libc/bionic/custom_rom_hide.cpp`）：
   - 当置位 `CUSTOM_ROM_HIDE_VPN` 时：
     - `open/stat/access/readdir` 对 `/sys/class/net/tun*`、`/sys/class/net/ppp*`、`/sys/class/net/wg*` 返回 `ENOENT` 并在目录枚举中过滤；
     - 读取 `/proc/net/route`、`/proc/net/ipv6_route`、`/proc/net/dev` 时复用现有的 memfd 过滤通道，过滤掉含 `tun*` / `ppp*` / `wg*` 的行（保留 `wlan0`、`rmnet*`、`aurorazt*`）。
5. **立即生效说明**：
   - 框架层（`ConnectivityService`）在开关切换后**无需重启应用立即生效**；
   - Native/libc 位掩码（`getifaddrs` / `/proc/net`）在进程启动时由 Zygote 注入，因此在 UI 开启某应用的 VPN 隐藏时，提供「立即生效（框架层已生效；如目标应用检测网卡名，可点此重启该应用）」的轻量提示或可选自动重启开关。

---

## 5. 控制中心 UI 与 VoltageOS 防火墙整合

保留纯 **Apache-2.0** 的系统特权控制中心（去掉所有 GPL-3.0 的 Mihomo/Go daemon/core/geo 资源与 `aurora_proxy.rc`），复用已有 `Settings` 入口（`AppDataUsage.java` 中的 `org.auroraaosp.proxy.ACTION_FIREWALL`）：

- **顶部状态卡**：
  - 自动检测当前活跃的外部 VPN 客户端（如 FlClash / sing-box / v2rayNG）及连接状态；
  - 一键开关「系统透明代理接管（`nextaosp_vpn_proxy_override_enabled`）」。
- **逐应用管理列表**（每张应用卡片集成三组开关，均即时写入 `Settings.Secure` / `NetworkPolicyManager`）：
  1. **系统防火墙**（VoltageOS 原生）：总联网 / Wi-Fi / 移动数据 / VPN / 后台数据；
  2. **代理分流模式**（立即生效）：`跟随 VPN` / `强制走代理` / `强制直连`；
  3. **VPN 隐藏**（逐应用独立开关）：开启后框架层即时隐藏，支持一键强停重启目标应用以让 Native 层网卡隐藏立刻生效。
- **全局安全项**：保留 VoltageOS 的新装应用默认禁网、全局明文限制、Tracker Shield 入口。

---

## 6. 影响仓库与改动清单

| 仓库 / 路径 | 改动性质 | 协议 |
|---|---|---|
| `frameworks/base`（`Vpn.java`、`VpnManagerService.java`、Zygote hide mask 计算） | 分应用 UID 覆盖合并、Settings 监听、热刷新、ZeroTier/自身排除、`CUSTOM_ROM_HIDE_VPN` 置位 | Apache-2.0 |
| `packages/modules/Connectivity`（`ConnectivityService.java`） | 逐 UID VPN 隐藏脱敏（6 个出口）、切流精准 `socketDestroy`、Callback 即时重推 | Apache-2.0 |
| `bionic`（`custom_rom_hide.h`、`custom_rom_hide.cpp`、`ifaddrs.cpp`） | 新增 `CUSTOM_ROM_HIDE_VPN` 位掩码，过滤 `tun*`/`ppp*`/`wg*` 接口与 `/proc/net/*` | Apache-2.0 / BSD |
| 轻量控制中心 App（替换原 `AuroraProxy` 后端，彻底移除 `core/`、`daemon/`、`geo/`、`prebuilts/`） | 纯 Android/Kotlin 控制中心，继续 `overrides: ["Datura", "Firewall"]` | Apache-2.0 |
| `packages/apps/Settings` | **已合入**（`08016924`），无需大改，仅确认文案与新控制中心一致 | Apache-2.0 |

---

## 7. 边界、风险与验证计划

### 已知边界
- 本方案解决的是**客户端/本机层的 VPN 检测与透明分流**，不改变服务端风控（出口 IP 质量、WebRTC、DNS 地理一致性仍取决于用户的代理节点与客户端配置）。
- 极少数使用 `VpnService.Builder.setMetered()` 或特殊 `Lockdown`（始终开启 VPN + 阻断无 VPN 连接）场景下，强制直连策略需在 Lockdown 关闭时生效，或在 UI 明确提示 Lockdown 会阻断直连应用。

### 真机验收清单（`waffle` / `cerro` 逐台记录）
1. **默认关闭态**：`nextaosp_vpn_proxy_override_enabled=0`、隐藏列表为空时，FlClash / sing-box / ZeroTier 与原版 VoltageOS 行为 100% 一致。
2. **立即生效热切换**：开启 FlClash，在不重启 FlClash 的情况下将目标应用从「代理」切为「直连」再切回「代理」，立即查询出口 IP（含已有长连接场景），确认瞬时切换且其他应用不掉线。
3. **ZeroTier 隔离**：同时开启 FlClash + 系统代理接管 + ZeroTier，验证 `aurorazt0` 私网 ping / SSH 畅通、不绕进代理。
4. **逐应用 VPN 隐藏**：
   - 开启目标检测 App（如网络检测工具、常见金融/风控 App）的 VPN 隐藏；
   - 验证 `ConnectivityManager`（`TRANSPORT_VPN` / `NET_CAPABILITY_NOT_VPN` / `LinkProperties` / `TYPE_VPN`）、Java `NetworkInterface.getNetworkInterfaces()`、NDK `getifaddrs()`、`/sys/class/net`、`/proc/net/route` 均不可见 `tun0`；
   - 验证未勾选隐藏的 App 与 SystemUI 状态栏图标仍能正常感知 VPN 状态。
5. **防火墙联动**：对某应用开启「禁止联网（`POLICY_REJECT_ALL`）」后，即使设为「强制走代理」也无法联网，关闭禁网后立即恢复。
