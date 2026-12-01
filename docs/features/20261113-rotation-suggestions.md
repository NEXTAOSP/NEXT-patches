# 旋转建议按钮

状态：源码接入，统一构建待执行；无真机验收。属于新版首批五项。

- **目的与来源：** 提供 Shinkai「悬浮旋转按钮」的用户控制能力；参考 `shinkai/settings` 的 `additional_settings.xml`。复用 uwu 的 `Settings.Secure.SHOW_ROTATION_SUGGESTIONS` 和 `DisplayRotation`，没有另建 Shinkai 的同义开关或复制旋转服务。
- **入口：** 设置 → 显示 → 旋转建议按钮。放在公共显示页，覆盖普通手机与使用分设备状态旋转页的折叠屏。仅在支持旋转且非低内存设备上显示；自动旋转关闭时，由上游决定建议按钮的显示条件。
- **状态与恢复：** 每用户 Secure `show_rotation_suggestions`，默认 1；关闭为 0，重新打开或删除该值恢复默认。调用已有 ContentObserver 链，不要求重启。
- **真相源：** `patches/uwu/first-five/settings.patch`；公共控制器为 `AuroraTogglePreferenceController`。来源与基线 revision 记录在 `config/reference-sources.lock.json`、`patches/uwu/first-five/series.json`。批次接入与撤销方式见 [首批说明](../../patches/uwu/first-five/README.md)。
- **验证：** XML 已解析；控制器默认值测试已补。实际编译结果以批次日志为准，不能把补丁重放成功视为 Android 编译通过。
- **设备验收待做：** 锁定竖屏后旋转设备，开/关分别观察建议；验证自动旋转、三键/手势导航、横竖屏和用户切换。不支持的设备不显示入口；重启后值保留。
