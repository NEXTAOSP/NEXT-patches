# Plasma 极光标志 / 开机动画生成器（Shadertoy XtGGRt）

| 项 | 内容 |
|----|------|
| 状态 | 已接入（主机 GPU 渲染工具；产物可选装入 prebuilts） |
| 日期 | 2026-10-04 |
| 开关 | 无（离线生成脚本，不进 `aurora-patch-toggles`） |
| 上游基线 | VoltageOS 17 / cerro `1116×2480` |
| 视觉源 | [Auroras by nimitz](https://www.shadertoy.com/view/XtGGRt)（Shadertoy） |

## 1. 用户能看到什么

- 功能一句话：用 **nimitz XtGGRt 极光 shader**（ModernGL）生成 AuroraAOSP logo 与 Android `bootanimation.zip`。
- 设置路径：生成后可作为默认开机动画，或经 Custom / `plasma-bootanim custom` 安装。
- 不做什么：不再使用自写 numpy sin 等离子体作为默认观感。
- 可选对照：`bash scripts/generate-aurora-assets.sh gpe` 试
  [Graphical-Python-Effects](https://github.com/PycraftDeveloper/Graphical-Python-Effects)
  的 `linear 2 with fade.py`（YouTube 标题 Aurora；MIT）。那是 **Perlin 彩带拖尾**，不是自然极光；预览见 `generated/gpe_preview.*`。

## 2. 为什么做成补丁

- 离开 `source/` 也能重放：frag + 脚本在仓库真相源；大体积帧目录 gitignore。
- 观感来自社区公认的极光 shader，而非自制色团。

## 3. 真相源与 apply

| 角色 | 路径 |
|------|------|
| Shader | `vendor/auroraos/bootanimation/shaders/XtGGRt_auroras.frag` |
| 导帧器 | `scripts/render-shadertoy-frames.py`（参考 ShaderDump） |
| 包装 | `scripts/generate-aurora-assets.py` / `.sh` |
| 输出 | `vendor/auroraos/bootanimation/generated/`（gitignore） |
| 宿主机 venv | `.venv-plasma-assets/`（gitignore） |

```bash
bash scripts/generate-aurora-assets.sh setup
bash scripts/generate-aurora-assets.sh preview   # 看 preview_frame.png
bash scripts/generate-aurora-assets.sh full
```

依赖：`moderngl` + `glcontext` + `numpy` + `Pillow`（脚本可建 venv）。需要本机 OpenGL（已验证 Mesa Intel 可用）。

## 4. AOSP 落点

| 路径 | 改动类型 | 说明 |
|------|----------|------|
| `product/media/bootanimation*.zip` | 预置 zip | 同既有 bootanimation 选择器；默认 zip 由 Voltage Soong 拥有 |

## 5. 实现要点

- 渲染：`mainImage` + `iResolution` / `iTime` / `iMouse`（默认 look `(-0.1, 0.1)`）。
- 打包：`zipfile.ZIP_STORED`。
- 清晰度：看 `preview_frame.png` / `part0/*.png`，不要只看 GIF。
- 授权：上游多为 **CC BY-NC-SA 3.0**；产物旁写 `CREDIT_XtGGRt.txt`。商用分发前需自行核对授权。

## 6. 上游更新后怎么做

1. 若想同步 Shadertoy 原文，更新 `XtGGRt_auroras.frag` 后重跑生成脚本。
2. cerro 分辨率变更时改 `--width/--height` 与脚本默认。

## 7. 验证

```bash
bash scripts/generate-aurora-assets.sh preview
ls vendor/auroraos/bootanimation/generated/preview_frame.png
# 真机：
adb push vendor/auroraos/bootanimation/generated/bootanimation_plasma.zip \
  /sdcard/Download/bootanimation.zip
adb shell plasma-bootanim custom /sdcard/Download/bootanimation.zip
adb reboot
```

## 8. 搜索关键词

`XtGGRt`、`triNoise2d`、`render-shadertoy-frames`、`bootanimation_plasma`

## 9. 相关文档

- `vendor/auroraos/bootanimation/README.md`
- `docs/TROUBLESHOOTING.md`：XtGGRt / ModernGL
