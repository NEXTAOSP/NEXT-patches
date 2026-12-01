# ZeroTier 分享串（无需再向控制器申请）

| 项 | 内容 |
|----|------|
| 状态 | 源码接入；Recovery 主机测试通过；互联 APK 未重编；真机未验收 |
| 日期 | 2026-11-24 |
| 开关 | 互联覆盖层随 NectarLink 构建；Recovery 为 `--skyward` |
| 上游基线 | lolz1990/nectarlink 锁定 revision；kirklin/skyward `43ec6da19402cf344b966bbb8c85c04fd2ffdcad` |

绑定好 ZeroTier 之后，Aurora 互联可以生成一串文本和一张二维码。任何装了 Aurora 互联的设备扫码或粘贴，都会装上**同一个已经授权过的节点身份**和网络 ID，不必再向控制器申请。出厂重置清掉 persist 和 `/data` 之后也能用；AuroraLynx recovery 的 ZeroTier 页可以粘贴同一串。

## 用户能看到什么

- 互联设置的 ZeroTier 区在加入网络后有「分享 ZeroTier 节点」。弹出二维码和只读分享串，可复制。
- 「使用分享串」可扫码或粘贴。成功后写入系统节点身份、保存网络 ID、打开开机连接并开始入网。
- 串的格式是 `AURORAZT1:<16 位网络 ID>:<270 字节 identity.secret>:<8 位 CRC32>`。没有口令，拿到串的人就能用这个节点。
- Recovery 的 ZeroTier 输入框除 16 位网络 ID 外，也可以贴分享串。贴串时把身份写进 `/skyward/run/zerotier/identity.secret`，再启动 `aurora_zt`。`/data` 已解锁时仍可只填网络 ID，沿用 `/data/misc/aurora_zerotier/identity.secret`。

## 不做什么

- 不替代 persist HAL 的口令备份。口令记录仍含 NectarLink 设备密钥和已配对设备；分享串只有 ZeroTier。
- 不向 ZeroTier 控制器代为授权新节点。
- Recovery 不扫码，只接受粘贴或键入。
- 同一节点不应同时在两台设备上在线。界面会说明。

## 接入

| 角色 | 路径 |
|------|------|
| 串格式与设置页 | `vendor/auroraos/interconnect/nectarlink/overlay/.../ZeroTierShareToken.kt`、`ZeroTierSettings.kt` |
| 扫码前缀 | `vendor/auroraos/interconnect/nectarlink/apply.py` 给现有 `QrScanner` 增加 `prefix` |
| 主机测试 | `overlay/android/app/src/test/.../ZeroTierShareTokenTest.kt` |
| Recovery | `vendor/auroraos/skyward-devices/patches/0137-auroralynx-zerotier-share.patch` |

重放互联：`python3 scripts/start-uwu-nectarlink-build.py`。重放 recovery：`scripts/fetch-skyward.sh`。

## 验证

```bash
# Recovery 解析
bash scripts/fetch-skyward.sh
# 在输出目录：
cargo test --locked -p skyward-ui --offline --lib zt::
```

2026-11-24：`zt::` 3 项通过，含分享串往返和校验和拒绝。NectarLink 覆盖层 `apply.py` 在锁定 revision 上重放成功。尚未编新的互联 APK，没有真机扫码、导入、wipe 或 recovery 入网。
