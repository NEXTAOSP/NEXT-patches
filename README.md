# AuroraAOSP

面向日常体验、整体一致性与多机型适配的 Android 定制工程。项目品牌、产品配置、系统属性与构建产物统一为 **AuroraAOSP / aurora**，上游 AOSP 基线采用 **uwuAOSP 17.0**；本仓库保存自有源码、补丁、产品配置与开发工具。

## 当前源码入口

系统检出树位于 `source/`，上游基线使用 uwuAOSP 官方固定发布清单 **17.0.184**。仓库与分支定义见 [config/sources.json](config/sources.json)。

```bash
bash scripts/init-source.sh
# 或分别执行初始化、同步、完整性检查：
bash scripts/init-uwu-source.sh init
JOBS=4 bash scripts/init-uwu-source.sh sync
bash scripts/init-uwu-source.sh verify
```

默认通过 `scripts/proxy-env.sh` 下载；不使用代理时设置 `USE_PROXY=0`。首次运行会按校验值准备本地 Repo/Git LFS 工具，不修改全局 Git 配置。源码同步未结束前不能视为检出完整。

2026-11-13 已完成 uwuAOSP 基线同步和清单内 48/48 个参考仓库校验，状态见 `logs/source-download-state.json`。OpenAlive 有一处上游换行属性不一致，已核对文件原始字节和权限与 HEAD 相同并记录于锁文件；未修改参考源码。首轮构建发现的两处空索引已补齐，新增检查覆盖 1084 个工作树。源码准备验收与下述功能验收分别记录。

## 参考源码

LiquidTab、OpenAlive、WooBoxNX、PenguinOS、Axion、AviumUI、EvoX Dolby、KernelSU、Shinkai 的选定源码，以及 HyperLight、Snapmod 当前公开的说明/文档统一放在 `reference/upstreams/`：

```bash
source scripts/proxy-env.sh
python3 scripts/fetch-reference-sources.py --jobs 3
```

参考仓库采用浅克隆，实际 revision 记入 [config/reference-sources.lock.json](config/reference-sources.lock.json)。再次运行检查已有仓库，不覆盖本地修改。具体目录、用途与未确定来源见 [源码布局](docs/SOURCE-LAYOUT.md)。

Backdrop / AndroidLiquidGlass 与 HyperSpring 的实际开源渲染代码也已取得，用于 HyperLight 效果的替代实现参考。

## 新版移植与构建

首批五项及后续接入的源码通过固定基线的补丁重放。当前先完成源码移植，Android 构建与真机验收待执行。覆盖范围、入口、依赖和恢复见 [移植说明](patches/uwu/first-five/README.md)。

```bash
python3 scripts/apply-uwu-first-five.py check
python3 scripts/apply-uwu-first-five.py apply
```

编译由助手会话外的用户级 systemd 服务独立执行，通过日志和服务退出状态确认结果，避免在工具会话内持有编译进程。当前 AuroraAOSP 设备 OTA 路径是 `lunch aurora_cerro-cp2a-userdebug` 后执行 `uni -j12 otapackage`（输出 `aurora_cerro-ota.zip`，上游仍兼容 `uwu_cerro`；见 [Uni 文档](https://uwuaosp.uwuniverse.org/en/docs/uni/) 与 [17.0 指南](https://uwuaosp.uwuniverse.org/en/guide/platform-manifests/uwu-17.0.html)），入口为 `scripts/build-cerro.sh` 或 `scripts/start-uwu-build.py`。若源码树尚未接入 cerro 设备树，先运行 `bash scripts/prepare-uwu-cerro-manifest.sh`，再在 `source/` 里 repo sync 并接入 `aurora_cerro` 产品定义。

## 开发与迁移

- 规则：[AGENTS.md](AGENTS.md)。
- 新版需求：[docs/AURORA-REBUILD.md](docs/AURORA-REBUILD.md)。
- 自有组件与补丁：`vendor/`、`devices/`、`patches/`、`scripts/`。
- 功能文档：[docs/features/](docs/features/)；历史条目不代表已支持 uwuAOSP。
- 排障记录：[docs/TROUBLESHOOTING.md](docs/TROUBLESHOOTING.md)。

旧 Voltage 检出树已在归档本地工作后移除，旧补丁、产品定义与参考材料保留。旧 apply/build 入口设有基线检查；新版的设备适配和功能迁移需逐项接入，不能直接执行旧全量 apply 链来构建新版 ROM。

源码检出树、参考仓库、编译产物、备份和密钥不纳入本仓库版本管理。
