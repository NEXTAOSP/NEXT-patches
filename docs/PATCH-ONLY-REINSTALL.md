# PlasmaAOSP 纯补丁换机指南（无需保留 source/）

本项目设计为：**所有定制保存在 `devices/`、`vendor/`、`scripts/`，`source/` 可随时删除并重新 `repo sync`。**

## 本机应保留什么

```
PlasmaAOSP/
├── devices/nubia/cerro/     # 设备树、相机/温控/NubiaParts
├── vendor/plasmaos/         # SystemUI/Settings/Launcher/补丁脚本
├── vendor/aviumui/          # Avium 应用克隆
├── scripts/                 # init / apply / build
├── .repo/local_manifests/   # cerro 设备 manifest
├── docs/
└── backups/migration-20260712/  # 功能归档 + 聊天记录
```

**不要保留** `source/`（约 200GB+，含 `.repo`）。

## 换机后从零编译

```bash
# 0. 代理（按需）
# 见 scripts/proxy-env.sh

# 1. 安装 repo
bash scripts/install-repo.sh

# 2. 下载 ASCP sixteen-qpr2 + cerro 设备树
bash scripts/init-source.sh
# 中断可续: bash scripts/resume-sync.sh
# 仅刷新上游: bash scripts/sync-ascp-upstream.sh

# 3. uwuAOSP（跳转应用弹窗）
bash scripts/clone-uwuaosp.sh

# 4. 预装包
# AGC: devices/nubia/cerro/prebuilts/apps/AGC/AGC8.7.250.apk
bash scripts/fetch-gboard-prebuilt.sh

# 5. 应用全部补丁（核心步骤）
bash scripts/apply-all.sh

# 6. 编译
bash scripts/build-cerro.sh va
```

增量编译：`SKIP_APPLY=1 bash scripts/build-cerro.sh va`

## 补丁链覆盖的功能

| 功能 | 真相源 | apply 脚本 |
|------|--------|------------|
| QS 时钟/分屏/芯片样式 | `vendor/plasmaos/systemui/` | `apply-plasma-qs-infinity.sh` |
| 锁屏胶囊过滤静音通知 | `vendor/plasmaos/avium/snippets/` | `apply-plasma-avium.sh` |
| 相机稳定性 | `devices/nubia/cerro/` | `apply-cerro-features-to-source.sh` |
| NubiaParts/风扇/温控 | `devices/.../NubiaParts-mirror/` | 同上 |
| About → PlasmaAOSP | `devices/.../artist_cerro.mk` | 同上 |
| ROM zip 命名 | `vendor/plasmaos/patches/version.mk.artist` | 同上 |
| Personalizations 设置 | `vendor/plasmaos/personalizations/` | `apply-plasma-system.sh` |
| Avium 万象时钟 | `vendor/aviumui/` | `apply-plasma-avium.sh` |
| uwuAOSP Plus | `~/uwuaosp/` + vendor | `apply-plasma-appjump.sh` |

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
- `docs/plasma-patch-toggles.md` — 补丁开关
