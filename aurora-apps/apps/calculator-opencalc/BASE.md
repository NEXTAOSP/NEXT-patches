# calculator — 计算器

| 项 | 内容 |
|----|------|
| 基座 | OpenCalc（clementwzk/OpenCalc，1537★；原 Darkempire78 仓已转移） |
| 上游 | https://github.com/clementwzk/OpenCalc.git |
| license | GPL-3.0 |
| 包名 | `org.auroraos.calculator`（namespace 保持 `com.darkempire78.opencalculator`） |
| 构建 | `setup-app.sh calculator` → `./gradlew :app:assembleDebug` |
| 补丁 | `patches/0001-aurora-rebrand-and-icon.patch`（25 行纯文本）；图标由 setup-app.sh 按 png 体系部署 |

## 打样记录（2026-10-08，已验证）

- 基线 + Aurora 定制版均真机跑通（NX721J / VoltageOS 17），M3 动态取色正常
- 产物：`upstream/app/build/outputs/apk/debug/app-debug.apk`（`org.auroraos.calculator.debug`）
- 定制内容：applicationId、图标背景色 `app_icon_background_color` → Aurora 紫容器 #E9DDFF、
  图标（adaptive 前景 png + legacy png）由 setup-app.sh 部署
- 应用名保持功能性命名（Calculator/计算器），不改品牌

## 构建环境

同 `aurora-apps/README.md`（JDK21 + /mnt/data/android-sdk）。无 submodule、无特殊本地配置，
是**套件里最简单的重放样例**。AGP 8.8 会自动补装 platforms;android-35。

## 待办

- [ ] 毛玻璃：历史面板/抽屉浮层加 auroraHaze（OpenCalc 无 Compose 底栏，天然浮层少）
- [ ] release 签名 + 收产物进 devices/.../prebuilts/aurora-apps/
