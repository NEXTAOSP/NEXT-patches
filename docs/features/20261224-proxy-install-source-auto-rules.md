# 按应用安装来源自动配置新应用的代理策略（2026-12-24）

- **状态**：源码已接入；主机桩测试通过；未编译（按用户要求暂缓统一构建）；真机未验收
- **目标仓库**：`frameworks/base`（`Settings.java`、`VpnManagerService.java`、新增 `NextProxyInstallPolicy.java`）、`vendor/auroraos/proxy`（AuroraProxy 控制中心）
- **补丁组**：`patches/nextaosp/proxy-install-auto/`（当前依赖源码树中的轻量控制中心基线，见该组 README）
- **相关能力**：[VPN 透明代理与逐应用隐藏](20261222-nextaosp-vpn-transparent-proxy-and-hide-design.md)、[VoltageOS 防火墙融合](20261220-proxy-voltage-firewall-fusion.md)
- **请求示例**：从 Play 商店安装的新应用自动「隐藏 VPN + 强制代理」；从酷安安装的新应用自动「隐藏 VPN + 强制直连」。

## 1. 目标与边界

新安装的应用在安装完成时，根据其**安装来源（installer / initiating / originating package）**匹配用户配置的来源规则，并自动写入现有逐应用代理策略：

- 加入或移出 `nextaosp_vpn_hide_pkgs`（框架 `ConnectivityService` 的逐 UID VPN 隐藏）；
- 设置或清除 `nextaosp_vpn_proxy_force_proxy_pkgs` / `nextaosp_vpn_proxy_force_direct_pkgs`（`Vpn` 的 UID 路由覆盖）。

只处理**之后新安装的用户应用**。不追溯已安装应用，不处理应用更新（`EXTRA_REPLACING`），不修改系统应用与预装应用。规则删除后，新安装的应用不再套用；已经安装的应用保留当时的设置，由用户在逐应用卡片中修改。总开关默认关闭，规则为空时行为与现版本完全一致。

## 2. 数据契约（`Settings.Secure`，按 Android 用户隔离）

| Key | 类型 / 格式 | 默认 | 说明 |
|---|---|---|---|
| `nextaosp_proxy_install_auto_enabled` | `int`（`0`/`1`） | `0` | 安装来源自动配置总开关 |
| `nextaosp_proxy_install_rules` | JSON array 字符串 | `""` | 来源规则表 |

规则 JSON：

```json
[
  {"source":"com.android.vending","hide_vpn":true,"route":"force_proxy"},
  {"source":"com.coolapk.market","hide_vpn":true,"route":"force_direct"}
]
```

- `source`：安装来源应用包名（安装器包），精确匹配。
- `hide_vpn`：是否加入 VPN 隐藏名单。
- `route`：`follow_vpn`（清除强制代理/直连，跟随 VPN）、`force_proxy`（强制代理）、`force_direct`（强制直连）。
- 新增两个常量位于 `frameworks/base/core/java/android/provider/Settings.java`，与已有 `NEXTAOSP_VPN_*` 键并列；AuroraProxy 用同名字符串读写。
- 规则按用户存储；`VpnManagerService` 根据新装包 UID 的 userId 读取该用户设置并写回。多用户/工作资料互不影响。

## 3. 安装来源判定

在 `VpnManagerService.onPackageAdded()` 中，对 `!EXTRA_REPLACING` 的新装包调用 `NextProxyInstallPolicy.onPackageInstalled(context, packageName, uid)`。安装来源通过 `PackageManager.getInstallSourceInfo(packageName)`（以该用户上下文调用）取得：

1. `installingPackageName`，若它不是通用安装器包；
2. 否则 `initiatingPackageName`，若它不是通用安装器包；
3. 否则 `originatingPackageName`，若它不是通用安装器包；
4. 最后回退到 `installingPackageName` / `initiatingPackageName` / `originatingPackageName` 中第一个非空值。

通用安装器包（不作为用户感知的来源）：`com.android.packageinstaller`、`com.google.android.packageinstaller`、`com.android.permissioncontroller`、`com.google.android.permissioncontroller`。这样：

- Play 商店（`com.android.vending`）安装时通常直接命中 `installingPackageName`；
- 酷安（`com.coolapk.market`）通过 PackageInstaller 发起时，即使 `installingPackageName` 是通用安装器，也会落到 `initiatingPackageName` / `originatingPackageName`；
- 浏览器下载后经系统安装器安装时，可以按浏览器包名配置规则；
- ADB 安装通常来源为 `com.android.shell` 或空；为空时不匹配，不做任何改动。

## 4. 应用时机与优先级

```text
安装 APK
  └─ PackageManager 发出 ACTION_PACKAGE_ADDED（EXTRA_REPLACING=false）
       └─ VpnManagerService.onPackageAdded
            └─ NextProxyInstallPolicy.onPackageInstalled
                 ├─ 读取该用户自动开关/规则
                 ├─ 解析安装来源 → 精确匹配 source
                 ├─ 跳过系统应用
                 ├─ 更新 hide_vpn 名单
                 └─ 更新 force_proxy / force_direct 名单
                      └─ 既有 ContentObserver + refreshSystemProxyPolicyUids 生效
```

