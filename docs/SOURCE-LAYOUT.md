# 源码目录与新版准备

更新：2026-11-13。本次工作是目录整理、基线下载和参考源码准备；不包含功能移植或刷机。

uwuAOSP 完整同步已成功退出，实际 revision 清单已生成；清单内 48/48 个参考仓库已通过来源、分支、revision 和工作文件校验。最终日志为 `logs/uwu-final-verification.log` 与 `logs/references-final-verification.log`。OpenAlive 的 `vendor/flyme/provenance.json` 与 HEAD 原始字节和权限相同，但上游 CRLF 内容与 `.gitattributes` 的 LF 规则冲突；校验器记录该属性差异，不重写文件，真实本地修改仍会拒绝。文档仓库、LFS 资产及未公开配套仓库的边界仍如下所述。

## 系统编译树

- `source/`：uwuAOSP 基线检出，默认初始化入口为 `scripts/init-source.sh`，实际委托 `scripts/init-uwu-source.sh`。
- 官方推荐采用 [发布清单仓库](https://github.com/uwuAOSP/platform_vendor_uwu-versions)，本次固定 `main` 下的 `manifest/17.0.184.xml`（`config/sources.json` 为准）；上游说明见 [platform_manifests README](https://github.com/uwuAOSP/platform_manifests)。
- Repo 使用官方推荐的 [UwUniverse/git-repo](https://github.com/UwUniverse/git-repo) 分支；初始化的 `--no-repo-verify` 是该上游 fork 文档给出的流程，不代表 Git 提交检查被跳过。
- `config/sources.json` 是本次基线、参考仓库与下载工具的配置入口。发布清单中的非 AOSP 项目固定 SHA，AOSP 项目按上游清单中的标签/分支处理。
- 下载采用浅克隆及部分克隆，LFS 为基线启用；必要工具位于忽略的 `.work/tools/`，下载文件校验 SHA-256，不修改全局 Git 配置。
- `SOURCE_DIR=/absolute/path` 可指定其他空目录或同一基线检出；工具拒绝自动替换其他基线或未初始化的非空目录。
- 完整同步成功后在 `.work/uwu/resolved-manifest.xml` 保存实际 revision 清单。是否完整以 sync 退出状态和 verify 为准，不能仅看目录存在。
- 旧 `local_manifests/` 中的设备定义没有自动接入新基线。设备 bring-up 与新版产品定义另行实施，不把旧框架/设备分支假设带进来。

## 参考源码

选定源码统一位于 `reference/upstreams/`，与系统检出及可维护的自有组件分开。完整 URL 和目标分支见 `config/sources.json`，实际克隆结果见 `config/reference-sources.lock.json`。

- `liquidtab/`：`big-dictator/LiquidTab`，应用底栏与共用玻璃渲染参考。
- `openalive/`：`Maga-King/OpenAlive`，Alive 状态联动及资源接入参考，不将其实现直接视作已满足原生集成。
- `wooboxnx/`：`Blizzardwhite/WooBoxNX`，实用增强能力及配置参考。
- `penguin/`：`Project-PenguinOS` 的 manifest、frameworks/base、frameworks/native、SystemUI 库、Dialer、Settings、Launcher、PenguinDex、PenguinSystemUI 与 PenguinLaboratory，用于底栏和桌面模式对照。
- `axion/`：`AxionAOSP` 的 manifest、frameworks/base、frameworks/native、Launcher、AxionParts、Personalizations、SDK、vendor/lineage 与 AxPcMode，用于桌面模式、调度与配置链路对照。
- `avium/`：`AviumUI` 的 manifest、frameworks/base、frameworks/native、SystemUI 库、Settings、FeatureSettings、AviumUseful、AviumSystemUIEX、AviumFreeWindow 与 vendor/avium，用于逐项抽取实用能力。
- `evox/hardware-dolby/`：`Evolution-X-Devices/hardware_dolby`，Dolby 源码和接入规则；实际音频后端与配套组件仍需按目标设备核对。
- `root/kernelsu/`：`tiann/KernelSU`，上游机制参考；2026-11-15 用户已确定新版晚加载 root 的整体流程与逻辑全部沿用旧版最终 KSU grant，实现与迁移约束见 [功能说明](features/20261001-kernelsu-system-grant.md)。不以此参考仓库替换旧版管理器选择、默认策略或加载链路；当前仍待迁移。
- `shinkai/`：经 UsefulSaved 收藏 ID 95 定位，下载 `ShinkaiProject` 的 manifest、frameworks/base、frameworks/native、Settings、AppDataBackup、GameSpace、Sandbox、vendor/lineage 及系统/设备 sepolicy；分支为 `heptakaideka`，用于核对排除 Pixel 专属部分后的额外能力。
- `snapmod-docs/`：经 UsefulSaved 收藏 ID 91 定位的 `gavinliu/Snapmod` 官方站点/文档仓库；不是 Android 应用源码，不包含该收藏中的两款自制 `.mod` 模板。
- `hyperlight/`：用户补充确认的 `KiminonawaResa/HyperLight`，作者仓库已通过代理克隆；当前公开 main 仅有说明和图标，未取得 Android 模块实现源码。清单标记为 documentation，不能把克隆成功当成可移植源码已取得。
- `hyperspring/`：`olilio3/HyperSpring`，Apache-2.0，已克隆实际模块与玻璃着色器代码；其控制中心后景截图有至少 300ms 采样间隔，只能作为光学/接入参考，不能当作 Aurora 实时 QS 已实现。
- `backdrop/`：`Kyant0/AndroidLiquidGlass`，Apache-2.0，已克隆透镜渲染库与示例；原生 QS 的跨窗口后景输入需另外接入，细节见 [QS 需求文档](features/20261112-qs-liquid-glass.md)。
- `nectarlink/`：`lolz1990/nectarlink`，Aurora 互联会话应用的锁定 fork（GPL-3.0-or-later / MPL-2.0）。覆盖层见 `vendor/auroraos/interconnect/nectarlink/`。
- `pixelmotionsuite/`：`PoweredBySaintDiana/PixelMotionSuite`，Apache-2.0（AOD 含 MIT），Android 17 LSPosed 套件；对照 Pixel Launcher 907 动效、Overview Dock、启动页分层与全屏息屏壁纸。仅作原生移植参考，不把模块 APK 当产品交付；计划见 [功能说明](features/20261122-pixel-motion-suite.md)。

参考仓库仅下载相关组成仓库，不另行同步每个 ROM 的整棵 AOSP。Penguin/Axion 两个 DEX 候选均下载用于选型，不意味着在产品中同时启用。

```bash
source scripts/proxy-env.sh
python3 scripts/fetch-reference-sources.py --jobs 3
# 只检查/克隆其中几项：
python3 scripts/fetch-reference-sources.py --only liquidtab wooboxnx
```

重复运行校验已有来源、分支和工作区；不会自动 pull、重置或覆盖已有修改。失败项和各仓库 clone 日志在 `logs/reference-fetch/`。参考源码使用 `GIT_LFS_SKIP_SMUDGE=1`，LFS 资产可能仅为指针，实际功能接入所需的资产需另行拉取和核对。

本次下载由 `scripts/complete-source-downloads.py` 接管：等待已启动的下载退出后，分别继续基线同步和参考仓库校验，失败最多执行三轮，不强制重置工作区。控制器使用进程锁，状态写入 `logs/source-download-state.json`；后续日志分别在 `logs/uwu-download-resume.log` 和 `logs/references-download-resume.log`。`waiting` / `running` 表示仍在进行，`failed` 需查看日志处理，`verified` 才表示该阶段成功。首次下载的日志仍保留。

酷安参考内容已按用户要求从 UsefulSaved 核对：

- [74210631](https://www.coolapk.com/feed/74210631)：收藏 ID 91，正文 full、已读，为 Snapmod 带壳模板；导出正文未保留实际资源超链接，模板文件待取得。
- [74220300](https://www.coolapk.com/feed/74220300)：收藏 ID 95，正文 full、已读，为 Shinkai Project 评测，相关源码已加入清单；评测描述仍需代码核对。
- [73621693](https://www.coolapk.com/feed/73621693)：用户已确认项目为 HyperLight，原帖编号仍未命中收藏库。相关收藏 ID 151（[红龙驭者椎名立希的动态](https://www.coolapk.com/feed/72415886)）与 ID 127（[安卓模块的液态玻璃都做错了？](https://www.coolapk.com/feed/73089554)）保存正文 full、已读，仅作为相关参考，不替代原帖或配图核对。

本次 GitHub 下载使用 `scripts/proxy-env.sh` 的代理，已核对下载进程代理为本地 `127.0.0.1:7890`。Shinkai manifest 还引用 `shinkai_packages_apps_LMOFreeform`，目前匿名 GitHub 拉取未成功，不能将小窗侧栏的配套源码标为已取得。

## 旧树退役与保留内容

- 原 Voltage `source/` 已删除，失效的 `source-voltage` symlink 已移除。
- 删除前扫描 1,249 个 Git 项目，保存 27 个有本地改动的项目；归档含 2,798 个变更路径及非 repo 管理的本地组件。
- 本地归档：`backups/voltage-retirement-20261112/`。包含项目 HEAD/状态、可生成的 binary diff、当前文件快照、旧 manifest、独立组件和旧签名材料；验证了 17,671 个普通文件的 SHA-256 与原树一致。
- 个别旧仓库对象不完整，无法可靠生成全量 diff，已用当前文件快照补齐。历史工作归档不等同于完整 Git 对象备份，也不是新版已可重放的补丁集合。
- 备份目录限制为当前用户访问，禁止纳入版本库或公开分享。恢复旧文件时先解到独立目录核对，不整体覆盖新树。
- 旧根目录 `source-voltage-*` 日志/标记移至 `logs/legacy-voltage/`；旧 OTA 包移至 `releases/legacy-voltage/`。
- 根目录废弃的 `.repo/local_manifests/` 与旧 ASCP 初始化脚本已归档；真正的 Repo 元数据在 `source/.repo/`。
- 已有 `vendor/`、`devices/`、`patches/`、历史参考树和此前未提交改动保留，没有自动删除旧功能真相源。

旧 `apply-all.sh` 和 `apply-cerro-lunaris-build.sh` 仍会检查 Voltage manifest，拒绝操作当前 uwuAOSP 17.0 基线树，避免误用旧补丁链。`scripts/build-cerro.sh` 默认使用 AuroraAOSP 产品入口：`lunch aurora_cerro-cp2a-userdebug` 后 `uni otapackage`（输出 `aurora_cerro-ota.zip`，保留 `uwu_cerro` 兼容），通过 `scripts/start-uwu-build.py` 在用户级 systemd 服务中执行。cerro 设备树需先 `bash scripts/prepare-uwu-cerro-manifest.sh` 再 repo sync，并在 `device/nubia/cerro/` 使用 `aurora_cerro.mk` 产品定义。

## 验证范围

源码准备验收包括：归档校验、旧树移除、新基线识别、同步结果、参考仓库来源/分支/revision/工作区检查，以及新增工具的语法和保护路径。此次没有编译 ROM 或操作设备，不能据此声称设备支持或功能已实现。
