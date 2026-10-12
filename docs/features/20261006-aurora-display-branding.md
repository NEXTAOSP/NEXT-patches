# 展示名 AuroraAOSP（不改内部 ID）

| 项 | 内容 |
|----|------|
| 状态 | 已接入 apply 链 |
| 日期 | 2026-10-06 |
| 开关 | 无（`apply-plasma-branding.sh` 总是跑） |
| 上游基线 | VoltageOS 17（`source/`） |

## 1. 用户能看到什么

- 欢迎页 / 关于 / Plus 标题 / 桌面设置名 / Quickspace PSA：写 **AuroraAOSP**。
- 软件能读的 ROM 名：`ro.voltage.version`、`ro.voltage.fingerprint`、`ro.plasmaaosp.build`、`ro.auroraaosp.*` 值为 `AuroraAOSP-…`。
- 不做什么：不改 `vendor/plasmaos` 目录、`PLASMA_*` 开关、`org.plasmaos.*` 包名、`lunch voltage_cerro`、`PRODUCT_BRAND := nubia` 伪装。

## 2. 真相源与 apply

| 角色 | 路径 |
|------|------|
| 属性 | `devices/nubia/cerro/plasma_branding.mk` |
| 文案 | `vendor/plasmaos/personalizations/res/values*/plasma_strings.xml`、Launcher branding/PSA、SukiSU 提示 |
| apply | `scripts/apply-plasma-branding.sh`（`apply-cerro-lunaris-build.sh` 末尾） |

干净树：`bash scripts/apply-all.sh` 或 `bash scripts/apply-plasma-branding.sh`。

## 3. 真机

`ro.*` 和 Settings 文案在 **system / Settings 重编刷入** 后才变。`ro.voltage.version` / `ro.voltage.fingerprint` 只由 `vendor/voltage/config/version.mk` 写出；不要在 `plasma_branding.mk` 再 `PRODUCT_SYSTEM_PROPERTIES` 一遍（`post_process_props` 会因重复赋值失败）。

## Drawable branding (2026-10-12)

| 资源名 | 替换 | apply |
|--------|------|-------|
| Settings `@drawable/voltage_logo` | `vendor/auroraos/branding/settings/res/drawable/voltage_logo.png`（aurora orb） | `apply-aurora-branding.sh` |
| SetupWizard `@drawable/logo` | 同上 → `logo.png` | 同上 |
| SystemUI `@drawable/ic_voltage_logo` | `ic_voltage_logo.xml` Aurora 圆标 | 同上 |
