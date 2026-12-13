# AuroraAOSP 本地工作区与命令说明（给云端协作者）

> 目的：让不在这台机器上的协作者（例如云端 Gemini）快速理解目录、构建/补丁/刷机流程和本项目独有命令。
> 基线：uwuAOSP 17.0.184 / AuroraAOSP rebrand；设备：Nubia Z60 Ultra `cerro`（NX721J）。
> 最后更新：2026-12-12。

---

## 1. 顶层目录

| 路径 | 作用 |
| :--- | :--- |
| `source/` | 完整 AOSP 源码树（含 `frameworks/base`、`packages/apps`、`device/nubia/cerro`、`vendor/`、`kernel/`、`out/`） |
| `patches/uwu/` | 按上游基线固定的补丁组；每组有 `series.json`，记录 `path`、`revision`、`patch` |
| `patches/aurora/` | Aurora 自己维护的补丁（如 proxy BPF 策略） |
| `vendor/auroraos/` | Aurora 自有模块的“源文件”，再由脚本复制进 `source/`；不要只改 `source/` |
| `devices/nubia/cerro/` | cerro 设备层覆盖（device tree / overlay / 配置） |
| `scripts/` | 补丁应用、构建启动、刷机、验证脚本 |
| `docs/` | 设计、排障、基线、功能文档；`docs/features/` 是主要入口 |
| `logs/` | 构建日志；`logs/builds/` 是 `start-uwu-build.py` 的结构化结果 |
| `.work/` | 临时锁、构建中间状态、自动备份；不要提交 |
| `backups/` | 手工归档；如 `backups/mcode-20261210/` |
| `reference/upstreams/` | 上游参考仓库（只读），不要当作构建源 |

### `source/` 内最重要的路径

| 路径 | 作用 |
| :--- | :--- |
| `source/frameworks/base/packages/SystemUI/` | SystemUI、Prism 液态玻璃、时钟玻璃、QS/状态栏 |
| `source/frameworks/base/services/core/java/com/android/server/policy/` | `PhoneWindowManager`、按键拦截 |
| `source/packages/apps/Launcher3/` | Launcher/Quickstep、桌面时钟玻璃 |
| `source/packages/apps/uwuSettingsExt/` | Aurora 设置扩展（Prism/锁屏/按键映射等 UI） |
| `source/packages/apps/uwuPrism/` | Prism 设置与运行时 UI |
| `source/device/nubia/cerro/` | 产品 `aurora_cerro` 的设备配置 |
| `source/vendor/auroraos/` | 由 `vendor/auroraos/` 复制进来的模块 |
| `source/out/target/product/cerro/` | 构建产物（`aurora_cerro-ota.zip`、`*.img`） |

---

## 2. 构建体系与本项目独有命令

### 2.1 `mio` / `meow`（uwuAOSP 的构建前端）

`source/build/soong/bin/mio` 是项目实际使用的构建入口，底层是 uwuAOSP 的 `meow`/`runa`：

```bash
cd /data/AuroraAOSP/source
source build/envsetup.sh
lunch aurora_cerro-cp2a-user        # user 版；调试可用 userdebug

# 全量 OTA
build/soong/bin/mio --plain -j10 otapackage

# 只编相关模块（改 SystemUI/设置时优先这样验证）
build/soong/bin/mio --plain -j10 SystemUI uwuSettingsExt
```

常用 `meow` 控制命令：

```bash
meow status          # 当前构建、supervisor PID、日志路径
meow attach          # 重新接上 dashboard
meow stop            # 取消当前构建
```

注意：

- `mio` 默认走 `runa`，会按内存压力动态降并行度；内存紧张时会打印 `meow: detached`。
- **不要**用 `m`/`bacon` 代替全量 OTA；本项目 OTA 路径是 `mio ... otapackage`。
- 构建是长任务，必须放独立后台（systemd 或等价方式），不要在交互 shell 里前台跑。
- `out/.lock` 同时只允许一个 Soong 进程。遇到 `Tried to lock out/.lock`，先用 `meow status`/`ps` 确认没有别的构建，再等锁释放；不要直接删锁文件。

### 2.2 资源参数（本机 30G 内存）

历史成功全量配置（`scripts/start-uwu-build.py` 的 OTA 默认）：

- `-j10`
- `MemoryMax=infinity`
- `MemorySwapMax=infinity`
- `systemd-oomd` 停止
- `GOGC=20`、`GOMEMLIMIT=14GiB`
- `Nice=10`

手动启动示例：

```bash
sudo systemctl stop systemd-oomd systemd-oomd.socket

sudo systemd-run --user --unit=aurora-ota --collect \
  -p KillMode=none -p MemoryMax=infinity -p MemorySwapMax=infinity \
  -p OOMPolicy=continue -p Nice=10 \
  --setenv=GOGC=20 --setenv=GOMEMLIMIT=14GiB \
  bash -lc 'cd /data/AuroraAOSP/source && source build/envsetup.sh && \
    lunch aurora_cerro-cp2a-user && \
    build/soong/bin/mio --plain -j10 otapackage \
    > /data/AuroraAOSP/logs/ota.log 2>&1'
```