- 新装包处理放在 `VpnManagerService.onPackageAdded` 的校验之后；现有 `vpn.refreshSystemProxyPolicyUids()` 在同一回调末尾刷新代理 UID 集合，隐藏名单由 `ConnectivityService` 的既有 `ContentObserver` 刷新。
- **只新增，不改原语义**：应用更新、系统应用安装、VPN 客户端自身强制直连、ZeroTier 保护、VoltageOS 防火墙 `POLICY_REJECT_ALL` 等现有规则不变。
- 规则只写现有三个名单键；若规则写 `hide_vpn=false` / `route=follow_vpn`，会在新装时显式清除同名包可能残留的旧名单项，避免包名复用导致旧策略继承。
- 全局总开关关闭或无规则时直接返回，不读取安装来源，不写设置。

## 5. AuroraProxy UI

在「全局安全」页新增「按安装来源自动配置新应用」：

- 总开关（写 `nextaosp_proxy_install_auto_enabled`）；
- 提示“仅对之后新安装的应用生效；应用更新和已安装应用不会被追溯修改。”；
- 每条规则显示来源应用名称 + 包名，提供：
  - 「隐藏 VPN」开关；
  - 「代理分流」三选一：跟随 VPN / 强制代理 / 强制直连；
  - 「移除」按钮。
- 「添加安装来源」弹出搜索式应用选择器（列出本机已安装应用，包含系统应用，这样 Play 商店也能选到）；选中后默认 `hide_vpn=true`、`route=follow_vpn`，可立即调整。
- 规则选择器从 `PackageManager` 取应用标签，与包名一起展示；来源应用卸载后规则仍显示其包名。

## 6. 改动文件

| 文件 | 改动 |
|---|---|
| `frameworks/base/core/java/android/provider/Settings.java` | 新增 `NEXTAOSP_PROXY_INSTALL_AUTO_ENABLED`、`NEXTAOSP_PROXY_INSTALL_RULES` 隐藏常量 |
| `frameworks/base/services/core/java/com/android/server/NextProxyInstallPolicy.java` | 新增：安装来源解析、规则 JSON 匹配、白名单/代理分流名单写入 |
| `frameworks/base/services/core/java/com/android/server/VpnManagerService.java` | `onPackageAdded()` 在非替换安装时调用自动策略 |
| `vendor/auroraos/proxy/app/src/main/kotlin/org/auroraaosp/proxy/ProxyPolicyStore.kt` | 规则模型、JSON 读写、总开关、安装来源候选列表 |
| `vendor/auroraos/proxy/app/src/main/kotlin/org/auroraaosp/proxy/ui/ProxyActivity.kt` | 全局安全页规则编辑与来源应用选择器 |

## 7. 验证计划

### 主机/构建

- 已做：用临时 Android/org.json 桩在主机编译并运行 `NextProxyInstallPolicy`：Play 商店规则（hide + proxy）、酷安规则（经由通用 PackageInstaller 回退到 initiating，hide + direct）、系统应用跳过、未知来源不匹配、总开关关闭不写入，均通过。
- 已做：两个补丁在临时基线树上 `git apply --check` 通过。
- 待做：编译 `services`（`VpnManagerService` / `NextProxyInstallPolicy` / `Settings`）与 `AuroraProxy`；确认 `Settings.Secure` 新常量可用、`VpnManagerService` 回调编译通过。
- 静态检查：规则 JSON 字段与两端完全一致（`source` / `hide_vpn` / `route`；路由值三选一）。

### 真机（waffle / cerro 逐台）

1. 总开关关闭、规则为空 → 新装应用不产生任何代理/隐藏设置。
2. 添加 `com.android.vending` 规则（隐藏 VPN + 强制代理），启用总开关，从 Play 商店安装测试应用 → 新应用同时出现在 `nextaosp_vpn_hide_pkgs` 与 `nextaosp_vpn_proxy_force_proxy_pkgs`，管理器/App 卡片显示对应徽章；活跃 VPN 下不需要重启 VPN 即生效。
3. 添加 `com.coolapk.market` 规则（隐藏 VPN + 强制直连），从酷安安装测试应用 → 新应用同时出现在隐藏名单与 force_direct 名单；确认直连与隐藏。
4. 已安装应用、应用更新（覆盖安装）不受规则影响；规则修改不回溯已安装应用。
5. 多用户/工作资料：各自规则与安装互不串用。
6. 总开关关闭后新装应用不再套用；删除规则后新装应用不再套用。
7. 安装来源为 ADB / 未知来源 / 浏览器下载时按解析结果处理，未匹配规则时不写入。

### 已知限制

- 自动规则在 `ACTION_PACKAGE_ADDED` 回调中写入，与安装器立即拉起应用存在极短竞态；首次网络连接前通常已经生效，但不保证绝对先于应用第一个 socket。
- 系统应用/预装应用不在自动规则范围；只处理用户新装应用。
- 依赖安装来源信息由安装器正确提供（`adb install -i <installer>`、商店/安装器按规则传参）；来源为空的侧载不匹配任何规则。
