# PlasmaAOSP Agent Guide

给后续 agent 的工作约定。改代码前先读本文件、对应功能文档、以及 `docs/TROUBLESHOOTING.md`。

本仓库是 **Nubia Z60 Ultra (`cerro`)** 的定制 ROM 工程。对外系统名 **PlasmaAOSP**。  
当前主线编译树是 **VoltageOS 17 (`source/`)**。旧 ASCP 基线在 `source-ascp/`；LunarisAOSP 16.2 在 `source-lunaris/` 仅作参考。PlasmaAOSP 功能必须能在上游 `repo sync` 之后重新打进去。

内部补丁目录用 `vendor/plasmaos/`、开关前缀用 `PLASMA_*`。

---

## 硬性规则

1. **不要把 `source/`（或 `source-lunaris/` / `source-ascp/`）当成真相源。** 那里只是编译/对照用的检出树，随时会被 sync / 删除覆盖。
2. **修改和新增功能必须以补丁形式落地。** 可编译验证时可以改 `source/`，但结束前必须回写到 `vendor/`、`devices/`、`patches/` 或 apply 脚本，并保证 `bash scripts/apply-all.sh` 能从干净树重放。
3. **每做一个功能，必须写一篇功能开发文档**（见下方模板）。文档要让没读过本次对话的 agent 能独立接入 AOSP。
4. **每次卡住、踩坑、误判，必须记入 `docs/TROUBLESHOOTING.md`。** 记症状、试过的方法、最终原因、解决办法。不要只记在聊天里。
5. **不要直接大段覆盖上游 SystemUI / Settings 来“顺便”带功能。**
6. **不要提交 git commit，除非用户明确要求。**
7. **不要把 Plasma 补丁打进 `source-lunaris/` / `source-ascp/`。** 主线只改 `source/`（Voltage）与真相源。

---

## 目录与真相源

| 路径 | 角色 |
|------|------|
| `vendor/plasmaos/` | PlasmaAOSP 功能真相源（补丁、overlay、Settings/SystemUI 片段、apply 副本） |
| `vendor/aviumui/` | Avium 应用/时钟克隆 |
| `devices/nubia/cerro/` | cerro 产品定义、RRO、预装、`plasma_branding.mk` |
| `patches/` | 根级 unified diff |
| `scripts/` | init / apply / build；新功能必须挂进 apply 链 |
| `docs/plasma-patch-toggles.md` | 补丁开关（`KEY=0\|1`，前缀为 `PLASMA_*`） |
| `docs/features/` | **每个功能一篇开发文档** |
| `docs/TROUBLESHOOTING.md` | **固定排障日志** |
| `source/` | **VoltageOS 17** 主线编译树，**可删可重下** |
| `source-voltage` | 指向 `source/` 的兼容 symlink |
| `source-ascp/` | 旧 ASCP sixteen-qpr2 树（只读对照） |
| `source-lunaris/` | LunarisAOSP 16.2 参考树 |
| `reference/`、`neo-reference/` | 其它对照 ROM，只读 |

`source/` 里出现的 Plasma 改动若还没回写 vendor：

```bash
bash scripts/extract-source-drift-to-vendor.sh
```

---

## 补丁形式（必须）

按可维护性从高到低选一种。**禁止**只改 `source/` 而不留下可重放产物。

### A. Unified diff（小改动首选）
### B. Python 上下文补丁（易漂移的 Java/Kotlin 首选）— MARKER 用 `// PlasmaOS: ...`
### C. Vendor 文件副本 + apply 脚本
### D. 明确禁止：只改 source 就结束；把补丁打进 source-lunaris / source-ascp

细节约定与旧版相同：幂等、可检测、锚点稳定、参数收 `SOURCE_DIR`。

---

## 新功能标准流程

1. 查重：`docs/features/README.md`、`docs/plasma-patch-toggles.md`
2. 写 `docs/features/<id>-<slug>.md` 草稿
3. 实现到 `vendor/` / `devices/` / `patches/` / `scripts/`
4. 挂 apply 链与开关
5. 补全文档与索引
6. 验证：`bash scripts/apply-all.sh`、`bash scripts/validate-plasmaaosp-tree.sh`
7. 踩坑写入 `docs/TROUBLESHOOTING.md`

品牌可见名统一 **PlasmaAOSP**（欢迎页 / About / Plus 设置标题）。重放品牌：

```bash
bash scripts/apply-plasma-branding.sh
```

---

## 上游更新后如何重放

```bash
# Voltage 主线（示例）
bash scripts/init-voltage-source.sh   # 或既有 sync 脚本
bash scripts/apply-all.sh
bash scripts/apply-plasma-branding.sh
bash scripts/sync-status.sh
```

---

## 日常命令

```bash
bash scripts/apply-all.sh
SOURCE_DIR=$PWD/source bash scripts/apply-plasma-sukisu.sh
bash scripts/build-cerro.sh va   # 或 Voltage lunch + mka bacon
SKIP_APPLY=1 bash scripts/build-cerro.sh va
bash scripts/validate-plasmaaosp-tree.sh
```

下载默认走 `scripts/proxy-env.sh`（flclash `127.0.0.1:7890`）。

---

## 完成前自检

- [ ] `source/` 改动已回写补丁 / vendor / apply
- [ ] 干净树上 `apply-all.sh` 可重放
- [ ] 开关与 `docs/features/` 已更新
- [ ] 坑已写入 `docs/TROUBLESHOOTING.md`
- [ ] 未把 `source-lunaris/` / `source-ascp/` 当主线
- [ ] 用户可见系统名为 **PlasmaAOSP**（非 ArtistAOSP / 裸 VoltageOS）
