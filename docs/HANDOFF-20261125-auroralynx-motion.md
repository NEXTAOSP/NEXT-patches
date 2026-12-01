# AuroraLynx 动画 / 底栏交接（2026-11-25，0140）

接手人：Cursor。给 Cursor 的消息见文末，可直接复制。

## 一句话

仓库在 `/data/AuroraAOSP`。AuroraLynx 是其中的 Rust recovery 界面（`crates/skyward-ui`），
通过 `vendor/auroraos/skyward-devices/patches/` 的补丁栈从上游 `kirklin/skyward` 重放。
当前栈到 **`0140-md3e-android17-unified-battery.patch`**。

## 环境与命令

- Android 源码树 `source/`，uwuAOSP 17.0.182，产品 `uwu_cerro-cp2a-userdebug`（Nubia Z60 Ultra / cerro）。
- 补丁栈物化：`bash scripts/fetch-skyward.sh`。
- 应用 Skyward 到 AOSP 树并编 recovery：
  `bash scripts/build-aurora-skyward.sh "$PWD/source" uwu_cerro-cp2a-userdebug recoveryimage`
- Soong 段允许 swap、`AURORA_SKYWARD_JOBS=10`；OOMPolicy 仍 continue。
- 宿主测试：`cargo test --locked -p skyward-ui -p skyward-preview`。

## 0140 已完成（相对 0139）

- MD3E 状态栏电池改为 Android 17 Compose `UnifiedBattery`：24×13 圆角壳体、右侧极柱、电量从左裁剪填充、0–9 SVG 字形、充电闪电叠在右缘（无极柱）、浅/深色与充电绿/低电红按 `BatteryColors`。
- 实现：`crates/skyward-ui/src/battery_aosp17.rs`；`status_bar` 按 `width_dp(charging)` 让位。Miuix 电池未改。

## 当前状态

- 补丁栈 0001–0140 物化到 `.work/skyward/sources/95eca53a…`，
  `cargo test --locked --offline -p skyward-ui -p skyward-preview` **397 项全过**。
- `recovery.img` 未因本轮电池改动重编；旧镜像不含 0140。
- 真机未验收；未 commit/push。

## 未完成

1. Miuix 底栏与新主页的 **style-matrix / motion_shots 截图**。
2. **真机**验收。
3. recovery.img 重编产物核对。

## 规则（AGENTS.md）

- 默认不 commit、不 push。改动落在补丁里，不能只改临时物化树。
- 长构建不要占满 agent 会话；交付说明改动、验证、未完成项。
