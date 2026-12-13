# AuroraAOSP 开机动画（极光抹入词标）

| 项 | 内容 |
|----|------|
| 状态 | 素材完成，待接入 prebuilts / 重编 / 真机验收 |
| 日期 | 2026-12-11 |
| 分辨率 | 1116×2480 @30fps（cerro） |
| 素材 | `AuroraAOSP-bootanim/phone-z60u-aurora/`（`part0/` 84 帧 + `part1/` 180 帧） |
| 生成器 | `AuroraAOSP-bootanim/web/`（WebGL + headless Chromium） |

## 1. 观感（三阶段）

| 阶段 | 帧 | 内容 |
|------|----|------|
| 1 极光降临 | part0 0–41（0–1.4s） | 黑场起，极光从天空顶端向下铺开，山脊逐渐被背后的极光照出轮廓 |
| 1b 抹入词标 | part0 42–83（1.4–2.8s） | 一道极光从左向右扫过，经过处 `AuroraAOSP` 被带噪声的边缘“抹”出来 |
| 2 呼吸 & 变色 | part1 0–179（6s 无缝循环） | 极光漂移、星点闪烁；词标内部绿→青→紫渐变缓慢流动，并有高光带扫过 |
| 3 变暗 | 退出时 `f ... 30` | 开机完成（`service.bootanim.exit`）后原生 1s 淡出到黑 |

词标沿用“关于本机”的写法：Roboto Black、`AuroraAOSP` 单行、无副标题（本轮已确认只留词标）。

## 2. 实现

- 极光核心基于 nimitz《Auroras》（Shadertoy `XtGGRt`）的 raymarch 噪声，按竖屏重新标定了相机、各向异性尺度与三层叠加。
- 词标是 Canvas 2D 烘焙的渐变纹理（绿→青→紫），shader 里再做流动/高光/擦除；擦除前沿用噪声 + 柔光，避免直线感。
- 时间全部由 `uPhase` 驱动（`sin(2π·phase)`），part1 首尾严格同相，循环无缝。
- 三阶段共用同一 shader，靠 `uIntro/uDescend/uMountain/uWipe` 逐帧推进。

## 3. 生成

```bash
cd AuroraAOSP-bootanim/web
node render.mjs --w 1116 --h 2480 --n0 84 --n1 180 \
  --out ../phone-z60u-aurora --q 0.93          # 约 264 帧，本机 ~15 分钟
python pack.py --dir ../phone-z60u-aurora --preview
```

调效果可用 `--mode sheet`（五张关键帧）或 `--mode still`（单帧）。

## 4. 打包格式

```
1116 2480 30
p 1 0 part0
f 0 0 part1 30
```

- `p` 播一次片头；`f` 段 `count=0` 一直循环，`service.bootanim.exit` 后按帧淡出 30 帧（1s）再进桌面。
- `zip -0`（STORED），BootAnimation 不解压。

## 5. 许可

极光核心衍生自 nimitz《Auroras》，按 Shadertoy 默认 **CC BY-NC-SA 3.0**：非商用、署名、衍生同许可。词标、山脊、擦除、调色为 AuroraAOSP 原创。若日后要商用分发，需要替换成原创极光核心。

## 6. 待办

- [ ] `fetch-bootanimations.sh` 指向 `phone-z60u-aurora`，刷新 prebuilts
- [ ] 重编 / 完整刷入后真机验收三阶段与 1s 淡出
- [ ] 检查 zip 体积与 `/product` 余量