不要用“完全不开 swap + j10/j12”跑全量；已验证会在 25%–50% 区间因内存压力 detach/OOM。

### 2.3 `scripts/start-uwu-build.py`

结构化后台构建入口：

```bash
python3 scripts/start-uwu-build.py --jobs 10 --stop-oomd
python3 scripts/start-uwu-build.py --jobs 10 --no-swap      # 仅小模块/实验
python3 scripts/start-uwu-build.py --jobs 10 --bounded      # 20G 内存/4G swap 上限
```

- 默认 `--product aurora_cerro-cp2a-userdebug`、target `otapackage`
- OTA 默认走 `--unbounded`（内存/swap 不设上限）并自动停 `systemd-oomd`
- 结果写入 `logs/builds/<unit>/result.json` 与 `build.log`

### 2.4 看构建进度

```bash
# 当前行
grep -aE '\[[ 0-9]+% [0-9]+/[0-9]+\]' /data/AuroraAOSP/logs/ota.log | tail -1

# 实时
tail -f /data/AuroraAOSP/logs/ota.log

# 报错/断开
grep -aE "error:|FAILED:|ninja: build stopped|detached|Killed|Out of memory" \
  /data/AuroraAOSP/logs/ota.log | tail -20

# 单元状态
systemctl --user status aurora-ota
```

---

## 3. 脚本清单（本项目独有）

### 3.1 补丁/功能重放

| 命令 | 作用 |
| :--- | :--- |
| `python3 scripts/apply-uwu-first-five.py check\|apply\|revert` | 应用/检查/回退 `patches/uwu/first-five` 的基础功能补丁；`check --require-applied` 可做 CI 式校验 |
| `python3 scripts/apply-uwu-aurora-env-hide.py apply\|check\|revert` | 环境隐藏：Aperture、Lineage matrix、PUI 改名、radio contexts、内核 version 后缀、ADB 默认、KSU 属性 |
| `python3 scripts/apply-uwu-hide-applist.py apply\|check` | HideAppList（`HideAppListUtils` + `ComputerEngine` + 设置页） |
| `bash scripts/apply-aurora-keymapper.sh` | 复制 `vendor/auroraos/keymapper` 到 `source/`，加产品 inherit，应用按键映射 frameworks 补丁 |
| `bash scripts/apply-aurora-ksu-grant.sh` | KSU/SukiSU 晚加载授权、SELinux 属性上下文 |
| `bash scripts/apply-aurora-proxy-bpf-policy.py` | `aurora_proxy_daemon` 的 BPF/network_stack neverallow 豁免 |
| `bash scripts/apply-device-overlay.sh cerro` | 应用 cerro 设备层覆盖 |
| `bash scripts/apply-cerro-features-to-source.sh` | 将 `devices/nubia/cerro` 的设备功能写入 `source/` |
| `bash scripts/apply-all.sh` | 一键恢复设备/补丁（依赖完整源码树） |
| `bash scripts/apply-aurora-local-flash.sh` | 本地产物刷机辅助（仍以 fastbootd 为准） |

原则：**源文件在 `vendor/auroraos/` 或 `patches/`，脚本复制/打补丁到 `source/`**。只改 `source/` 会在 `repo sync` 后丢失，必须同步更新脚本/补丁。

### 3.2 验证

| 命令 | 作用 |
| :--- | :--- |
| `bash scripts/verify-env-hide.sh <serial>` | 刷机后只读校验：user/release-keys、内核无 hash/dirty、ADB 默认、PUI、hide_applist、KSU 上下文 |
| `python3 scripts/check-uwu-proxy-contract.py` | 检查 proxy 契约 |
| `python3 scripts/test-skyward-config.py` | Skyward 配置测试 |

### 3.3 刷机（只用 fastbootd）

```bash
adb reboot bootloader          # 或手动进 bootloader
fastboot reboot fastboot       # 进入 fastbootd
fastboot getvar is-userspace   # 必须是 yes
```

从 `source/out/target/product/cerro/obj/PACKAGING/target_files_intermediates/aurora_cerro-target_files/IMAGES/` 整套刷：

```bash
for p in boot init_boot vendor_boot dtbo recovery vbmeta vbmeta_system \
         system system_ext product vendor odm system_dlkm vendor_dlkm; do
  fastboot flash "$p" "$IMAGES/$p.img"
done
```

- **禁止 recovery sideload**。
- 不要只单刷 `system_ext`；成对分区一起刷。
- 不要热推 `Settings.apk`。
- 刷前核对设备序列号与 `current-slot`；A/B 设备注意槽位。

---

## 4. 液态玻璃/时钟相关（云端修复入口）

### 4.1 关键源码

