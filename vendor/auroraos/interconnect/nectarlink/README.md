# Aurora Interconnect on NectarLink

Aurora 互联的设备会话改从 [lolz1990/nectarlink](https://github.com/lolz1990/nectarlink)（`thtbee/nectarlink` 的 fork）派生。Oink 不再作为产品路径。文件备份和个人云本轮不做。

## 许可

上游应用为 GPL-3.0-or-later（含 App Store 例外），核心 crate 为 MPL-2.0，协议文档为 CC-BY-4.0。名称和标志受上游商标约束；产品显示名使用 Aurora 互联。覆盖层代码为 Apache-2.0，不改变上游文件的 SPDX。

## 系统级部分

- ZeroTier 数据面仍是 `aurora_zerotier_system` 与 `aurorazt0` TAP。
- 抹机保留仍走 `IZeroTierRetention` HAL。记录升级为 v2，保存 ZeroTier 节点、NectarLink 设备密钥、已配对设备标识和连接设置，不保存传输队列或文件内容。
- 应用包名改为 `org.auroraaosp.interconnect`，沿用已有 SELinux 应用域。ROM 构建使用平台签名。

## 准备与编译

```sh
source scripts/proxy-env.sh
python3 scripts/fetch-reference-sources.py --only nectarlink
python3 scripts/start-uwu-nectarlink-build.py
```

构建在用户 systemd 服务中运行：从锁定 fork 归档、应用覆盖层、用 Gradle/cargo-ndk 编 `assembleRelease`，再把 APK 放到 `source/vendor/aurora-interconnect/nectarlink/`。Soong 以平台证书导入为特权 `AuroraInterconnect`。不把 APK 提交进 git。

口令保存会封存 NectarLink 设备密钥、配对设备、ZeroTier 私钥和开机连接开关。恢复时写回 Keystore 包装的 `identity.key`、系统节点身份、偏好，以及 `nectarlink.db` 的 peers（或待核心启动后导入）。真机配对与 wipe 仍待刷入后验收。

加入 ZeroTier 后可生成无口令分享串和二维码（`AURORAZT1:`）。扫码或粘贴会写入同一节点身份。这不能代替口令备份：分享串不含 NectarLink 配对。同一节点不要同时在两台设备上线。重置后或 recovery 粘贴即可再次入网。
