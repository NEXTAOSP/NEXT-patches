# uwu 新版移植补丁

本系列包含首批五项及后续移植。按当前安排，移植完成后统一启动 Android 构建，设备验收单独记录。详见 [新版功能索引](../../../docs/features/README.md)。

## 接入与撤销

```bash
python3 scripts/apply-uwu-first-five.py check
python3 scripts/apply-uwu-first-five.py apply
python3 scripts/test-uwu-first-five-replay.py
# 移除本系列的功能源码与设置入口：
python3 scripts/apply-uwu-first-five.py revert
# 仅在还需要撤销构建基础修正时显式使用：
python3 scripts/apply-uwu-first-five.py revert --include-baseline
```

`series.json` 固定各 Git 项目的上游 HEAD，并将构建基础标为 baseline。应用时全量预检后才修改文件，可重复执行；普通 revert 移除该系列中未标记为基线的补丁，保留构建基础和 GC 参数支持，避免撤销功能时顺带破坏构建。内容冲突或基线不匹配时拒绝覆盖；不导入旧 Voltage 功能链。撤销不删除用户设置数据库里的值，再次接入会读取原值；恢复产品默认应通过开关或明确删除对应设置值，不清理其他用户数据。

显秒与旋转建议原本就有上游消费者，撤销补丁只移除新增入口，已保存的这两项选择仍可能被上游读取。若目标还包含恢复设备默认行为，应先将显秒关闭、旋转建议打开；不能把“入口已移除”当作设备状态也已恢复。

Settings 使用一个小控制器处理同类存储和能力检查，入口放在现有相关页面。两项复用已有消费者的能力没有重新实现平台机制。来源的实际 commit 见 `config/reference-sources.lock.json`；Shinkai 和 WooBoxNX 仅是相应功能的参考，不代表整包引入其功能或授权素材。

## 构建基础修正

- 通用 uwu 产品显式从当前 Mainline 源码构建，避免引用此 manifest 不提供的 Google 预编译贡献模块。
- 仅通用验证产品通过独立配置关闭未使用的 AOSP 镜像模块，避免其硬编码 Calendar 依赖；不为正式设备默认关闭镜像。
- GSI 产品在源码提供 `vendor/apn` 模块时复用该模块，避免与 AOSP 示例 APN 的复制规则生成同一目标；没有该模块时保留 AOSP 默认复制方式。
- Soong bootstrap 允许透传显式 `GOGC`、`GOMEMLIMIT`，原有环境隔离会丢弃这两个内存控制参数。
- 2026-11-13 发现 `development`、`external/angle` 为空索引的中断检出，核对原有文件后补齐。`verify-uwu-worktrees.py` 现在检查全部项目的空索引与缺失文件，不能仅靠 repo sync 返回 0 判完整。

## KDE Connect 预装准备

```bash
bash scripts/prepare-uwu-kdeconnect.sh
```

脚本准备与上游签名一致的 APK，产物位于忽略的 Android 源码树中。产品只在该 APK 已准备时加入预装模块。产品探测与通用构建修正共用 `vendor-uwu.patch`，普通 revert 会保留它。若需要停用预装，将已准备的模块目录移出 Android 源码树。对应源码及签名说明见 [Aurora 互联规划](../../../docs/AURORA-INTERCONNECT.md)。

## 独立后台构建

```bash
python3 scripts/start-uwu-build.py Settings SystemUI services.core NfcNci NfcNciApex surfaceflinger uwuPrism uwuSettingsExt PenguinDex Launcher3QuickStep
cat .work/uwu-build-latest.json
# 对输出的 unit 查询状态，对 log 读取进度；不要另起同树编译。
systemctl --user show UNIT --property=ActiveState --property=Result --property=ExecMainStatus --property=MemoryPeak
tail -n 40 LOG
# 主机构建通过后，使用同样的独立服务运行指定测试：
python3 scripts/start-uwu-build.py --host-tests SettingsRoboTests:com.android.settings.aurora.AuroraTogglePreferenceControllerTest
```

实际由用户级 systemd 服务启动，不依附 Codex 工具会话。默认 2 路构建、4 个 CPU，MemoryHigh/MemoryMax 20 GiB、MemorySwapMax 4 GiB，Go GC 20 / GOMEMLIMIT 14 GiB。较低软阈值在生成全局规则时造成频繁回收和换入，故调整为硬上限值；硬内存/swap 上限始终未提高。资源不足只允许任务失败，不能移除限制后继续挤占桌面；失败应先查看服务的 OOM/退出结果。运行状态 JSON 未更新时，以 systemd 结果为准。

验证产品是 `uwu_gsi_arm64-cp2a-userdebug`，不是 cerro 可刷写产物。cp2a 开启了当前 WebApp 模块；cp1a 与现有 SDK 组合会导致被禁用实现的依赖错误。首轮前台编译发生 OOM，未获得编译通过结果；后续统一按用户要求独立运行并监听日志。

上面的构建命令供移植完成后使用。上一轮模块构建的日志记录到 68% 后中断，当前无运行中的构建。逐项验收见新版功能索引。
