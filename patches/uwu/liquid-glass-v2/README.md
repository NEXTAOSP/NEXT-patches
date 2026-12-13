# Liquid Glass v2 patches（Region Glass / HyperLight / Kyant0）

> 基线：AuroraAOSP `uwuAOSP 17.0.184` 工作树（`frameworks/native` `fd15460`、`frameworks/base` `4f0eb95`、`uwuSettingsExt` `9e44c0b`）
> 关联文档：[docs/features/20261207-liquid-glass-region-glass-v2.md](../../../docs/features/20261207-liquid-glass-region-glass-v2.md)
> 状态：**完整功能快照，可用于同基线重放；尚未接入 `apply-uwu-prism-all.sh` 自动链**

---

## 1. 内容

| 补丁 | 项目 | 内容 |
| :--- | :--- | :--- |
| `frameworks-native-region-glass-v2.patch` | `frameworks/native` | `SkiaRenderEngine` 单 pass Region Glass（magic `170184`、112/160B uniform、纯模糊、v1 降级、无 region 不合成）、`BlurFilter` crossFade 开关、SurfaceFlinger `postProcessTarget`/`isTextureSamplingBehind` 传递 |
| `frameworks-base-systemui-glass-v2.patch` | `frameworks/base` | `PrismQsElementGlass`（v2 AGSL：Kyant0 精确折射/色散 + HyperLight 调色/双光源）、`PrismLiquidGlass` 双风格参数与默认值、QS 磁贴透明化、窗口 post-process 清理、锁屏时钟玻璃与关联时钟代码 |
| `uwu-settings-ext-glass-v2.patch` | `packages/apps/uwuSettingsExt` | 液态玻璃设置页：风格、模糊、折射/边缘厚度、色散、景深、饱和度、光角、圆角、HyperLight 柔光/亮度/反射/方向光/烧灼/描边/混色强度、动态描边 |

补丁是 **从上述 HEAD 到当前工作树** 的完整 diff（包含此前已存在的玻璃/时钟工作），不是只含本轮增量。应用前请确认目标树是这三个 revision 的干净状态，且没有另行应用过旧的 `prism-glass-v2` / `unified-glass-cos-clock` 系玻璃补丁，否则会冲突。

## 2. 应用

推荐用包装脚本（校验 HEAD pin、判断 applied/ready、失败自动回滚）：

```bash
python3 scripts/apply-uwu-liquid-glass-v2.py check --require-applied
python3 scripts/apply-uwu-liquid-glass-v2.py apply
python3 scripts/apply-uwu-liquid-glass-v2.py revert
```

手动逐个 `git apply`（等价）：

```bash
cd /data/AuroraAOSP/source/frameworks/native
git apply /data/AuroraAOSP/patches/uwu/liquid-glass-v2/frameworks-native-region-glass-v2.patch

cd /data/AuroraAOSP/source/frameworks/base
git apply /data/AuroraAOSP/patches/uwu/liquid-glass-v2/frameworks-base-systemui-glass-v2.patch

cd /data/AuroraAOSP/source/packages/apps/uwuSettingsExt
git apply /data/AuroraAOSP/patches/uwu/liquid-glass-v2/uwu-settings-ext-glass-v2.patch
```

反向校验（在已应用的树上应全部为 0）：

```bash
git -C source/frameworks/native apply --reverse --check "$PWD/patches/uwu/liquid-glass-v2/frameworks-native-region-glass-v2.patch"
git -C source/frameworks/base   apply --reverse --check "$PWD/patches/uwu/liquid-glass-v2/frameworks-base-systemui-glass-v2.patch"
git -C source/packages/apps/uwuSettingsExt apply --reverse --check "$PWD/patches/uwu/liquid-glass-v2/uwu-settings-ext-glass-v2.patch"
```

## 3. 构建与刷机

**只重编 SystemUI 不会修好花屏**：Region Glass 识别在 `surfaceflinger` 内，必须同时构建/刷入 `system`。

```bash
cd source
source build/envsetup.sh
lunch aurora_cerro-cp2a-userdebug
./build/soong/bin/mio --plain -j10 systemimage systemextimage
```

成对刷入（fastbootd，禁止只刷一个分区）：

```bash
adb reboot fastboot
fastboot flash system     system.img
fastboot flash system_ext system_ext.img
fastboot reboot
```

核对：

```bash
adb shell getprop ro.build.version.incremental
adb shell sha256sum /system/bin/surfaceflinger /system_ext/priv-app/SystemUI/SystemUI.apk
```

## 4. 已知限制 / 未接入

1. **未并入 `apply-uwu-prism-all.sh`**：`scripts/apply-uwu-liquid-glass-v2.py` 已提供并可通过 `check --require-applied`，但本系列是**从当前 HEAD 的完整快照**，与 `prism-consumers` 等系列在 `QSFragmentCompose.kt`/`Tile.kt` 等文件上有重叠；直接串进 all-chain 会冲突。合并前需要把快照拆成增量或先 rebase 各系列。
2. **当前 `source/` 工作树是真相源**，本目录是快照；设备侧测试形态（KSU tmpfs SF + SystemUI bind mount）不是发布形态。
2. **旧补丁重叠**：`patches/uwu/prism-glass-v2/`、`patches/uwu/unified-glass-cos-clock/` 是更早的试验快照，内容与 v2 冲突；请勿同时应用。
3. **真机**：设备为 AVB enforcing / locked，本轮用 KSU `post-fs-data` 一次性 bind-mount 新 SF + `/data` 临时 `remount,suid`（`nosuid_transition`）+ SystemUI bind-mount 验证；正式验收必须用签名镜像成对刷入。
4. **HyperLight 许可**：公开仓库只有 README/图标，无渲染源码；本实现按公开参数/观感独立编写，不包含其闭源代码或反编译产物。Kyant0 光学内核来自 Apache-2.0 的 `Kyant0/AndroidLiquidGlass`，保留版权与 NOTICE。

## 5. 验收证据

见 [docs/features/evidence-20261207-glass-v2/](../../../docs/features/evidence-20261207-glass-v2/)：修复前后 QS、HyperLight/Kyant0 网格折射、音量面板、电源菜单、锁屏时钟；细节与性能数据见 v2 设计文档 §8/§9。
