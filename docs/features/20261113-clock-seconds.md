# 状态栏时钟显秒

状态：设置入口已接入，统一构建待执行；无真机验收。属于新版首批五项。

- **目的与来源：** 对应 WooBoxNX 的状态栏显秒需求；独立接入 uwu 现成的 `Clock.CLOCK_SECONDS`，没有复制 MyOS Hook。WooBoxNX revision 见 `config/reference-sources.lock.json`。
- **入口与消费者：** 设置 → 显示 → 状态栏时钟显秒；写每用户 Secure `clock_seconds`。SystemUI `Clock.onTuningChanged` 由既有 TunerService 监听，时钟更新、息屏停表与用户切换沿用上游。
- **默认与恢复：** 默认 0；打开为 1，关闭为 0。删值恢复默认，不需要重启 SystemUI。不额外建立高频定时器。
- **真相源与构建：** `patches/uwu/first-five/settings.patch`，目标 `Settings`，并构建 `SystemUI` 核对消费者。接入/完整撤销见 [首批说明](../../patches/uwu/first-five/README.md)。
- **验证：** 已补默认值与开关存储往返测试；XML 解析通过。编译、测试运行与设备结果仍需分别确认。
- **设备验收待做：** 秒数实时更新，关闭恢复分钟显示；12/24 小时、深浅色、锁屏/息屏、字体缩放、重启和用户切换。观察时钟宽度与相邻状态图标是否重叠。
