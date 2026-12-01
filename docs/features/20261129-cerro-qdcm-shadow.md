# Z60 Ultra 暗部 QDCM 校准

校准来自 Bw 的 `qdcm_shadow` v2.2（versionCode 13），目的是缓解 Z60 Ultra 屏幕暗部色阶断层。设备树保留附件中 `files/qdcm.json` 的原始字节和版权字段。

`cerro` 在继承 `sm8650-common` 前加入 PLUS 面板的 `PRODUCT_COPY_FILES` 规则。Android 构建对同一目标路径采用第一条规则，因此修正版随 vendor 安装至 `/vendor/etc/display/qdcm_calib_data_BF068_RM692H0_Full_Screen_PLUS_DSC_FHD_6P8Inch.json`。MAGIC9 校准继续由共用 vendor 提供。系统启动时由现有显示栈读取校准。

uwuAOSP 17.0.182 的 `uwu_cerro` 构建入口会自动重放设备树改动。直接在 AOSP 源码树里构建时，先从仓库根目录运行 `bash scripts/apply-cerro-qdcm-shadow.sh /path/to/source`。把 `devices/nubia/cerro/display/qdcm-shadow.mk` 中的 `CERRO_QDCM_SHADOW` 改为 `false`，重放并重建 vendor 后恢复共用 vendor 的原厂校准。

真机验收使用同一台 PLUS 面板设备，在关闭自动亮度、固定亮度和色彩模式后，用近黑灰阶图对照原厂与修正版。检查低亮度断层、色偏，以及重启和息屏唤醒后的表现。已有 `qdcm_shadow` Root 模块需先停用并重启，以免模块的挂载影响对照。出现异常时用原厂校准版本恢复并复查。

2026-11-29 主机验证通过附件字节比对、重复重放和开关回退测试。实际 `uwu_cerro` 的 `PRODUCT_COPY_FILES` 输出确认修正版 PLUS 规则优先、MAGIC9 仍取共用 vendor。单文件构建在 Soong 分析阶段遇到 `aurora_prism_runtime` 将 `kotlin-serialize-compiler-plugin` 用作 `java_plugin` 的错误，尚未生成新的校准产物，真机待验收。
