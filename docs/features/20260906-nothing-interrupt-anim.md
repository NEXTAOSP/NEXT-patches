# Nothing OS 风格打断动画

| 项 | 内容 |
|----|------|
| 状态 | **独立桌面树 + 文件夹打断已落地；Soong 共存（aconfig）已修；模块编译需等 Alphadroid `guard-alphadroid-bacon` 释放 out（systemd 排队：`nos-interrupt-launcher-build`）** |
| 日期 | 2026-09-06 |
| 开关 | `AURORA_NOTHING_INTERRUPT_ANIM=0`（默认关，不影响 Alphadroid / 原版 Launcher3） |
| 对照包 | Phone (3) **Metroid_B4.1-260414-1846** Full OTA（已解包）；C5.0=`Metroid_C5.0-260819-1642`（增量需 FEC） |

## 1. 功能

Nothing OS 宣称的「动画可打断」：打开文件夹 / 应用途中反向时，从当前进度反向跟随，而不是播完再切。

B4.1 `NothingLauncher3` 反编译结论（已落地到 Plasma 副本）：

| Nothing 实现 | AuroraNothingLauncher |
|--------------|------------------------|
| `AnimatorPlaybackController` 包住文件夹 `AnimatorSet` | `NothingInterruptibleFolderController` + `PendingAnimation` |
| `reverseToOpen` / `reverseToClose`（`pause` + `start`/`reverse`） | `interruptToOpen` / `interruptToClose` |
| `StateManager.createAnimationToNewWorkspace(state, config, animator)` | 同名三参重载已补到副本 `StateManager`（不改 stock Launcher3） |
| `NTFolderAnimationManager` 弹性曲线 | 强制 `FolderAnimationSpringBuilderManager` |
| 下滑手势 scrub | `SingleAxisSwipeDetector` + `setPlayFraction` / `startWithVelocity` |

**故意不改** `packages/apps/Launcher3`，避免踩 Alphadroid。

## 2. 真相源

```text
vendor/auroraos/nothing-interrupt/
├── AuroraNothingLauncher/
├── patches/patch_folder_interruptible.py
└── product/nothing_interrupt_anim.mk

scripts/apply-aurora-nothing-interrupt-anim.sh
scripts/unapply-aurora-nothing-interrupt-anim.sh
reference/nothingos/   # OTA / extract / jadx（不进编译）
```

## 3. Apply / 编译

```bash
# docs/aurora-patch-toggles.md → AURORA_NOTHING_INTERRUPT_ANIM=1
bash scripts/apply-all.sh
# 或单独：
SOURCE_DIR=$PWD/source bash scripts/apply-aurora-nothing-interrupt-anim.sh
mka aurora_nothing_Launcher3QuickStep
```

开关=0 时 `apply-cerro-lunaris-build.sh` 会 **unapply**（删 `AuroraNothingLauncher` + 去掉 product inherit），保证 Alphadroid 全量编译不 `filter-out` 原版 QuickStep。

```bash
# 推荐：等 Alphadroid soong/bacon/guard 空闲后自动 SYNC_ONLY → 编译 → unapply
# （脚本名 build-nos-* 避免被 guard-alphadroid-bacon 的 cmdline 误杀）
bash scripts/build-nos-interrupt-launcher.sh
# 或：
systemd-run --user --unit=nos-interrupt-launcher-build \
  --working-directory=$PWD --property=MemoryMax=28G \
  bash scripts/build-nos-interrupt-launcher.sh
```

或手工：

```bash
SOURCE_DIR=$PWD/source SYNC_ONLY=1 bash scripts/apply-aurora-nothing-interrupt-anim.sh
# 切勿与正在跑的 soong/bacon 抢同一 out；等 Alphadroid 出包结束后再：
mka aurora_nothing_Launcher3QuickStep
# 测完卸掉副本，避免下次 Alphadroid soong 扫到实验树：
SOURCE_DIR=$PWD/source bash scripts/unapply-aurora-nothing-interrupt-anim.sh
```

`SYNC_ONLY=1` 只 rsync 副本，**不** inherit `nothing_interrupt_anim.mk`、不 `filter-out` 原版 QuickStep。

## 4. 对照包研究笔记

- 索引：https://github.com/spike0en/nothing_archive
- C5.0 logical.7z：`system`/`product`/`system_ext` 固态块损坏；vendor/odm 正常
- C5.0 增量基线是 `B4.1-260814-1733`，不是 `260414`；链上增量对 system_ext 要 FEC，`payload-dumper-go` 尚不支持
- 已解包：`reference/nothingos/extract/b41-imgs/` + jadx `extract/jadx-b41-launcher/`
- APK：`extract/apks/NothingLauncher3-B41.apk`、`SystemUI-B41.apk`

## 5. 设备验证清单

- [ ] `AURORA_NOTHING_INTERRUPT_ANIM=0` 时无 product inherit，Alphadroid/原版桌面包名不变
- [ ] `=1` 后 `mka aurora_nothing_Launcher3QuickStep` 通过
- [ ] 打开文件夹中途点空白 / 返回：反向收起，无闪到终点再关
- [ ] 打开中途下滑：进度跟手，松手按速度/阈值开或关

## 6. 分期

1. **已做**：独立树、Soong `aurora_nothing_*`、文件夹打断、StateManager 三参重载、开关/apply/文档、B4.1 jadx
2. **阻塞**：C5.0 全量镜像（FEC / 损坏 logical）
3. **后续**：应用转场 `mergeAnimation`、QS/状态栏（SystemUI 独立副本，同样不碰 Alphadroid SystemUI）
