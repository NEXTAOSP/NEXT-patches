# AuroraAOSP 纯补丁换机指南（无需保留 source/）

本项目设计为：**所有定制保存在 `devices/`、`vendor/`、`scripts/`，`source/` 可随时删除并重新 `repo sync`。**

## 本机应保留什么

```
AuroraAOSP/
├── devices/nubia/cerro/     # 设备树、相机/温控/NubiaParts
├── vendor/auroraos/         # SystemUI/Settings/Launcher/补丁脚本
├── vendor/aviumui/          # Avium 应用克隆
├── scripts/                 # init / apply / build
├── .repo/local_manifests/   # cerro 设备 manifest
├── docs/
└── backups/migration-20260712/  # 功能归档 + 聊天记录
```

**不要保留** `source/`（约 200GB+，含 `.repo`）。

## 换机后从零编译

当前基线是 uwuAOSP，不是旧 ASCP/Voltage。旧 `apply-all.sh` / `apply-cerro-lunaris-build.sh` 会拒绝操作 uwu 树。

```bash
# 0. 代理（按需）
# 见 scripts/proxy-env.sh

# 1. 初始化并同步 uwuAOSP 基线
bash scripts/init-source.sh
# 或：bash scripts/init-uwu-source.sh init
#     JOBS=4 bash scripts/init-uwu-source.sh sync
#     bash scripts/init-uwu-source.sh verify

# 2. 接入 cerro 设备树并 sync，再按官方 bringup 迁成 uwu_cerro
bash scripts/prepare-uwu-cerro-manifest.sh
# 然后在 source/ 中 repo sync，并：
#   source build/envsetup.sh
#   uwu product migrate lineage apply --device cerro --type phone --telephony

# 3. 按需重放 uwu 补丁（例如 first-five），不要跑旧全量 apply 链
# python3 scripts/apply-uwu-first-five.py apply

# 4. 编译（用户级 systemd；默认 lunch uwu_cerro-cp2a-userdebug && uni otapackage）
bash scripts/build-cerro.sh
# 模块增量示例：
# python3 scripts/start-uwu-build.py --product uwu_cerro-cp2a-userdebug SystemUI
```

## 补丁链覆盖的功能

| 功能 | 真相源 | apply 脚本 |
|------|--------|------------|
| QS 时钟/分屏/芯片样式 | `vendor/auroraos/systemui/` | `apply-aurora-qs-infinity.sh` |
| 锁屏胶囊过滤静音通知 | `vendor/auroraos/avium/snippets/` | `apply-aurora-avium.sh` |
| 相机稳定性 | `devices/nubia/cerro/` | `apply-cerro-features-to-source.sh` |
| NubiaParts/风扇/温控 | `devices/.../NubiaParts-mirror/` | 同上 |
| About → AuroraAOSP | `devices/.../artist_cerro.mk` | 同上 |
| ROM zip 命名 | `vendor/auroraos/patches/version.mk.artist` | 同上 |
| Personalizations 设置 | `vendor/auroraos/personalizations/` | `apply-aurora-system.sh` |
| Avium 万象时钟 | `vendor/aviumui/` | `apply-aurora-avium.sh` |
| uwuAOSP Plus | `~/uwuaosp/` + vendor | `apply-aurora-appjump.sh` |

## 删除本机 source/

```bash
# 先回写 source 漂移到 vendor（可选）
bash scripts/extract-source-drift-to-vendor.sh

# 确认删除
YES=1 bash scripts/purge-source.sh
```

## 外部依赖

| 路径 | 用途 |
|------|------|
| `~/uwuaosp/` | Pop-Up View / uwu 合并 |
| `~/InfinityX_cerro_src/` | 可选，刷新 Infinity QS 到 vendor |
| AGC APK | 相机预装 |

## 归档文档

- `backups/migration-20260712/FEATURES-FINAL.md` — 聊天里修好的功能最终状态
- `backups/migration-20260712/CHAT-TRANSCRIPT.jsonl` — 完整聊天记录
- `docs/aurora-patch-toggles.md` — 补丁开关
