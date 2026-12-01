# Skyward 设备配置

Android 原生构建生成每台机的 Skyward 配置。移植现有 Android 设备树时，使用该设备原来的 lunch 产品。

- [UPSTREAM_REVISION](UPSTREAM_REVISION) 固定 Skyward 源码版本。[补丁](patches/) 在独立缓存中依次重放，缓存键包含补丁内容。
- 默认读取 Android 构建产物，生成配置并导入模块清单。用 `AURORA_SKYWARD_DEVICE_OVERRIDE=1` 可载入已有的机型 TOML 和 init 实验配置。
- [skyward-aosp.rc](skyward-aosp.rc) 准备 Skyward 的运行目录。
- 构建命令和验证范围见 [功能文档](../../../docs/features/20261122-skyward-recovery.md)。
