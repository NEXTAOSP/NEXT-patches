# AuroraAOSP

Nubia Z60 Ultra (`cerro`) 上的 VoltageOS 17 定制层。对外系统名 **AuroraAOSP**。

本仓库是**补丁真相源**，不是完整 ROM 树。别人的流程是：先 `repo sync` VoltageOS 17 + cerro 设备树，再在本仓执行 `apply-all.sh`。

不要把 `source/`（Voltage 检出）推进 git。

## 别人怎么用

需要：Linux、`repo`、大约 200GB 磁盘、能访问 GitHub。

```bash
# 1. VoltageOS 17
mkdir -p ~/voltage && cd ~/voltage
repo init -u https://github.com/VoltageOS/manifest.git -b 17 --depth=1
# 2. 本仓（补丁 + local manifests）
git clone https://github.com/ycrrongos/PlasmaAOSP.git ~/PlasmaAOSP
mkdir -p ~/voltage/.repo/local_manifests
cp ~/PlasmaAOSP/local_manifests/*.xml ~/voltage/.repo/local_manifests/
repo sync -c --no-tags --optimized-fetch -j8

# 3. 把 Plasma 打进 Voltage 树
cd ~/PlasmaAOSP
SOURCE_DIR=~/voltage bash scripts/apply-all.sh
SOURCE_DIR=~/voltage bash scripts/apply-plasma-branding.sh

# 4. 编译（user，不是 userdebug）
LUNCH_TARGET=voltage_cerro-cp2a-user bash scripts/build-cerro.sh va
```

`SOURCE_DIR` 必须指向 Voltage 根目录（里面有 `build/envsetup.sh`）。也可以在本仓建 `source` → Voltage 的 symlink，然后直接 `bash scripts/apply-all.sh`。

开关见 [`docs/plasma-patch-toggles.md`](docs/plasma-patch-toggles.md)。功能说明在 [`docs/features/`](docs/features/)。

## 默认会带上什么

- 品牌名 PlasmaAOSP
- user 构建上已授权电脑的 `adb root`（`persist.sys.adb.root_ok`，保持 `ro.adb.secure=1`）
- 隐藏安装授权器 `org.plasmaos.privexec` + 预装改 API 的 InstallerX
- Settings 对三方伪装开发者选项 / ADB
- 电源菜单、通知气泡、桌面长按菜单等（见开关表）

默认**不**内置 KernelSU（`PLASMA_SUKISU_ROOT=0`），用户可自刷 Magisk/KSU。

## 本仓故意不收的东西

| 内容 | 原因 | 怎么办 |
|------|------|--------|
| Voltage / 内核 / vendor blob 整树 | 太大，上游已有 | `repo sync` + `local_manifests/cerro.xml` |
| 努比亚相机 A16 overlay | 专有 blob，不能公开 | 本地自备 `vendor/plasmaos/device/cerro-opt/overlays/camera-a16/` |
| Avium 上游 git 克隆 | 数 GB | `PLASMA_AVIUM=0`（默认）；需要时 `bash scripts/fetch-aviumui.sh` |
| Gboard APK | 体积大 | `bash scripts/fetch-gboard-prebuilt.sh` |
| 本机 `adb_keys` / 签名 pk8 | 密钥 | 各用各的 `vendor/lineage-priv/keys` |

AppJump（`PLASMA_APPJUMP=1`）还需要一份本地 [uwuAOSP](https://github.com/uwuAOSP) 树（`UWUAOSP_ROOT`，默认 `$HOME/uwuaosp`）。没有就先把开关改成 0。

InstallerX 预装 APK 在 `vendor/plasmaos/privexec/prebuilt/InstallerX.apk`（GPL-3，对应源码构建：`bash scripts/build-plasma-installerx.sh`）。

## 目录

| 路径 | 角色 |
|------|------|
| `vendor/plasmaos/` | 补丁、Settings/SystemUI 片段、overlay |
| `devices/nubia/cerro/` | 产品 mk、RRO、privexec init、预装 |
| `scripts/` | `apply-all.sh` / init / 编译 |
| `local_manifests/` | 拷到 Voltage `.repo/local_manifests/` |
| `docs/` | 功能文档与排障 |

约定给后续开发者：[`AGENTS.md`](AGENTS.md)。
