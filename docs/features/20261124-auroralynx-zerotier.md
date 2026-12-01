# AuroraLynx ZeroTier（Aurora 互联同一张网）

| 项 | 内容 |
|----|------|
| 状态 | 源码已接入；主机 UI 测试通过；真机未验收 |
| 日期 | 2026-11-24 |
| 开关 | `--skyward`，且构建树已准备 Aurora 互联 ZeroTier |
| 上游基线 | kirklin/skyward `43ec6da19402cf344b966bbb8c85c04fd2ffdcad`；ZeroTier 核心来自互联 `zerotier-system` |

Recovery 里没有 netd、Binder 和 NectarLink。能进私网的是同一套 ZeroTier 节点核心、一块 `aurorazt0` TAP，以及 toybox `ip` 配地址。这样 WLAN 连上之后，recovery 可以到达系统里 Aurora 互联加入的那张网。

## 用户能看到什么

高级页、设置调试列表和搜索里多一行 ZeroTier。填 16 位网络 ID，加入或离开。页面显示状态、节点地址和分配到的 IP。网络 ID 写入 recovery 设置。加入后离开这一页不断开。

若 `/data` 已解锁且能读 `/data/misc/aurora_zerotier/identity.secret`，recovery 复用系统节点身份，控制器不必重新授权。否则在 `/skyward/run/zerotier` 生成新身份。输入框也可以粘贴互联生成的 `AURORAZT1:` 分享串，见 [ZeroTier 分享串](20261124-zerotier-share.md)。

## 不做什么

- 不把 NectarLink、剪贴板、文件备份或系统 `aurora_zerotier_system` 守护进程放进 recovery。
- 不走 VpnService，不改默认路由。只加私网地址和托管路由。
- 没有控制器代授权。节点未被批准时 TAP 起得来，但分不到地址。

## 接入

| 角色 | 路径 |
|------|------|
| 节点 / TAP | `vendor/auroraos/interconnect/zerotier-system/` 的 `aurora_zt`（`recovery: true`） |
| 产品包 | `vendor/auroraos/product/auroraos.mk` 在互联已准备时加入 `aurora_zerotier_recovery` |
| UI 补丁 | `vendor/auroraos/skyward-devices/patches/0129-auroralynx-zerotier.patch`，分享串为 `0137-auroralynx-zerotier-share.patch` |
| 重放 | `scripts/fetch-skyward.sh`；互联目录用 `scripts/prepare-uwu-interconnect.sh --refresh` |

已准备过互联的构建树要 `--refresh` 才会带上 `direct_link.cpp` 和 `recovery_main.cpp`。

## 验证

```bash
cargo test -p skyward-ui --offline --lib
```

2026-11-24 主机结果：386 项通过，含网络 ID 解析和状态 JSON。没有编过 `aurora_zt`，没有真机入网。

2026-11-27，0144 增加网络配置列表，可新增、保存、选择和删除网络 ID。选择保存项只填入表单，使用原有加入按钮连接。多个网络配置及当前配置随 Recovery 设置持久化。新版镜像尚未生成。
