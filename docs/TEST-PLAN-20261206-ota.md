# AuroraAOSP 2026-12-06 增量 OTA 完整测试与验收清单

> 目标产品：`uwu_cerro-cp2a-userdebug`（`otapackage`）
> 用途：编译完成后按本清单逐项自动化 + 真机验收；发现任何问题立即记录、修复并复测。

---

## 0. 构建产物与静态完整性核验（刷机前必检）

- [x] **构建退出状态**：`aurora-uwu-build-20261206-123730-442023.service` 完成，`result.json` 中 `status == "succeeded"` 且 `exit_code == 0`（耗时 `01:51:49`）。
- [x] **OTA 产物存在**：`source/out/target/product/cerro/uwu_cerro-ota.zip`（4.7 GB，4,944,150,184 字节，`signed by SignApk`，含 `payload.bin` / `metadata` / `care_map.pb` / `otacert`）。
- [x] **关键模块与类/资源核对**：
  - [x] `SystemUI.apk`（55.7 MB）包含：`VolumePanelStyle`、`StyledVolumePanelLook`、`VolumePanelSlider`、`AuroraPowerMenuComposeDialog`、`AuroraPowerMenuConfig`、`prismSurfaceGlass`，以及 `volume_dialog_oneui.xml`、`volume_dialog_myui.xml`、`volume_dialog_expand_button.xml`。
  - [x] `uwuSettingsExt.apk`（101.0 MB）包含：`VolumePanelSettingsActivity`、`PowerMenuSettingsActivity` 且已在 `AndroidManifest.xml` 声明。
  - [x] `AuroraPrismStudio.apk`（6.9 MB）已生成，包含更新后的 `SystemVolumePanelSpec`、`SystemPowerMenuSpec`、`PrismSystemBridge`。
  - [x] `AuroraProxy.apk`（7.4 MB）编译通过且 `ZeroTierClient` 正常打包。
  - [x] `services.jar`（25.3 MB）已生成。
- [x] **补丁重放校验**：`python3 scripts/apply-uwu-volume-power-prism.py check --require-applied` 返回 `applied=True`。

---

## 1. PenguinOS 多样式音量面板 + Prism 引擎

### 1.1 默认态与兼容性
- [ ] 默认状态（跟随系统/原生 AOSP）：按音量键弹出原生样式，滑动/点击/静音抽屉/字幕按钮/设置按钮正常。
- [ ] 开启「单应用音量（`show_app_volume`）」并播放媒体：活跃应用滑条正常出现，**应用图标保持彩色原貌**（不被强制单色 tint）。

### 1.2 五种样式逐一验证（入口：`设置拓展 → 界面 → 音量面板多样式`）
- [ ] **原生 AOSP（`0`）**：标准竖条弹出、滑入动画、响铃抽屉正常。
- [ ] **Expandable 胶囊（`1`）**：半透明无滑块胶囊，点击底部展开按钮多音频流弹性滑入，图标在填充覆盖时自动反色，响铃按钮采用半透明自定义样式。
- [ ] **One UI 卡片（`2`）**：折叠态单胶囊 + 顶部三点；点击展开窗口平滑居中，显示标题栏、字幕/单应用音量/设置按钮（点击跳转声音设置）与底部流名称标签；收起恢复贴边。
- [ ] **MyUI 极简（`3`）**：深色/浅色主题自适应磨砂卡片，5dp 细轨 + 图标下置；展开含通知流与底部“完成”胶囊 + 设置图标；折叠态下方独立圆形字幕按钮正常。
- [ ] **ColorOS 液态条（`4`）**：Prism 液态玻璃药丸 + 白色底升填充；
  - [ ] 连续按音量键时触发**贴边收缩动效**，3 秒无操作或触摸时恢复；关闭「连续按键贴边收缩」后不再收缩。
  - [ ] 手指拖动调节时触发**弹性加宽**；关闭「拖动时弹性加宽」后不再加宽。

### 1.3 高自定义与 Prism 联动
- [ ] **左右侧切换**（`volume_panel_on_left`）：左侧/右侧切换后，5 种样式与展开动画方向均正确无裁切。
- [ ] **自动隐藏延时**（1.5s–10s）：调为 2s / 6s，实测无操作后按设定时间收起。
- [ ] **圆角半径覆写**（0–36dp）：调节后胶囊/卡片圆角实时变化。
- [ ] **Prism 液态玻璃联动**：在 `Prism Studio → 玻璃与动画` 切换「音量面板液态玻璃」及调节模糊/高光参数，音量面板实时生效；关闭全局玻璃或存在 `safe_mode.flag` 时安全回退无闪烁/崩溃。
- [ ] **恢复默认**：点击「恢复音量面板默认设置」，全部项恢复默认且重启后保持一致。

