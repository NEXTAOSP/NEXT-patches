# AuroraAOSP 默认开机动画（Z60 Ultra / phone-z60u）

> 2026-12-11 起默认观感改为「极光抹入词标」版本，见 `20261211-aurora-bootanim.md`；本文档保留旧的三行文字版生成链说明。

| 项 | 内容 |
|----|------|
| 状态 | 已接入 |
| 日期 | 2026-10-08 |
| 开关 | `AURORA_BOOTANIMATION=1` |
| 上游基线 | VoltageOS 17 / cerro `1116×2480` |
| 素材 | `AuroraAOSP-bootanim/phone-z60u/bootanimation.zip` |

## 1. 用户能看到什么

- 开机动画：1s 黑→极光，2s 三行文字淡入（AuroraAOSP / Design by Artist Rong / Powered by Android），之后极光+文字循环到开机完成。
- 开机完成（`service.bootanim.exit`）后：**循环段 `f 0 0 part2 30` 淡出约 1s** 再进桌面（Android 原生 fade，无需改 BootAnimation.cpp）。
- 分辨率：`1116×2480` @30fps（cerro）。
- Settings 里其它 style 索引仍可用；**默认 style 0** 即本动画。

## 2. 真相源与 apply

| 角色 | 路径 |
|------|------|
| 素材工程 | `AuroraAOSP-bootanim/`（`gen.py` + `phone-z60u/`） |
| 默认 zip | `vendor/auroraos/bootanimation/prebuilts/bootanimation.zip`（及 `bootanimation_aurora_z60u.zip` 副本） |
| fetch | `vendor/auroraos/bootanimation/fetch-bootanimations.sh`（优先拷 phone-z60u） |
| 覆盖 Voltage | `scripts/apply-aurora-system.sh` 把默认 zip 写进 `source/vendor/voltage/bootanimation/{1280,1920,2560}.zip`（Soong `bootanimation.zip` 的 src） |

```bash
bash vendor/auroraos/bootanimation/fetch-bootanimations.sh
# 或整链：
bash scripts/apply-aurora-system.sh   # 需 AURORA_BOOTANIMATION=1
```

重渲手机版：

```bash
cd AuroraAOSP-bootanim
python gen.py --width 1116 --height 2480 --out phone-z60u
```

## 3. 验证

```bash
unzip -p vendor/auroraos/bootanimation/prebuilts/bootanimation.zip desc.txt
# 期望: 1116 2480 30
adb shell 'ls -lZ /product/media/bootanimation.zip; unzip -p /product/media/bootanimation.zip desc.txt'
# 期望标签: u:object_r:system_file:s0（debugfs 手注必须 ea_set，否则 unlabeled → 仍播默认 Android）
adb reboot
```

## 4. 相关

- `AuroraAOSP-bootanim/安装说明.md`
- `docs/features/20261004-plasma-asset-generator.md`（旧 XtGGRt 生成器；默认观感已改用本素材）
