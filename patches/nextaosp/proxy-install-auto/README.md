# NEXTAOSP 按安装来源自动配置新应用代理

对应功能文档：[`docs/features/20261224-proxy-install-source-auto-rules.md`](../../../docs/features/20261224-proxy-install-source-auto-rules.md)

## 补丁

| 文件 | 作用 |
|---|---|
| `0001-frameworks-base-install-source-auto-policy.patch` | `Settings.java` 新增两个 Secure 键；新增 `NextProxyInstallPolicy.java`；`VpnManagerService.onPackageAdded()` 对非替换安装调用自动策略 |
| `0002-aurora-proxy-install-source-rules.patch` | AuroraProxy 控制中心：规则 JSON 读写、总开关、规则编辑 UI、安装来源应用选择器 |

## 基线

- `0001` 基于当前 `source-voltageos/` 的 `frameworks/base`（已包含 `patches/nextaosp/vpn-transparent-proxy/0002`、`0003` 的 VPN 代理/隐藏改动；其他并行改动不影响）。
- `0002` 基于**当前源码树中的轻量 AuroraProxy 控制中心**（只含 `ProxyPolicyStore.kt`、`ProxyActivity.kt`、`ProxyTileService.kt` 的 Apache-2.0 版本），不是工作区仓库里旧的 Mihomo/账户版 `vendor/auroraos/proxy`。后者仍是 `docs/features/20261224-nextaosp-incomplete-features.md` B3/B4 所记录的重放缺口；在把轻量控制中心纳入 manifest/仓库前，本补丁的 app 部分只能在已有该基线的源码树上重放。

## 应用

在 `source-voltageos/` 根目录：

```bash
git apply --check /path/to/NEXT-patches/patches/nextaosp/proxy-install-auto/0001-frameworks-base-install-source-auto-policy.patch
git apply /path/to/NEXT-patches/patches/nextaosp/proxy-install-auto/0001-frameworks-base-install-source-auto-policy.patch
git apply --check /path/to/NEXT-patches/patches/nextaosp/proxy-install-auto/0002-aurora-proxy-install-source-rules.patch
git apply /path/to/NEXT-patches/patches/nextaosp/proxy-install-auto/0002-aurora-proxy-install-source-rules.patch
```

`patches/nextaosp/vpn-transparent-proxy/` 和本组都尚未登记到 `scripts/build-nextaosp.sh` 的 `SERIES`；自动重放前需先补齐这两个组的前提。

## 行为摘要

- `Settings.Secure.nextaosp_proxy_install_auto_enabled` 默认 `0`。
- `Settings.Secure.nextaosp_proxy_install_rules` 为 JSON 数组，字段 `source`、`hide_vpn`、`route`（`follow_vpn`/`force_proxy`/`force_direct`）。
- 仅处理 `ACTION_PACKAGE_ADDED` 且 `EXTRA_REPLACING=false` 的用户应用；系统应用跳过。
- 来源解析优先 `installingPackageName`，忽略通用安装器包后回退 `initiating` / `originating`。
- 只写现有 `nextaosp_vpn_hide_pkgs`、`nextaosp_vpn_proxy_force_proxy_pkgs`、`nextaosp_vpn_proxy_force_direct_pkgs` 三个键，不改 VPN 核心逻辑。
