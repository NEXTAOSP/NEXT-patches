# 允许应用降级

状态：源码接入，统一构建待执行；无安装场景与真机验收。属于新版首批五项。

- **目的与来源：** 采用 Shinkai 的安装版本控制能力；参考 `shinkai/frameworks-base` 的 `InstallPackageHelper.java` 与 Settings 配置。来源 revision 见 `config/reference-sources.lock.json`。
- **入口：** 设置 → 应用 → 允许应用降级。仅管理员且未被禁止安装/调试策略限制时可配置；提示明确说明数据风险和影响所有用户。
- **实际消费者：** `InstallPackageHelper` 对已安装、非 SDK library 应用进行版本检查时读取 Global `pm_downgrade_allowed`；默认 0，开启为 1。不改签名验证、不取消普通安装权限，不放宽 APEX 或保留数据但已卸载应用的规则；系统应用在正式构建中的预装版本下限仍保留。
- **恢复：** 关闭立即恢复后续安装的上游版本限制；不会自动把已经降级的应用升级，也不会恢复被旧版本改变的数据。全局设置不属于逐应用白名单。
- **真相源与构建：** `patches/uwu/first-five/{frameworks-base,settings}.patch`，基线见 `series.json`；目标 `services.core`、`Settings`。接入/完整撤销见 [首批说明](../../patches/uwu/first-five/README.md)。
- **验证：** 已补默认关闭、管理员权限、安装/调试策略限制与 Global 开关往返测试；Android 构建与测试运行结果待批次日志确认。
- **设备验收待做：** 同签名新旧版本 APK，分别在关闭/开启/恢复关闭时安装；不同签名必须仍拒绝。正式构建验证系统预装版本下限，另测 APEX、SDK library、跨用户和保留数据重装未被扩大放行。测试应用使用可丢弃数据。
