# RomHide 环境对照与优化（cerro / 官机基线）

| 字段 | 内容 |
|------|------|
| 状态 | **已被更大决策覆盖**：整段 libc 环境隐藏改为 stub（见 [20261003-switch-to-bka-hide.md](20261003-switch-to-bka-hide.md)）；dm 乱伪装随 stub 一并失效 |
| 开关 | `AURORA_ROM_HIDE=1`（整功能保留） |
| 真相源 | `vendor/auroraos/bionic/custom_rom_hide.cpp` + `vendor/auroraos/romhide/` |
| 官机基线目录 | [`docs/baselines/cerro-stock-romhide-20261002/`](../baselines/cerro-stock-romhide-20261002/)（symlink：`cerro-stock-romhide-latest`） |
| 重抓脚本 | `bash scripts/capture-romhide-env-baseline.sh` |
| 抓取设备 | NX721J / PQ83A01，serial `320243913409`，2026-10-02 |
| 官机版本 | NebulaAIOS 2.0.13，Android 16，`user` / `release-keys` |

---

## 1. 官机环境（对照真相）

### 1.1 身份 / props

| 项 | 官机值 |
|----|--------|
| fingerprint | `nubia/CN_PQ83A01/PQ83A01:16/BQ2A.250705.001-BP2A.250605.031.A3/20260612.181220:user/release-keys` |
| display.id | `NebulaAIOS2.0.13_NX721J` |
| MiFavor / baseline | `NebulaOS2.0` |
| `ro.build.type` / `tags` / `debuggable` | `user` / `release-keys` / `0` |
| `ro.secure` / `ro.adb.secure` | `1` / `1` |
| security_patch | `2026-05-01`（system + vendor） |
| voltage/lineage/modversion / adb.root / privexec 类 props | **全部空**（不存在） |
| magisk / ksu / plasma 泄漏 props | **无** |

### 1.2 Bootloader（本抓取机已解锁）

| prop | 值 |
|------|-----|
| `ro.boot.verifiedbootstate` | `orange` |
| `ro.boot.flash.locked` | `0` |
| `ro.boot.vbmeta.device_state` | `unlocked` |
| `ro.boot.veritymode` | `enforcing` |

说明：这是**已解锁官机**基线，不是出厂 locked。shell 读 `/proc/cmdline` 被拒。

### 1.3 挂载 / dm（重点）

system-as-root + AVB verity：

| 路径 | 实际设备 | major:minor | mapper |
|------|----------|-------------|--------|
| `/` | `/dev/block/dm-9` | 254:9 | `system-verity` |
| `/system` | **不是独立挂载点**（与 `/` 同设备） | 254:9 | ↑ |
| `/system_ext` | `dm-10` | 254:10 | `system_ext-verity` |
| `/product` | `dm-11` | 254:11 | `product-verity` |
| `/vendor` | `dm-12` | 254:12 | `vendor-verity` |
| `/odm` | `dm-15` | 254:15 | `odm-verity` |

其它：

- mounts **无** magisk / ksu / `/data/adb` / overlay 挂载行
- `/proc/filesystems` **有** `nodev overlay`
- `/debug_ramdisk` **目录存在**（空），**无对应 mount**
- `addon.d` / `init.d` / `TWRP` / `/data/adb` / `su`：**均不存在**
- SELinux：`Enforcing`；shell 看不到 policy 内容
- vintf：**无** lineage/voltage 关键字

原始 dumps 见基线目录 `00`–`13` 与 `pulled/`。

### 1.4 当前 RomHide 错误伪装（问题说明）

`custom_rom_hide.cpp` 把 mounts/stat 硬改成旧布局：

- mounts：`/system→dm-0`，`/vendor→dm-1`，`/product→dm-2`，`/system_ext→dm-3`，`/odm→dm-4`；根也倾向改成 `dm-0`
- `kPartitionDmMap` + `spoof_stat` / `spoof_statx`：把分区 `st_dev` 改成 `DM_MAJOR` + minor 0..4

对 cerro 官机视图来说，这比「不改」更假。

---

## 2. 已敲定修改（先记录，**尚未改代码**）

### 决策：删除 dm 乱伪装

**范围（要删/停用的）：**

1. mounts/mountinfo 里把设备节点改写成 `dm-0..4` 的逻辑  
   - `kMountDm[]`  
   - `write_spoofed_mount_line()` 中替换 `/dev/block/...` / `/dev/root` 的分支  
   - 根挂载被改成 `dm-0` 的兜底
2. 按路径伪造分区 major:minor 的逻辑  
   - `kPartitionDmMap[]` / `DM_MAJOR`（若仅服务于该伪装则可一并删）  
   - `custom_rom_hide_spoof_stat` / `spoof_statx` 里对分区 `st_dev` / `stx_dev_*` 的改写

