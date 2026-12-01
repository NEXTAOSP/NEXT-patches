# 数字健康：打开应用前询问用途

| 项 | 内容 |
|----|------|
| 状态 | 源码已接入（未进产品包，未进入 `source/` 编译树） |
| 日期 | 2026-11-24 |
| 开关 | `AURORA_DIGITAL_HEALTH=0`（默认不预装） |
| 上游基线 | uwuAOSP 17.0.182 |

## 1. 用户能看到什么

- 系统应用「数字健康」里打开「打开选定应用前先询问用途」，并挑选要管的应用。
- 打开这些应用时，先出现全屏询问：这次要做什么。未填写并确认前，应用界面被挡住。
- 点「先不用」回到桌面，不进入该应用。
- 确认后应用继续使用，用途显示在可拖动的悬浮窗上；点悬浮窗可改用途，点关闭只藏起提醒。
- 同一应用在约 15 分钟内再次回到前台时不再提问，只显示上次用途。

不做什么：

- 不改 AMS / SystemUI / Launcher，因此不是内核级拦截启动，而是无障碍覆盖层在目标应用窗口出现后立刻挡住。
- 不预装进当前 ROM 产品包，避免影响正在进行的编译。
- 不接管桌面、系统界面、输入法、权限控制器和安装器。

## 2. 为什么做成独立应用

离开 `source/` 也能重放：真相源在 `vendor/auroraos/digitalhealth/`。不打 frameworks 补丁，Soong 模块在拷进编译树之前不会被当前构建解析。

## 3. 真相源与 apply

| 角色 | 路径 |
|------|------|
| 应用 | `vendor/auroraos/digitalhealth/` |
| 准备脚本 | `scripts/prepare-uwu-digitalhealth.sh` |
| 主机检查 | `python3 scripts/test-uwu-digitalhealth.py` |
| 产品包 | **未接线**。不要写入 `vendor/auroraos/product/auroraos.mk` 或 `vendor/uwu` 的 `PRODUCT_PACKAGES`，除非明确要编进 ROM |

准备（会占用 `source/` 锁；有正在跑的托管编译时会拒绝）：

```bash
python3 scripts/test-uwu-digitalhealth.py
# 仅在确认不占用当前编译后再执行：
bash scripts/prepare-uwu-digitalhealth.sh
```

幂等：目标目录不存在则拷入；已存在且内容一致则通过；内容不一致则失败，不覆盖。

以后若要编进 ROM：在 `vendor/uwu/config/common.mk` 用 `wildcard vendor/aurora-digitalhealth/Android.bp` 包一层 `PRODUCT_PACKAGES += AuroraDigitalHealth`，与 Native Complements 相同，避免空目录拖垮 make。

## 4. AOSP 落点

| 路径 | 改动类型 | 说明 |
|------|----------|------|
| `vendor/aurora-digitalhealth/`（准备后） | 整目录拷贝 | `android_app` `AuroraDigitalHealth`，`system_ext` priv-app |
| frameworks / SystemUI / Launcher | 无 | 本轮刻意不改，以免影响编译 |

## 5. 实现要点

- `SettingsActivity`：总开关 + 应用列表。
- `AppPickerActivity`：启动器应用多选。
- `IntentWatchService`：无障碍服务，看前台 `TYPE_APPLICATION` 窗口。
- `OverlayController`：`TYPE_ACCESSIBILITY_OVERLAY` 全屏询问框；用途条可拖动并记住位置。
- `AccessibilityEnabler`：总开关通过 `WRITE_SECURE_SETTINGS` 增删本服务，保留其它无障碍服务。
- 包名校验与 `scripts/test-uwu-digitalhealth.py` 中的正则一致。

## 6. 上游更新后怎么做

1. 只改 `vendor/auroraos/digitalhealth/`。
2. 跑 `python3 scripts/test-uwu-digitalhealth.py`。
3. 需要进树时再 `bash scripts/prepare-uwu-digitalhealth.sh`。
4. 不要为了「编进去」去改正在构建的 `source/`。

## 7. 验证

- 主机：`python3 scripts/test-uwu-digitalhealth.py`。
- 编译：本轮**未**把模块拷进 `source/`，也未加入 `PRODUCT_PACKAGES`，不能宣称已随 ROM 编过。
- 真机（待预装后）：开/关总开关、空列表、选中应用、填写后打开、取消回桌面、拖动悬浮窗、改用途、15 分钟内再进同一应用、无障碍已开 TalkBack 时共存。

## 8. 搜索关键词

`AuroraDigitalHealth`、`org.auroraaosp.digitalhealth`、`IntentWatchService`、`OverlayController`、`AURORA_DIGITAL_HEALTH`

## 9. 相关文档

- 开关：`docs/aurora-patch-toggles.md`
- 分层：本功能独立于 apply 链