| 文件 | 内容 |
| :--- | :--- |
| `source/frameworks/base/packages/SystemUI/src/com/android/systemui/prism/PrismLiquidGlass.kt` | `PrismGlassConfig`、`PrismClockGlyphGlass`、`PrismGlassSupport`、玻璃参数解析 |
| `.../lockscreen/PrismGlassStartable.kt` | 监听 `THEME_CHANGED`、时钟快照、玻璃/时钟开关的受保护广播 |
| `.../clocks/ClockStyle.kt` | 锁屏/AOD 时钟、玻璃 attach、AOD 动画、wobble |
| `.../clocks/PenguinClockKeys.kt` | 时钟设置 Key 常量 |
| `source/packages/apps/Launcher3/src/com/android/launcher3/glass/` | 桌面时钟玻璃 |
| `source/packages/apps/Launcher3/quickstep/src/com/android/quickstep/cos/` | 解锁/熄屏时钟飞行动画 |
| `source/packages/apps/uwuSettingsExt/.../interfaceui/InterfaceSettingsActivity.kt` | 液态玻璃总开关/分面板开关/光学参数 |
| `source/packages/apps/uwuSettingsExt/.../lockscreen/LockscreenEditorActivity.kt` | 锁屏时钟玻璃、AOD 动画、充电抖动开关 |

### 4.2 开关配置（当前设计）

- 完整玻璃 JSON：`Settings.Secure.prism_glass_json`（主路径）
- 兼容回退：`/data/system/prism/active/glass.json`、`/data/system/prism/active/system/glass.json`
- 锁屏时钟玻璃：`Settings.Secure.lock_screen_clock_liquid_glass`（1/0）
- 分面板字段在 JSON 内：`enabled`、`qs`、`lock`、`volumePanel`、`powerMenu`
- 时钟动画 Key：
  - `lock_screen_custom_clock_aod_anim`
  - `lock_screen_custom_clock_wobble_on_charge`

**不要再让 Settings 直接写 `/data/system/prism/...` 作为唯一路径**：Settings 进程写不进去，失败容易被 `runCatching` 吞掉，表现为“开关能点但没效果”。当前实现是写 Secure，SystemUI 读取；`PrismGlassStartable` 另有受保护广播入口：

- `org.auroraaosp.action.SET_PRISM_GLASS`，extra `json`
- `org.auroraaosp.action.SET_CLOCK_GLASS`，extra `enabled`
- 接收方要求 `android.permission.WRITE_SECURE_SETTINGS`

### 4.3 已知状态

- 液态玻璃/时钟动画**仍有问题**，本轮只要求先修“开关”而不是视觉实现。
- 开关代码已改，但本轮 `SystemUI + uwuSettingsExt` 编译曾被另一个 `AuroraBackup` 构建的 `out/.lock` 阻塞；云端修复时请先确认锁已释放。
- 最近 OTA：`source/out/target/product/cerro/aurora_cerro-ota.zip`（2026-12-12 03:21，约 4.7G）。是否包含最新开关改动，以构建日志/产物时间为准，不要假设。
- 没有连接设备时不要声称真机验收。

---

## 5. 硬约束（必须遵守）

1. 品牌/属性：对外只用 **AuroraAOSP / aurora**；`uwu` 只用于上游路径/内部兼容。
2. 不要改真实硬件品牌/型号/指纹（`nubia`、`cerro`、`NX721J`）和 Play Integrity / Keybox / Google Photos 伪装配置。
3. 修改 ROM 属性时同步检查 `vendor/uwu-versions/version.mk`、`vendor/uwu/sepolicy/private/property_contexts` 与运行时读取方。
4. 代码改动落到 `vendor/auroraos/`、`patches/`、设备层或脚本，不能只留在 `source/`。
5. 默认不提交；需要 commit 时用 `ycrrongos <innovatorycr@gmail.com>` 作为唯一 Author/Committer，不加 AI 署名。
6. 刷机一律 fastbootd，禁止 recovery sideload；禁止热推 Settings.apk。
7. 构建日志、退出状态、产物签名/关键类要核对；未验证不宣称完成。

---

## 6. 推荐给云端修复者的最短路径

```bash
# 1. 确认没有别的构建持锁
cd /data/AuroraAOSP/source
source build/envsetup.sh && lunch aurora_cerro-cp2a-user
meow status
ps -eo pid,args | grep -E "soong_ui|mio --plain|AuroraBackup" | grep -v grep

# 2. 只编相关模块
build/soong/bin/mio --plain -j10 SystemUI uwuSettingsExt

# 3. 看日志
tail -f /data/AuroraAOSP/logs/switches-build.log

# 4. 编过再全量 OTA（16G swap 不设上限 + 停 oomd）
#    参考 §2.2

# 5. 产物
ls -lh /data/AuroraAOSP/source/out/target/product/cerro/aurora_cerro-ota.zip
```

修复液态玻璃时，先读：

- `docs/features/20261209-clock-glass-and-animation-fix.md`
- `docs/features/20261210-key-mapping-plan.md`（按键映射，不是玻璃）
- `docs/TROUBLESHOOTING.md`
