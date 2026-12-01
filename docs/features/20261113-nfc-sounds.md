# NFC 提示音

状态：源码接入，统一构建待执行；无 NFC 硬件验收。属于新版首批五项。

- **目的与来源：** 对应 WooBoxNX「禁用 NFC 提示音」，按原生 NFC 服务独立实现。来源 revision 见 `config/reference-sources.lock.json`。
- **入口与默认：** 设置 → 已连接的设备 → 连接偏好设置 → NFC → NFC 提示音。依赖 `FEATURE_NFC`；每用户 Secure `aurora_nfc_sounds_enabled`，默认 1。关闭为 0，重新开启或删除值恢复声音。
- **实际消费者：** `NfcService.playSound` 在成功/错误提示音前读取服务当前用户的设置；异步初始化 SoundPool 后播放前再次核对，防止关闭后仍执行排队音效。用户上下文或设置访问不可用时跳过提示音，不让新增设置导致服务崩溃。不影响读卡、支付路由或其他应用自行发声。
- **真相源与构建：** `patches/uwu/first-five/{nfc,settings}.patch`；同时验证 `NfcNci` 与 `NfcNciApex`，避免只支持非 APEX 版本。批次接入/撤销见 [首批说明](../../patches/uwu/first-five/README.md)。
- **验证：** 已补 NFC 设备能力、默认开启、关闭与恢复的控制器测试，以及服务中成功/失败声音关闭后恢复的单测；待确认实际编译与运行结果。
- **设备验收待做：** 有/无 NFC 设备入口行为，实际标签成功与错误提示、关闭/恢复、重启、当前用户切换。支付与应用自带声音单独回归，不能用模拟声音代表硬件通过。
