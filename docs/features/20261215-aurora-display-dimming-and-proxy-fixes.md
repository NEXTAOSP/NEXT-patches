# AuroraAOSP 调光/亮度修复与系统代理离线/节点/保活修复设计文档

> 日期：2026-12-15  
> 涉及模块：`frameworks/base`（`AuroraDisplayOpticsController`、`AuroraDisplayOpticsMath`）、`packages/apps/Settings`（`AuroraColorCalibrationSettings`）、`device/nubia/sm8650-common`（亮度曲线对齐）、`vendor/auroraos/proxy`（`core`、`daemon`、`app`）

---

## 一、调光与亮度相关问题修复

### 1.1 根因清单
1. **0% 最低亮度跳闪**：`AuroraDisplayOpticsController.transformBacklight()` 判断 `requestedBacklight > 0.0f`，`AuroraDisplayOpticsMath` 判断 `<= 0.0f`；但 `DisplayPowerState` 息屏传 `BRIGHTNESS_OFF_FLOAT (-1.0f)`，`0.0f` 是合法最低亮屏亮度。拖到 0% 时误判息屏，伪 DC 矩阵瞬间清空导致画面突然闪亮一下。
2. **平滑调光期间色彩校准卡死**：`mLastRequestedBacklight` 每帧无条件覆盖，120Hz `RampAnimator` 每帧增量 `< 0.002f`，导致 `Math.abs(requestedBacklight - mLastRequestedBacklight) >= 0.002f` 永远为 `false`，自动亮度平滑渐变过程中色彩校准矩阵卡在初始值。
3. **AOD / Doze 期间极暗（Ultra Dim）未暂停**：`transformBacklight()` 仅在非亮屏时清了伪 DC 矩阵，未清 `LEVEL_COLOR_MATRIX_AURORA_EXTRA_DIM`，导致 AOD 下背光本就极低时还叠乘 `0.03f` 极暗矩阵，AOD 几乎黑屏。
4. **息屏 ColorFade 瞬间闪亮**：`ColorFadeLevel == 0` 时面板物理背光可能还钳在伪 DC `threshold (0.75)` 且 `PhotonicModulator` 尚未异步关屏，立即清伪 DC 矩阵会闪一下。应以 `screenState != Display.STATE_ON` 为准暂停/清理。
5. **AOSP `ReduceBrightColors` 与 Aurora Ultra Dim 叠加**：两者分别占用 Level `250` 和 `255`，同时开启会叠乘导致屏幕几乎全黑。需在开启 Aurora Ultra Dim 时自动关闭 AOSP `REDUCE_BRIGHT_COLORS_ACTIVATED`，反之亦然。
6. **色彩校准向导返回键/点外部取消未还原曲线**：`AuroraColorCalibrationSettings` 仅在取消按钮恢复 `savedCurveBefore`，需补 `OnDismissListener`。
7. **硬件 DC 节点切换/息屏未清理 + `DisplayListener` 冗余唤醒**：切节点前清旧节点；非 `STATE_ON` 关闭硬件 DC 节点；`registerDisplayListener` 仅订阅 `EVENT_TYPE_DISPLAY_REFRESH_RATE`。
8. **`sm8650-common` 亮度映射与 `config_autoBrightnessDisplayValuesNits` 对齐**：`display_id_*.xml` 最高仅 `549.2` nits 且禁用了 HBM，而 `FrameworksResTarget_Vendor` 自动亮度曲线最高写到 `2050` nits，导致 5200 lux 即顶满 100% 亮度条。需检查并对齐自动亮度 nits 曲线或面板峰值定义。

---

## 二、系统代理（Aurora System Proxy）问题修复

### 2.1 根因清单
1. **关掉代理后无法查看节点**：
   - `ProxiesBoard`（`ProxiesComponents.kt:35-44`）在 `!state.status.isRunning` 时直接渲染空状态占位提示，完全不展示节点。
   - `ProxyViewModel.refreshProxies()` 只请求运行中 Mihomo UDS（`/v1/core/proxies`），核心关闭时 `core.sock` 不存在直接失败。
2. **每次启动都要重新校验/联网，获取不了就开不了**：
   - `POST /v1/start` 每次无条件运行 `aurora_proxy_core compile --validate`，而 `runCompileSubcommand` 未安装离线 `net.DefaultResolver.Dial` 护栏，若配置引用缺失的 Geo 数据库（如 `ASN.mmdb`）或远程规则集，会直接在 `compile` 阶段尝试直连外网下载并超时失败（30s/60s）。
   - 启动核心时 `hub.Parse()` 同步等待 `loadProvider` 拉取远程 `proxy-providers` / `rule-providers`，超时即导致 `core.sock`（8s）或 `core-ready.json`（3s）就绪超时而启动失败。
3. **运行中因刷新/校验失败导致断连停机**：
   - 应用安装/卸载（`ProxyPackageSyncJobService`）或 ZeroTier 状态刷新在代理已运行时仍调用 `daemon.start()`（会先强杀当前会话与 core 再重新编译校验），一旦离线或校验超时就把正常运行的代理杀停。
   - `ProfileSyncService` / `PUT /configs?force=true` 重载核心时若等待远程 provider 超过健康检查窗口（15s），`routingTransaction.monitor` 会误判核心失联并 teardown 路由停止代理。

### 2.2 修复方案
1. **离线节点查看与节点选择持久化**：
   - `core/compile.go`：`compile` 默认写入 `profile: { store-selected: true }`；扩展 `inspectProfile`（及 `/v1/profile/inspect`）直接离线解析 YAML 中的 `proxy-groups`（`name`、`type`、`all`）与 `proxies`（`name`、`type`、`udp`）。
   - `ProxyViewModel.kt` & `ProxiesComponents.kt`：即使代理未启动，也通过本地离线 inspect 结果展示完整策略组与节点列表（顶部提示“核心未运行 · 仅查看”），并在运行态时持久化最近节点信息。
2. **离线零阻塞启动**：
   - `core/main.go`：`runCompileSubcommand` 同样安装本地拒绝联网的 `Dial` 护栏，并跳过远程下载；支持 `compile` 纯离线语法校验。
   - `daemon/api.go` & `daemon/core_supervisor.go`：当本地已有最近编译成功的 `runtime-config.yaml` 且请求校验遇到瞬时问题时，支持离线直接用合法配置拉起核心；在 `core/main.go` 中避免远程 provider 初始同步卡死核心就绪信号（`core.sock` / `core-ready.json`）。
3. **运行期配置保活 & 轻量路由热刷新**：
   - `daemon/api.go` 新增 `POST /v1/routing/refresh`（仅刷新策略路由与 UID 规则，不重启核心）；`ProxyPackageSyncJobService` 与 `refreshZeroTierStatus` 在运行中只调轻量路由刷新而不调 `start()`。
   - `handleReload` 校验或重载失败时保持当前健康运行的核心与路由不受影响。
