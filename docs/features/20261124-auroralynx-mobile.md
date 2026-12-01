# AuroraLynx 移动网络（recovery）

| 项 | 内容 |
|----|------|
| 状态 | 源码已接入；主机测试通过；真机未验收 |
| 日期 | 2026-11-24 |
| 开关 | `--skyward` |
| 上游基线 | kirklin/skyward `43ec6da19402cf344b966bbb8c85c04fd2ffdcad` |

Recovery 里打开蜂窝数据时，不按机型写死 toml。构建从当前 AOSP 产品已经安装的 `modules.load` 和 vendor/odm 助手二进制抽出 `[mobile]`。没有这些产物的产品不会出现这一页。

## 用户能看到什么

首页和 WLAN 旁边多一行「移动网络」（有无线电模块或调制解调器助手时）。打开开关后，recovery 加载产品列出的无线电模块（多数已在启动时加载），启动当时分区上存在的助手（如 `rmt_storage`、`tftp_server`、`pd-mapper`、`netmgrd`、`qcrild`/`rild`），等待 `rmnet_data` / `ccmni` / `wwan` 一类接口，再 DHCP；接口上已经有 IPv4 时就沿用。

## 不做什么

- 不提供 APN 列表或 SIM PIN 界面。沿用调制解调器里上一次数据通话。
- 不把 vendor 助手打进 ramdisk。运行时从已挂载的 `/vendor`、`/odm` 执行产品自己的文件。
- 不为某一代号写死 BoardConfig。产品没有无线电产物时这一页不出现。
- 不保证每台高通/联发科机器第一次就能拨号；缺助手、缺上次数据上下文或需要完整 rild 栈时会失败，页面显示原因。

## 接入

| 角色 | 路径 |
|------|------|
| 配置生成 | `scripts/generate-skyward-config.py`（`--radio-helper` + `modules.load`） |
| Make | `patches/uwu/skyward/build-make.patch` |
| Skyward 补丁 | `vendor/auroraos/skyward-devices/patches/0137-auroralynx-mobile-data.patch` |
| 重放 | `scripts/fetch-skyward.sh` |

## 验证

```bash
python3 scripts/test-skyward-config.py
# 在 fetch-skyward.sh 给出的源码树上：
cargo test -p skyward-config -p skyward-net -p skyward-ui --offline --lib
```

真机：Cerro 等产品打开移动网络，确认出现 `rmnet_*` 或已有地址，并能访问依赖网络的功能（VNC/更新）。关闭后接口地址应被清掉。未在本轮刷机验收。