---

## 2. RisingOS / EvolutionX 可自定义电源菜单 + Prism 引擎

### 2.1 交互网格与就地编辑（长按电源键 / 电源+音量上）
- [ ] **默认弹出**：Compose 网格居中弹出，背景模糊与遮罩浓度正常，中文界面无硬编码英文残留。
- [ ] **编辑模式**：点击右上角编辑图标进入「排列磁贴」：
  - [ ] 长按任意磁贴拖拽排序，松手后位置正确更新并触发触感反馈。
  - [ ] 拖动磁贴右下角缩放手柄，支持 **1–4 列 × 1–3 行** 实时缩放（≥2 列显示图标+跑马灯文字，1 列显示紧凑图标+小标题）。
  - [ ] 点击磁贴右上角 `×` 移除至底部「添加快捷操作」区，点击底部芯片可重新加回。
  - [ ] 点击「重置」可恢复默认排版。
- [ ] **横竖屏独立布局持久化**：竖屏与横屏分别调整布局，关闭再打开及重启 SystemUI 后各自布局保持不变。

### 2.2 全量动作与高级重启验证（入口：`设置拓展 → 界面 → 自定义电源菜单`）
- [ ] **关机 / 重启**：开启「滑动确认」时进入滑动条（滑至 78%+ 触发，未滑满回弹取消）；关闭「滑动确认」时单击直接执行。
- [ ] **高级重启 6 项**（开启「高级重启菜单」后点击重启进入子菜单）：
  - [ ] 重启系统（System）
  - [ ] 重启界面（SystemUI：验证正常重载且不会卡出 LegacyGlobalActions）
  - [ ] 恢复模式（Recovery，检查 `ShutdownUi` 文案）
  - [ ] 引导程序（Bootloader）
  - [ ] Fastbootd（检查 `ShutdownUi` 显示「正在重启至 Fastbootd…」）
  - [ ] 下载模式（Download）
- [ ] **截屏**：单击触发**全屏截屏**；**长按触发区域截屏**（验证非编辑态长按回调有效）。
- [ ] **手电筒（`torch`）**：点击可正常开关后置闪光灯。
- [ ] **其他勾选动作**：紧急呼叫、锁定模式、飞行模式、响铃/静音、系统设置、错误报告等勾选后均正常展示与执行。

### 2.3 安全边界、视觉风格与回退
- [ ] **锁屏呼出开关**（`lockscreen_enable_power_menu`）：关闭后安全锁屏界面无法呼出电源菜单；开启后可呼出。
- [ ] **安全锁屏高级重启保护**（`aurora_power_menu_advanced_reboot_secured`）：关闭时锁屏下不显示高级重启子菜单；开启后允许。
- [ ] **视觉风格与参数**：切换「Prism 液态玻璃 / MD3 Expressive / 极简描边」、列数（2–4 列）、圆角（8–36dp）、遮罩浓度（0–85%）、隐藏编辑按钮，均实时生效。
- [ ] **Prism Studio 联动**：在 `Prism Studio → 玻璃与动画` 切换「电源菜单液态玻璃」及调节参数，电源菜单实时生效。
- [ ] **切回原生 AOSP 模式**：关闭「自定义交互网格电源菜单」，弹出原生 `GlobalActionsDialogLite` 且仍尊重已勾选的动作列表。
- [ ] **恢复默认**：点击「恢复电源菜单默认设置」后全部配置复原。

---

## 3. Aurora Display Optics（屏幕光学与色彩）

- [ ] 默认全关时亮度调节、息屏、AOD、截屏、刷新率切换与原生完全一致。
- [ ] **伪 DC 调光**：开启后将亮度拉低至阈值以下，`adb shell dumpsys color_display` 确认物理背光锁定阈值之上、`dcScale < 1.0`、截屏亮度正常、息屏/AOD 正常熄灭；QS 磁贴一键开关正常。
- [ ] **极暗模式**：拖动强度滑杆平滑变暗且不低于安全底线；重启后自动关闭；QS 磁贴正常。
- [ ] **屏幕颜色校准**：亮度曲线 5 点拖拽（PCHIP 无超调）与 60Hz ↔ 120Hz 刷新率切换色彩实时平滑过渡；快速预设与重置正常。

