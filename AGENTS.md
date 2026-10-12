# PlasmaAOSP Agent Guide

给后续 agent 的工作约定。改代码前先读本文件、对应功能文档、以及 `docs/TROUBLESHOOTING.md`。

本仓库是 **Nubia Z60 Ultra (`cerro`)** 的定制 ROM 工程。对外系统名 **AuroraAOSP**。  
当前主线编译树是 **VoltageOS 17 (`source/`)**。旧 ASCP 基线在 `source-ascp/`；LunarisAOSP 16.2 在 `source-lunaris/` 仅作参考。PlasmaAOSP 功能必须能在上游 `repo sync` 之后重新打进去。

内部补丁目录用 `vendor/plasmaos/`、开关前缀用 `PLASMA_*`。

---

## 硬性规则

1. **不要把 `source/`（或 `source-lunaris/` / `source-ascp/`）当成真相源。** 那里只是编译/对照用的检出树，随时会被 sync / 删除覆盖。
2. **修改和新增功能必须以补丁形式落地。** 可编译验证时可以改 `source/`，但结束前必须回写到 `vendor/`、`devices/`、`patches/` 或 apply 脚本，并保证 `bash scripts/apply-all.sh` 能从干净树重放。
3. **每做一个功能，必须写一篇功能开发文档**（见下方模板）。文档要让没读过本次对话的 agent 能独立接入 AOSP。
4. **每次卡住、踩坑、误判，必须记入 `docs/TROUBLESHOOTING.md`。** 记症状、试过的方法、最终原因、解决办法。不要只记在聊天里。
5. **不要直接大段覆盖上游 SystemUI / Settings 来“顺便”带功能。**
6. **不要提交 git commit，除非用户明确要求**（见下方「Git 约定」）。用户说「搞一下 git / 提交 / commit」即视为明确要求。
7. **不要把 Plasma 补丁打进 `source-lunaris/` / `source-ascp/`。** 主线只改 `source/`（Voltage）与真相源。
8. **功能做完必须编译并刷到真机（默认热推对应模块），不要只改代码就停。** SystemUI → `m SystemUI` + `hotpush-systemui.sh --verify`；Launcher → `m Launcher3QuickStep` + `hotpush-launcher.sh`。**禁止**热推 Settings。无设备时先编完，设备一连上立刻推。
9. **刷机 / 热推后的固定循环（冷却用 recovery，禁止乱回滚旧 APK）。**
   - **禁止**在 cerro 上热推 `Settings.apk`（历史卡第二屏 / 签名问题；见 `docs/TROUBLESHOOTING.md`）。只推 SystemUI / Launcher（及明确允许的 overlay）。
   - 推完后必须持续监控：`boot_completed` / bootanim、SystemUI **pid 是否反复变**、`logcat -b crash` 是否持续 `com.android.systemui`。用 `bash scripts/watch-systemui-stability.sh`（默认 ≥60s）。仅瞬间 `pidof` **不算**通过。
   - **FAIL（崩循环 / 卡第二屏 / bootanim 不退）时的唯一降温动作：**
     1. **2 分钟内**抓齐日志（crash + 相关 systemui logcat，落到 `logs/` 或 `.work/`），**不要**先去换旧版 APK「赌能开机」。
     2. 立刻 `adb reboot recovery`（只要冷却进 recovery；**不要**默认 `reboot bootloader`，也**不要**用跨版本旧 SystemUI/Settings 覆盖）。
     3. 在主机上根据日志修代码 → 再编再热推 → **再跑同一监控** → 通过才进入下一功能。
   - 用户明确要求进 recovery 降温时，照做；修好前勿用「回滚到很旧的 extract APK」当修复手段（版本skew 会换一种崩，例如 `LauncherProxyService` NPE）。
10. **禁止偷懒式验收。** 用户报的症状要逐条对着测（例如电脑模式：小白条是否消失、是否强制横屏、原版侧滑/手势是否按预期屏蔽且退出后恢复）。只修次要问题却声称「完成」视为违规。测不过就记入 `TROUBLESHOOTING.md` 并继续修，不得用无关指标糊弄。
11. **用户说「先别弄了」时立刻停当前功能线**，只做其点名的收尾（如 git / 文档），不要夹带继续改电脑模式 / QS 等。

---

## Git 约定（硬性）

本仓库 git 真相源是 **补丁与产品定义**，不是整棵 AOSP 树。

### 何时提交
- **默认不 commit**；仅当用户明确说「提交 / commit / 搞一下 git / 存一下」时才做。
- 用户要求 git 时：先 `status` + `diff` + 最近 `log`，再只暂存该进版本库的文件，再用 HEREDOC 写清楚的 commit message，最后 `status` 确认。
- **不要 `git push`**，除非用户明确要求推远程。
- **不要**改 git config、不要 `--force` / hard reset、不要 `--no-verify`，除非用户写明。
- **不要**把 `source/`、编译产物、刷机镜像、设备私货当 commit 内容。

### 必须进 git（真相源）
- `vendor/plasmaos/`（功能补丁、AxPcMode、overlay 片段、apply 副本）
- `devices/nubia/cerro/`（产品 mk / RRO 定义；大预装 APK 仍按 `.gitignore`）
- `scripts/`、`patches/`、`docs/`（含 `docs/features/`、`docs/TROUBLESHOOTING.md`）
- `AGENTS.md`、`.gitignore`、根级说明文档
- `vendor/auroraos/` **仅**小体积可重放内容（personalizations / qs-style patches / apply 用源码片段）。大包另见下方禁止项。

### 禁止进 git
- `source/`、`source-lunaris/`、`source-ascp/`、`reference/`、`neo-reference/`、`out/`
- `.work/`、`backups/`、`logs/*.log`、本机 swap / disk-test / 临时截图
- 预编译大包：`*.apk`（产品树明确跟踪的除外）、`*.tflite`、`*.aar` 依赖仓、bootanim generated zip、SystemUI 备份 APK
- 密钥：`*.pk8`、`*.pem`、`*.keystore`、`adb_keys`、`.env`
- 嵌套 `.git/`、整棵 alphadroid / WallpaperEffects / m2repository 镜像

### Commit message
- 1–2 句，写 **为什么**，不要堆文件清单。
- 风格跟仓库最近提交（简洁英文或中英均可，保持一致）。
- 一次提交尽量一个主题；用户要「全部存盘」时可按 `vendor` / `docs+scripts` / `devices` 拆成少量清晰提交，不要把无关二进制塞进同一 commit。

### Agent 执行模板（用户要求 git 时）

```bash
git status --short
git diff --stat
git log -5 --oneline
# 按上方白名单 git add；核对无大文件 / 密钥
git commit -m "$(cat <<'EOF'
Short why-focused message.

EOF
)"
git status --short
```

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
- [ ] 功能已编译并刷到真机（规则 8）
- [ ] 若动过 SystemUI / 热推：已按硬性规则 9 监控；FAIL 时已抓日志并 `reboot recovery`（未热推 Settings、未乱回滚旧 APK）
