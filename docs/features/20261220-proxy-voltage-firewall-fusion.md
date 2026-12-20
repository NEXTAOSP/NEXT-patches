# AuroraProxy × VoltageOS 防火墙深度融合（2026-12-20）

- **目标仓库**：`NEXTAOSP/platform_vendor_aurora-proxy`（`17` / PR #2）与 `NEXTAOSP/packages_apps_Settings`（补丁 `patches/nextaosp/proxy-firewall/0001-settings-app-data-usage-open-aurora-proxy-firewall.patch`）
- **设计目标**：将 VoltageOS 17（CalyxOS 传输层防火墙 + 全局明文限制 + Tracker Shield）完整融入 `AuroraProxy` 应用与 `aurora_proxy_daemon` 路由引擎，通过 `overrides: ["Datura", "Firewall"]` 替代独立的预编译 `Datura` APK，实现“权限/网卡管控 → DNS 追踪过滤 → 透明代理分流”一体化控制中心。

---

## 1. 架构融合清单

### 1.1 应用替换与特权授权
- `app/Android.bp`：新增 `overrides: ["Datura", "Firewall"]`，在产品包含 `AuroraProxy` 时自动取代 `prebuilts_calyx_datura`。
- `app/AndroidManifest.xml` & `init/privapp-permissions-aurora-proxy.xml`：
  - 新增 `MANAGE_NETWORK_POLICY`、`OBSERVE_NETWORK_POLICY`、`WRITE_SECURE_SETTINGS`、`MANAGE_TRACKER_SHIELD`。
  - `ProxyActivity` 注册 `org.auroraaosp.proxy.ACTION_FIREWALL`，支持 `Intent.EXTRA_UID` 直达定位目标应用的防火墙与分流卡片。
- `patches/nextaosp/proxy-firewall/0001-settings-app-data-usage-open-aurora-proxy-firewall.patch`：
  - Settings「应用信息 → 移动数据和 Wi-Fi → 防火墙」优先拉起 `org.auroraaosp.proxy.ACTION_FIREWALL` 并传入 `EXTRA_UID`，无 `AuroraProxy` 时回退 `Datura`，两者皆无则隐藏入口避免崩溃。

### 1.2 应用侧统一管理（`FirewallPolicyBridge.kt` + UI）
- **逐应用防火墙矩阵（`AppsAndTrafficComponents.kt`）**：
  - 使用 VoltageOS `NetworkPolicyManager` 位掩码（`POLICY_REJECT_ALL=0x40000`、`POLICY_REJECT_WIFI=0x8000`、`POLICY_REJECT_CELLULAR=0x10000`、`POLICY_REJECT_VPN=0x20000`、`POLICY_REJECT_METERED_BACKGROUND=0x1`），在 `O(5)` 次 Binder 调用内加载全机受限应用，写回时严格保留其他 AOSP 策略位。
  - 在单个应用卡片内同时呈现 **系统防火墙（联网 / Wi-Fi / 流量 / VPN / 后台）** 与 **代理分流（代理 / 直连 / 阻断）**，支持「仅限 VPN（Wi-Fi+流量均关、VPN 开）」状态徽章与「仅看已配置/受限」筛选。
- **全局防火墙与 Tracker Shield 控制（`SettingsComponents.kt`）**：
  - 新装应用默认禁止联网（`Settings.Secure.default_restrict_network_data`）。
  - 全局明文流量限制（`Settings.Global.cleartext_network_policy`：`-1` 关闭 / `1` 仅记录 / `2` 阻断非 TLS）。
  - VoltageOS Tracker Shield 状态/7 天拦截统计与模式切换（通过反射调用 `TrackerShieldManager`，保持跨 ROM 编译零耦合），并支持一键跳转系统详细仪表盘。

### 1.3 守护进程防偷渡联动（`daemon/api.go` & `daemon/policy/routing.go`）
- `ProxyRepository.buildStartRequestPayload()` 在每次启动、开机自启、磁贴开关或应用变更热刷新时，自动采集所有 `POLICY_REJECT_ALL` 普通应用 UID（自动排除 `exempt_uids`）并通过 `firewall_blocked_uids` 传给守护进程。
- 用户在 UI 中切换某应用的系统防火墙「联网」开关时，若代理正在运行，立即通过 `POST /v1/routing/refresh` 不断连热更新内核规则。
- `routing.go` 将 `firewall_blocked_uids` 与分应用 `block` 合并为 `allBlockedUIDs`：
  1. 在 `mangle OUTPUT`（`aurora_proxy_out`）中置于 `CONNMARK` 恢复与 `198.18.0.0/15` Fake-IP 标记**之前**直接 `RETURN`，杜绝被防火墙禁网的应用经 TPROXY 或缓存 Fake-IP 偷渡联网；
  2. 在 `nat OUTPUT`（`aurora_proxy_dns`）中跳过重定向；
  3. 在 `filter OUTPUT`（`aurora_proxy_block`）中叠加 `REJECT` 做纵深兜底。

---

## 2. 本地编译与真机验证清单

1. **Go 单元与竞态测试**：
   ```bash
   cd vendor/aurora-proxy/daemon && go test -race ./...
   ```
   确认 `TestFirewallBlockedUIDsCannotBypassViaProxyOrFakeIP`、`TestFakeIPTrafficAlwaysReachesCore`、`TestDNSInterceptionBypassesAndConnmark` 全部通过。
2. **重编 arm64 预编译二进制**：运行 `scripts/prepare-aurora-proxy.py` 重新编译 `aurora_proxy_daemon` / `aurora_proxy_core`。
3. **应用 Settings 补丁并编译 `AuroraProxy` + `Settings`**：
   - 确认构建产物中 `Datura` 已被 `AuroraProxy` 覆盖（无重复预装冲突）。
   - 验证在 VoltageOS 17 真机上：
     - `CoreUID (3004)` 在 CalyxOS `RouteController` 下直连节点与 DoH 畅通；
     - 应用信息 → 流量 →「防火墙与代理」可直达并定位该应用；
     - 关闭某应用「联网」后，即使分流为「代理」也无法经代理偷渡联网，且重新打开「联网」后原分流规则自动恢复。
