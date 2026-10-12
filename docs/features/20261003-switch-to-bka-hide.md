# 关掉 libc 环境隐藏，改用 Neotric BKA 隐藏

| 字段 | 内容 |
|------|------|
| 状态 | **已接入 apply（待 bacon / 真机验证）** |
| 日期 | 2026-10-03 |
| 开关 | `AURORA_ROM_HIDE=0`、`AURORA_SPOOF_DEV_SETTINGS=0`、`AURORA_BKA_HIDE=1` |
| 对照 | Neotric-OS `android_frameworks_base@bka`；调研见 [20261003-romhide-peers-sunos-neotric-pixelos.md](20261003-romhide-peers-sunos-neotric-pixelos.md) |
| 动机 | 环境隐藏多且不准（含错误 dm 伪装）会被检测成更不安全；先去掉，只保留 BKA 那套按应用 / PI / Keybox 路径 |

---

## 1. 决策

1. **删除环境隐藏行为**：Voltage/Axion 自带的 `custom_rom_hide` 用 **no-op stub** 盖掉（不是只关 toggle——上游 bionic 里本来就有实现）。
2. **关掉全局三方 spoof-dev**（`AURORA_SPOOF_DEV_SETTINGS=0`）。
3. **启用 BKA 风格**：
   - 按应用隐藏开发者/ADB Settings（`HideDeveloperStatusUtils`）
   - HideAppList UI（框架侧 Voltage 已有 `HideAppListCache` / `HideAppListUtils`）
   - `PropImitationHooks`（GMS/Finsky PI + 游戏机型表等）
   - `KeyboxImitationHooks`（需用户导入 keybox；**不预置私钥**）

旧 RomHide 排除页 / `RomHideExcludeUtils` 从 Personalizations 下线。

---

## 2. 真相源与 apply

| 路径 | 作用 |
|------|------|
| `vendor/auroraos/bionic/custom_rom_hide_stub.cpp` | 环境隐藏 stub |
| `vendor/auroraos/bka-hide/` | BKA utils / Settings UI / res / integrate |
| `scripts/apply-aurora-bka-hide.sh` | apply 入口 |
| `scripts/apply-aurora-system.sh` | `AURORA_ROM_HIDE=0` 时装 stub |
| `docs/aurora-patch-toggles.md` | 上述三个开关 |

```bash
bash scripts/apply-all.sh   # 或
SOURCE_DIR=$PWD/source bash scripts/apply-aurora-bka-hide.sh
```

---

## 3. 用户可见

设置 → Personalizations → 隐私：

- **隐藏开发者状态**（按应用）
- **隐藏应用列表**（按应用；写 `Settings.Secure.HIDE_APPLIST`）

Keybox / PIF：prefs 由 `apply-aurora-bka-hide.sh` 注入隐私页（`KeyboxDataPreference` + 社区拉取）；需有 `pref_with_delete` 布局；**默认不内置 keybox（不把私钥打进树）**。

设置 → AuroraAOSP Plus → 隐私：

- **导入 Keybox XML**：本地选文件（明文 XML 或 base64）
- **从社区获取 Keybox**：下载公开社区源（YuriKey：`raw.githubusercontent.com/Yurii0307/yurikey/main/key`，jsDelivr 镜像兜底），校验 `AndroidAttestation` 后写入 `Settings.Secure.keybox_data`，并 force-stop GMS/Vending

```bash
# 也可 adb 写入（明文 XML）
settings put secure keybox_data "$(cat your-keybox.xml)"
```

社区 keybox 随时可能被吊销；ROM 只提供拉取入口，不保证 STRONG / 长期可用。

---

## 4. 验证清单

- [ ] `source/bionic/libc/bionic/custom_rom_hide.cpp` 含 `AuroraOS: custom_rom_hide stub`
- [ ] 三方进程读 mounts **不再**被改成 dm-0..4
- [ ] 未勾选 HideDeveloper 的 app：仍能读到真实 `adb_enabled`
- [ ] 勾选后：该包 `Settings.Global.ADB_ENABLED` → 0
- [ ] GMS unstable 进程能走到 `PropImitationHooks.setProps`（log / 行为）
- [ ] 无 keybox 时 Keybox 路径空操作；导入后 `KeyProviderManager.isKeyboxAvailable()` 为 true
- [ ] bacon 过 Settings / frameworks / bionic

---

## 5. 刻意不做

- 不把 Neotric `CertifiedKeyboxOverlay` 里的 **私钥** 打进树
- 不恢复 libc mounts/props/sepolicy 过滤
- 不写死官机 dm 编号