---

## 4. Prism 统一液态玻璃、ColorOS 连贯时钟与锁屏

- [ ] `Prism Studio` 启动正常，切换主题包 / 导出 / 恢复默认 MD3 Expressive 无崩溃。
- [ ] 锁屏时钟字形液态玻璃、QS 面板与元素液态玻璃、桌面搜索栏与 Recents Dock 玻璃渲染正常。
- [ ] 仿 ColorOS 连贯解锁时钟动画在锁屏上滑跟手形变与飞入桌面落点无闪烁/错位。

---

## 5. Aurora System Proxy & ZeroTier 互联

- [ ] `AuroraProxy` 正常打开，与 `aurora_proxy_daemon` 通信、代理开关、分应用规则与流量统计正常。
- [ ] 打开 ZeroTier 状态页：确认读取 `IZeroTierSystem` 状态正常（`getLastError` 反射兼容不崩溃），连接/断开与接口状态展示正常。

---

## 6. 系统稳定性与日志回归检查

- [ ] 刷入 OTA 后正常开机进桌面，无重启循环（bootloop）。
- [ ] `adb logcat -d -b crash` 无 `SystemUI`、`system_server`、`uwuSettingsExt`、`AuroraPrismStudio`、`AuroraProxy` 的 FATAL 崩溃。
- [ ] `adb logcat -d | grep "avc: denied"` 核查无阻断音量面板、电源菜单、Prism 桥接或代理服务的 SELinux 拒绝。
- [ ] 基础日常功能回归：Wi-Fi / 移动网络 / 蓝牙音频 / 通话 / 摄像头 / 指纹解锁 / 充电与休眠唤醒正常。

---

## 7. 问题跟踪与修复记录

| 编号 | 所属模块 | 现象与复现步骤 | 根因定位 | 修复方案 | 复测结果 |
|---|---|---|---|---|---|
| #1 | 设备环境（overlayfs） | 刷入 OTA 开机后 `phone` / `bluetooth` / `vending` / `interconnect` 多进程 `SIGSEGV`（`ExecuteNterpImpl`） | 此前 `adb remount` 残留 `/mnt/scratch/overlay/{system,system_ext,product}/upper` 的 12-04/12-05 旧文件遮蔽新 OTA | 清空 `/mnt/scratch/overlay/{system,system_ext,product}/{upper,work}/*` 并重启，并记入 `TROUBLESHOOTING.md` | 已修复（`phone`/`bluetooth`/`SystemUI` 0 崩溃） |
| #2 | 设备环境（odex/缓存） | 清 overlay 后 `Settings` 报 `SIGTRAP`（`nterp0_op_unused_e4`）、`acore` 报 `LinkageError`；`uwuSettingsExt` 与 `PrismStudio` 被 `/data/app` 旧包遮蔽 | 旧 `/data/dalvik-cache` 与 `/data/app` 残留安装遮蔽新 `/system_ext/priv-app` | `pm uninstall` 移除 `/data/app` 遮蔽包 + `cmd package compile -m verify -f -a` 全量重验 | 已修复（全机 0 崩溃） |
| #3 | `uwuSettingsExt`（音量/电源设置页） | 打开 `VolumePanelSettingsActivity` / `PowerMenuSettingsActivity` 闪退 | 调用 `Settings.Secure/System.*ForUser(..., UserHandle.USER_CURRENT)`，非系统多用户权限触发 `SecurityException: INTERACT_ACROSS_USERS_FULL` | 统一改为 `UserHandle.myUserId()`，同步更新真相源 | 已修代码，增量 OTA 编译中（待复测） |
| #4 | `SystemUI`（Compose 电源菜单） | 关闭 `AuroraPowerMenuComposeDialog` 时 `SystemUI` 崩溃（`IllegalStateException: State is 'DESTROYED' and cannot be moved to 'STARTED'`） | `dismiss()` 在 `super.dismiss()` 之前发 `ON_DESTROY`，导致 `super.dismiss()` 内部回调 `onStop()` 时生命周期已销毁 | `dismiss()` 改为先调用 `super.dismiss()` 再发 `ON_DESTROY`，`onStop()` 增加 `isAtLeast(STARTED)` 守卫，同步更新真相源 | 已修代码，增量 OTA 编译中（待复测） |
