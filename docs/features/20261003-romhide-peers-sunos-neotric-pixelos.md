# 三家 ROM 隐藏对照：Nameless(SunOS) / NeotricOS / PixelOS

| 字段 | 内容 |
|------|------|
| 状态 | 调研（2026-10-03） |
| 对照对象 | [SunOS-Project](https://github.com/SunOS-Project)（Nameless→SunOS）、[Neoteric-OS](https://github.com/Neoteric-OS)、[PixelOS-AOSP](https://github.com/PixelOS-AOSP) |
| 我方基线 | Plasma `AURORA_ROM_HIDE` + `AURORA_SPOOF_DEV_SETTINGS`；官机 dm 决策见 [20261002-romhide-stock-baseline-dm-spoof.md](20261002-romhide-stock-baseline-dm-spoof.md) |
| shadedark | 见上篇 §4（仅 HideDeveloperStatus） |

**总览一句话：** 这三家公开树都**没有**我们这种 bionic `custom_rom_hide`（不拦 mounts/maps/props 视图）。他们主攻 **Play Integrity 属性伪装（PropImitation）+ Keybox 证书链伪装**；其中只有 **NeotricOS（bka）** 还保留「按应用藏调试 / 藏应用列表」。

---

## 1. 总表（相对 Plasma）

| 能力 | Plasma | Nameless→SunOS | NeotricOS | PixelOS |
|------|--------|----------------|-----------|---------|
| libc 环境隐藏（mounts/maps/props/sepolicy…） | ✅ `custom_rom_hide` | ❌ | ❌ | ❌ |
| 开发者/ADB Settings 伪装 | ✅ 三方 uid **一律**假 `0` | ❌（16.2 未见） | ✅ **按应用**勾选（bka） | ❌（seventeen 未见；旧 release 说明曾提过） |
| 隐藏应用列表（对指定观察者） | 另有 Power Hub / RomHide 排除等 | ❌ | ✅ `HideAppList`（bka） | ❌ |
| GMS/Play Integrity `Build.*` 伪装 | ❌（vendor 无此套） | ✅ `PropImitationHooks` | ✅ 同族 + **游戏机型表** | ✅ `PropImitationHooks` |
| Keybox / 密钥证明伪装 | ❌ | ✅ `KeyboxImitationHooks` + Settings 导入 | ✅（实现形态不同）+ Overlay | ✅ + Settings 导入 |
| 认证 props 资源 | — | `android_vendor_gms_spoof` | 同名仓库 | 无独立 `gms_spoof` 仓库（props 多半进 overlay/array） |

查的默认分支：SunOS `android_frameworks_base@16.2` / `android_bionic@varuna`；Neotric `frameworks_base@bka`（`cnb` 已剥掉 Hide*）；PixelOS `android_frameworks_base@seventeen`（另有 `fifteen`）。

---

## 2. Nameless → SunOS

组织：[github.com/SunOS-Project](https://github.com/SunOS-Project)（XDA：Nameless 更名 SunOS 并开源）。

### 有什么

1. **`PropImitationHooks`**（`frameworks/base/.../PropImitationHooks.java`）  
   - 进程启动改 `Build` 反射字段。  
   - **GMS unstable / Play 商店**：读 `Settings.Secure.PIF_DATA` / `FETCHED_PIF`，否则用 `config_certifiedBuildProperties` / `vendor_gms_spoof`。  
   - **Google Photos** → 伪装 Pixel 1；**Netflix** → 自定义 MODEL；**ARCore** → stock fingerprint。  
   - 可 `persist.sys.pihooks.disable.gms_props` 关掉。

2. **`KeyboxImitationHooks`（`util.sun`）**  
   - Keystore2：`generateKey` 用 keybox 生成证明链，`onGetKeyEntry` 返回缓存伪装条目。  
   - Settings：`KeyboxDataPreference` 导入 keybox XML。

3. **`android_vendor_gms_spoof`**  
   - `CertifiedPropsOverlay` + `gms_certified_props.json`。

### 没有什么

- **无** `custom_rom_hide.cpp`（bionic 无此文件）。  
- **无** `HideDeveloperStatusUtils` / Settings.java 挂钩（16.2 搜 0 命中）。  
- 即：**不藏「开了调试」给任意银行 app**，也不藏 mounts；主打 **过 GMS/PI + 证明链**。

---

## 3. NeotricOS（Neoteric-OS）

组织：[github.com/Neoteric-OS](https://github.com/Neoteric-OS)。

### 分支注意

| 分支 | HideDeveloper / HideAppList / PropImitation / Keybox |
|------|------------------------------------------------------|
| **bka** | 都有 |
| **cnb** | frameworks 树里 **看不到** Hide*/PropImitation/Keybox（像拆掉或未合入） |

以下以 **bka** 为准。

### 有什么

1. **HideDeveloperStatus**（与 AOSPA/shadedark 同思路）  
   - `util.neoteric.HideDeveloperStatusUtils`  
   - Settings UI：`security/HideDeveloperStatusSettings.kt`（版权头含 **Nameless-AOSP**）  
   - 勾选包读 `adb_enabled` / `adb_wifi_enabled` / `development_settings_enabled` → `0`

2. **HideAppList**  
   - `HideAppListUtils` + `HideAppListSettings.kt`  
   - 名单在 `Settings.Secure.HIDE_APPLIST`：对这些「观察者」藏应用列表（不是 libc RomHide）。

3. **`PropImitationHooks`**  
   - 同样有 GMS/Finsky PI 伪装、ARCore、Netflix。  
   - **额外**：硬编码多组游戏包 → 伪装成 ROG6 / S24U / OP8P / 小米等机型（`packagesToChange*`）。

4. **`KeyboxImitationHooks`（`util.neoteric`）**  
   - 与 SunOS/PixelOS「生成整条链」不同：更像 **改已有 attestation 叶子证**（剥 TEE tag 704/705/… 再重签）+ `KeyProviderManager`。  
   - `vendor_neoteric`：`CertifiedKeyboxOverlay`；另有 `android_vendor_gms_spoof`。

### 没有什么

- **无** libc `custom_rom_hide`。  
- 环境视图（mounts/dm/props 给三方）**不**靠系统层统一滤。

---

## 4. PixelOS

组织：[github.com/PixelOS-AOSP](https://github.com/PixelOS-AOSP)。

### 有什么

1. **`PropImitationHooks`**（seventeen / fifteen 都有）  
   - 与 SunOS 同族：GMS/Finsky PI、Photos→Pixel1、Netflix、ARCore、feature 伪装；seventeen 用 `util.custom.KeyProviderManager`。

2. **`KeyboxImitationHooks`（`util.custom`）**  
   - 与 SunOS 同型：`generateKey` + `onGetKeyEntry` 缓存。  
   - Settings：`development/KeyboxDataPreference.java`（十七）。

### 没有什么 / 不确定

- seventeen **无** `HideDeveloperStatus`（Settings.java 0 命中）。  
- 部分 GSI/release 说明写过「hide developer options status」——更像旧 fifteen/旁支，**当前 seventeen 主 frameworks 未见**。  
- **无** `custom_rom_hide`；无独立 `android_vendor_gms_spoof` 仓库（认证 props 多半在 array/overlay）。

---

## 5. 和 Plasma 怎么对照（读法）

| 你要解决的问题 | 这三家靠什么 | Plasma 现在靠什么 |
|----------------|--------------|-------------------|
| 银行/检测读 mounts、magisk、自定义 props、sepolicy | （公开树）基本不靠系统 hide | `custom_rom_hide` |
| 「别让 app 发现开了 USB 调试」 | 仅 Neotric **按应用**；SunOS/PixelOS seventeen 无 | 三方 uid **全局** spoof |
| Play Integrity / GMS 机型指纹 | 三家都有 PropImitation（±游戏表） | **没有**这套 |
| 硬件证明 / keybox | 三家都有（实现细节不同） | **没有** |
| 对齐红魔官机 dm 布局 | 无关（他们不做 dm 伪装） | 有错误 dm-0..4；**已敲定删除、未改代码** |

结论：

- 若目标是 **「环境长得像官机」** → 继续优化我们的 RomHide（先删 dm 乱伪装），别指望从这三家抄 libc 层——他们公开树里就没有。  
- 若目标是 **「过商店/PI / 证明」** → 这三家（及 AOSPA 系）的 PropImitation + Keybox 才是对照源；和 RomHide 是另一条线。  
- Neotric 的 HideDeveloper / HideAppList 更接近 shadedark；我们已有更粗的全局 spoof，按应用白名单是可选细化，不是他们的环境隐藏替代品。

---

## 6. 主要源码入口（便于复查）

| ROM | 入口 |
|-----|------|
| SunOS | `SunOS-Project/android_frameworks_base@16.2` → `PropImitationHooks.java`, `util/sun/Keybox*.java`；`android_vendor_gms_spoof@master`；Settings `KeyboxDataPreference` |
| Neotric | `Neoteric-OS/android_frameworks_base@bka` → `PropImitationHooks.java`, `util/neoteric/{HideDeveloperStatusUtils,HideAppListUtils,Keybox*}.java`；Settings `security/Hide*Settings.kt`；`android_vendor_neoteric` CertifiedKeyboxOverlay |
| PixelOS | `PixelOS-AOSP/android_frameworks_base@seventeen` → `PropImitationHooks.java`, `util/custom/Keybox*.java`；Settings `KeyboxDataPreference` |
| Plasma | `vendor/auroraos/bionic/custom_rom_hide.cpp`；`settings/patches/patch_settingsprovider_spoof_dev.py` |

本地镜像：`neo-reference/` 目前是刷机镜像，**不是** frameworks 源码树；本次以 GitHub 公开树为准。

## 7. 2026-11-22 续：相对当前 uwu 17.0.182

完整对照、Keybox/PIF 利弊与证据边界见 [20261122-uwu-neoteric-aospa-hide-compare.md](20261122-uwu-neoteric-aospa-hide-compare.md)。结论摘要：uwu 环境隐藏不少 Neoteric/shadedark 的 HideDeveloper；Keybox/PIF 保留 uwu 整链实现；产品侧补 HideDeveloper，不移植 HideAppList/游戏机型表/libc rom-hide。
