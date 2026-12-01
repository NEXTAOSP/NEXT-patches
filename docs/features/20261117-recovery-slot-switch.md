# Recovery 切换系统活动槽位

本文记录 AOSP recovery。Cerro 启用 Skyward 时使用 Skyward 的槽位切换入口。参见 [Skyward recovery](20261122-skyward-recovery.md)。

| 项 | 值 |
|----|-----|
| 入口 | Recovery → Advanced → **Switch active slot** |
| 真相源 | `patches/uwu/recovery-slot-switch/recovery.patch` |
| 重放 | `python3 scripts/apply-uwu-recovery-slot-switch.py check|apply|revert` |
| 目标 | `uwu_cerro-cp2a-user` 的 `recovery` 模块 |

## 行为

- 仅在 A/B 设备显示有效操作；`ro.boot.slot_suffix` 为空时提示不支持。
- 读取当前槽位的 `_a` / `_b`，把另一个槽位交给
  `android.hardware.boot.IBootControl/default` 的 `setActiveBootSlot()`。
- 通过 `AServiceManager_getService()` 直接查找 HAL，最多等待约 5 秒；
  recovery 未启动 boot control 服务时明确提示不可用，不会卡住 UI。
- 切换后停留在 recovery 并打印新槽位；由用户选择 Reboot system now 生效。
  不自动重启，避免误操作。

## 接入点

| 文件 | 改动 |
|------|------|
| `recovery_ui/include/recovery_ui/device.h` | 新增 `SWITCH_SLOT = 22` |
| `recovery_ui/device.cpp` | Advanced 菜单新增 `Switch active slot` |
| `recovery.cpp` | `SwitchActiveSlot()` + 菜单动作分发 |
| `Android.bp` | `librecovery_defaults` 显式链接 `libbinder_ndk` |

补丁基于当前 cerrro/uwu recovery 工作区（其中另有既有的 sideload 相关本地改动），
只包含本功能的差异；重放脚本沿用 `apply-uwu-first-five.py` 的锁、基线与回滚流程。

## 验证

- [x] user 版本 `recovery` 模块编译通过（2026-11-17）。
- [ ] 真机测试阻塞：2026-11-17 sideload 到 47% 时手机从 USB 掉线且未重新枚举，需重新上电/插线后继续。
- [ ] 真机切换 A→B 后重启，确认 `ro.boot.slot_suffix` 变为 `_b`；再切回 A。
- [ ] 确认 boot control HAL 在 recovery 中可用；若不可用，保留明确错误提示并记录设备差异。

## 注意

- 该操作只改 bootloader 的下次启动槽位，不复制、不校验目标槽位内容；目标槽位必须已有可启动系统。
- 切换不会自动标记 boot successful，也不会修改 verity/AVB 状态。
- 仅在确认目标槽位可用时使用；误切到空槽位需要在 bootloader/fastboot 下切回。
