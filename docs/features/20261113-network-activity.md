# 隐藏网络流量箭头

状态：源码接入，统一构建待执行；无真机验收。属于新版首批五项；WLAN/移动数据共用一项控制，不拆开计数。

- **目的与来源：** 对应 WooBoxNX 的 WLAN/移动数据活动箭头控制；按 uwu 原生信号管线独立实现，不移植 MyOS 类 Hook。来源 revision 见 `config/reference-sources.lock.json`。
- **入口与状态：** 设置 → 显示 → 隐藏网络流量箭头；每用户 Secure `aurora_hide_network_activity`，默认 0。保留设备原有 `config_showActivity` 策略；上游本就不显示箭头的设备，关闭隐藏也不会强行显示。
- **实际消费者：** `ConnectivityConstantsImpl` 通过已有的用户感知 `SecureSettingsRepository` 观察状态；WLAN 和移动信号 ViewModel 同时处理箭头与容器显隐，覆盖 View 与 Compose 容器分支。关闭后恢复当前流量状态，不要求重启；不会修改网络连接、信号强度或流量统计。
- **真相源与构建：** `patches/uwu/first-five/{frameworks-base,settings}.patch`；目标 `SystemUI`、`Settings`。接入/完整撤销见 [首批说明](../../patches/uwu/first-five/README.md)。
- **验证：** 已补 WLAN/移动数据开关与恢复的 Flow 测试，并更新依赖此接口的测试夹具；测试是否实际运行以批次记录为准。
- **设备验收待做：** 有持续流量、空闲、双 SIM、WLAN 切换、飞行模式、用户切换、横竖屏；确认隐藏后无空白箭头容器，恢复不依赖流量变化或重启。原有位置化 ViewModel 消费处也应检查。
