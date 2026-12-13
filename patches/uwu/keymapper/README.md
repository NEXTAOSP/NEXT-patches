# keymapper：系统级按键映射与实体键反馈

- 设计/状态：[docs/features/20261210-key-mapping-plan.md](../../../docs/features/20261210-key-mapping-plan.md)
- 基线：uwuAOSP 17.0.184 / AuroraAOSP rebrand
- 应用：`vendor/auroraos/keymapper/`（`AuroraKeyMapper`，platform 签名、product 特权应用）
- 系统侧：`AuroraKeyMapper.java` + `PhoneWindowManager` 的 `interceptKeyBeforeQueueing` 钩子
- 应用入口：`bash scripts/apply-aurora-keymapper.sh`

覆盖：短按/长按/双击映射；息屏仍拦截；动作含媒体、启动应用、广播、发送按键、静音/振动/响铃；
实体键按压边缘反馈（`TYPE_SYSTEM_OVERLAY`，可调强度/左右）；软件三态警报滑块 QS 磁贴；JSON 导出/导入。