**明确不做（本次）：**

- **不**整段删除 RomHide / 不关 `AURORA_ROM_HIDE`
- **不**改成写死官机的 `dm-9/10/11/12/15`（号码会漂）
- **暂不**动：magisk/ksu 等 mount 关键字过滤、custom props 清空、路径 block、cmdline 解锁态伪装、sepolicy/vintf 过滤、memfd 替换等（另案讨论）

**改完后预期：** 三方读 mounts/stat 看到**真实** dm；若 Plasma 本身也是 `*-verity` 布局，应更接近官机。仍过滤明显 root/自定义痕迹。

**落地时改哪里：**

| 文件 | 动作 |
|------|------|
| `vendor/auroraos/bionic/custom_rom_hide.cpp` | 去掉上述 dm 伪装；若 mounts 仍需 `rw→ro` 可单独保留（**未敲定**，落地时再定） |
| apply / integrate 链 | 确保 source 里的副本随 vendor 重放 |
| 本文档 | 改完后把状态改为「已接入」，补验证结果 |

**验证（落地后）：**

1. 刷 Plasma → `bash scripts/capture-romhide-env-baseline.sh` → 与 `cerro-stock-romhide-latest` 比 `03` / `07` / `12`
2. 用三方/测试进程读 `/proc/self/mounts` 与 `stat("/")`，确认**不再**被改成 `dm-0..4`
3. 确认 magisk/ksu 等关键字过滤仍生效

---

## 3. 尚未敲定（仅备忘，别当任务）

| 项 | 现象 | 备注 |
|----|------|------|
| 过滤 `/proc/filesystems` 的 `overlay` | 官机有该行，hide 会删 | 可能「比官机更干净」 |
| cmdline → green/locked | 本基线机是 unlocked | 对齐出厂 locked vs 对齐本机需另定 |
| fingerprint / Nebula 品牌 props | Plasma 与 nubia 官机不同 | 属身份伪装，另案 |

---

## 4. 对照：[aospa-shadedark](https://github.com/aospa-shadedark/) 怎么藏（2026-10-02 查）

公开树里**没有**我们这种 bionic `custom_rom_hide`（`android_bionic` / `system_core` / `frameworks_native` 均无 `custom_rom_hide*` / `rom_hide*`）。

他们主路径是 **AOSPA「隐藏开发者状态」**（按应用白名单）：

| 层 | 内容 |
|----|------|
| Utils | `frameworks/base/.../HideDeveloperStatusUtils.java` |
| 钩子 | `Settings.Global` / `Secure` 的 `getInt`：名单内应用读 `adb_enabled` / `adb_wifi_enabled` / `development_settings_enabled` 时固定返回 `0` |
| 名单 | `Settings.Secure.HIDE_DEVELOPER_STATUS`（包名逗号列表） |
| UI | `ParanoidSettings` → `HideDeveloperStatusSettings`（应用多选） |

**和 Plasma 的差别（概念上）：**

| | aospa-shadedark | AuroraAOSP 现在 |
|--|-----------------|-----------------|
| 层次 | 基本只在 **Settings API** | **libc RomHide**（全进程视图）+ Settings 伪装 |
| 开发者/ADB | 用户勾选哪些 app 藏 | `AURORA_SPOOF_DEV_SETTINGS`：凡三方 uid 读这三项都变 `0`（更粗） |
| mounts / maps / cmdline / dm | 无（公开树未见） | 有（含待删的 dm-0..4 乱伪装） |
| props / sepolicy / vintf / 路径 | 无（公开树未见） | 有（voltage/lineage/adb.root 等） |
| 排除名单 | 开发者状态：opt-in 要藏的 app | RomHide：opt-out 要看真相的 app（`RomHideExclude*`） |

结论：shadedark 这条线是「别让指定 app 看见开了调试」；我们是「尽量让三方看到的文件系统/属性像官包」+「三方一律看不见调试开关」。两者不互相替代；缺 Play Integrity / keybox 一类仍都不在上述公开树里。

参考组织页：<https://github.com/aospa-shadedark/>

延伸对照（Nameless/SunOS、NeotricOS、PixelOS）：  
[`20261003-romhide-peers-sunos-neotric-pixelos.md`](20261003-romhide-peers-sunos-neotric-pixelos.md)

---

## 5. 相关路径

- 实现：`vendor/auroraos/bionic/custom_rom_hide.cpp`
- 接入：`vendor/auroraos/romhide/integrate_rom_hide.py`
- 开发者设置伪装：`vendor/auroraos/settings/patches/patch_settingsprovider_spoof_dev.py`（`AURORA_SPOOF_DEV_SETTINGS`）
- 开关：`docs/aurora-patch-toggles.md` → `AURORA_ROM_HIDE`
- 基线：`docs/baselines/cerro-stock-romhide-20261002/README.md`
