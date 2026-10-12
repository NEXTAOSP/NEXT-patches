# cerro 官方系统（NebulaAIOS）环境基线 — RomHide 对照用

**抓取时间：** 2026-10-02T16:56+08:00  
**设备：** NX721J / PQ83A01（serial `320243913409`）  
**系统：** NebulaAIOS 2.0.13（Android 16，`user` / `release-keys`）  
**用途：** 刷 AuroraAOSP 后对比 `custom_rom_hide` 伪装是否贴近官机；优化环境隐藏时以本目录为「真机真相」。

决策与改动清单（含「删除 dm 乱伪装」、尚未改代码）见：  
[`docs/features/20261002-romhide-stock-baseline-dm-spoof.md`](../../features/20261002-romhide-stock-baseline-dm-spoof.md)

重抓（同一脚本）：

```bash
ANDROID_SERIAL=320243913409 bash scripts/capture-romhide-env-baseline.sh
```

---

## 身份摘要

| 项 | 官机值 |
|----|--------|
| fingerprint | `nubia/CN_PQ83A01/PQ83A01:16/BQ2A.250705.001-BP2A.250605.031.A3/20260612.181220:user/release-keys` |
| display.id | `NebulaAIOS2.0.13_NX721J` |
| MiFavor / baseline | `NebulaOS2.0`（`ro.build.MiFavor_version` / `ro.vendor.feature.baseline_name`） |
| type / tags / debuggable | `user` / `release-keys` / `0` |
| secure / adb.secure | `1` / `1` |
| security_patch | `2026-05-01`（system + vendor 一致） |

RomHide 会清空的 custom props（`ro.voltage.*` / `ro.lineage.*` / `service.adb.root` 等）在官机上**全部为空**——目标应是「不存在」而不是「伪装成别的值」。

---

## 与当前 RomHide 行为的关键差异（优化优先）

### 1. dm 编号：硬编码 `dm-0..4` 与官机不符

官机（AVB verity + system-as-root）：

| 挂载点 | 实际设备 | major:minor | mapper 名 |
|--------|----------|-------------|-----------|
| `/`（含 `/system` 目录） | `/dev/block/dm-9` | 254:9 | `system-verity` |
| `/system` | **不是独立挂载点**（与 `/` 同 dm-9） | 254:9 | ↑ |
| `/system_ext` | `dm-10` | 254:10 | `system_ext-verity` |
| `/product` | `dm-11` | 254:11 | `product-verity` |
| `/vendor` | `dm-12` | 254:12 | `vendor-verity` |
| `/odm` | `dm-15` | 254:15 | `odm-verity` |

`custom_rom_hide.cpp` 里 `kMountDm` / `kPartitionDmMap` 仍按旧布局把  
`/system→dm-0, /vendor→dm-1, /product→dm-2, /system_ext→dm-3, /odm→dm-4` 硬编码。  
对 cerro 官机视图来说，这是**假的**；刷 Plasma 后若仍按 0..4 伪装，检测读 mounts/stat 会和官机差一截。

底层 logical 也有 `system_a→dm-2` 等，但**实际挂载的是 `*-verity` 节点**，不是 raw `_a`。

### 2. `/proc/filesystems` 含 `overlay`

官机 `nodev overlay` **存在**。RomHide 对三方进程会**删掉** overlay 行——伪装后反而比官机「更干净」，可能被反作弊当成异常。

### 3. Bootloader 状态（本机已解锁）

本抓取设备：

- `ro.boot.verifiedbootstate=orange`
- `ro.boot.flash.locked=0`
- `ro.boot.vbmeta.device_state=unlocked`
- `ro.boot.veritymode=enforcing`

RomHide 会把 cmdline 里的 orange/unlocked 改成 green/locked。  
**本基线是已解锁官机**，不是出厂 locked 对照。应用层若只读 `ro.boot.*`（不经 hide），仍会看到 orange；若走 `/proc/cmdline`（经 hide），会变成 green——与**本机真实 unlock 官机**不一致。优化时要分清「对齐出厂 locked」还是「对齐当前这台已解锁官机」。

shell 读 `/proc/cmdline` / `/proc/bootconfig` 被拒绝；应用侧是否可读需刷 Plasma 后用测试 APK 再验。

### 4. 路径 / root 痕迹

| 路径 | 官机 |
|------|------|
| `addon.d` / `init.d` / `TWRP`（各分区） | 均不存在 |
| `/data/adb`、magisk/ksu 路径、`su` | 均不存在 |
| `/debug_ramdisk` | **目录存在**（空），**无对应 mount** |
| mounts 含 magisk/ksu/overlay/`/data/adb` | **无** |
| maps 含 lineage/voltage/magisk/ksu | **无**（shell 视角） |

RomHide 过滤 mounts 里的 `/debug_ramdisk` 关键字：官机 mounts **没有**该行，过滤无影响；目录本身保留是对的。

### 5. SELinux

- `getenforce=Enforcing`
- policy 文件可读列表正常；**shell 不能读** `/sys/fs/selinux/policy` 内容（`ls` 可见 ~1.5MB）
- 拉下来的 `plat_property_contexts` / `plat_seapp_contexts` / `vendor_property_contexts` **无** lineage/adbroot/voltage/ksu 真命中（仅有 `operating_voltage` / `checksum` 误匹配）

### 6. VINTF / 包

- vintf xml **无** lineage/voltage 关键字
- 无 magisk/ksu/apatch 等包；大量 `cn.nubia.*` / `com.zte.nebula*`
- system 包约 362，三方约 26；adb/开发者选项当前为开（抓取时）

---

## 文件索引

| 文件 | 内容 |
|------|------|
| `00-identity.txt` | 型号 / fingerprint / type |
| `01-getprop-full.txt` | 完整 `getprop` |
| `02-props-romhide-focus.txt` | RomHide spoof 相关 + boot lock |
| `03-proc-*.txt` / `03-mount-analysis.txt` | mounts / mountinfo / filesystems / cmdline |
| `04-paths-root-markers.txt` | addon.d / su / `/data/adb` / debug_ramdisk |
| `05-selinux.txt` | enforce + sepolicy 路径 |
| `06-maps-keywords.txt` | maps 关键字 |
| `07-partitions-dm.txt` / `12-system-as-root-dm-detail.txt` | dm / mapper / stat |
| `08-vintf.txt` | vintf 列表与关键字 |
| `09-packages-settings.txt` | 包与 adb settings |
| `10-buildprop-greps.txt` | 分区 build.prop 抽样 |
| `11-props-extra-boot.txt` | nebula/nubia + 全部 `ro.boot.*` |
| `13-ro-build-product-props.txt` | `ro.build.*` / `ro.product.*` 等 |
| `pulled/` | property/seapp contexts 原文 |

刷完 Plasma 后建议用同一脚本再出一份 `cerro-plasma-romhide-YYYYMMDD/`，对 `03`/`02`/`12` 做 diff。
