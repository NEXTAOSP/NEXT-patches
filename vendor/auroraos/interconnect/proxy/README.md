# Aurora 系统代理（已由独立模块 `vendor/auroraos/proxy/` 替代）

> **迁移说明（2026-12-05）**：系统透明代理已重构为独立系统特权应用与守护进程模块 `vendor/auroraos/proxy/`（`AuroraProxy` + `aurora_proxy_daemon` + `aurora_proxy_core`），提供 MD3E + Prism 引擎完整 FlClash UI 与无 VPN 接口 TPROXY 透明代理。旧互联内嵌 `ProxyActivity` 已重定向至 `org.auroraaosp.proxy`。本目录保留历史设计记录与合同参考。

目标为系统网络组件管理的 Mihomo 透明代理，支持 Clash YAML、节点订阅与分应用选择；无需 KernelSU。当前源码仍处于接入阶段，不能宣称手机上的系统代理已经可用。

## 配置导入

`config-import/` 复用锁定版本 Mihomo 的 YAML 与订阅转换器。只导入代理、提供者、规则、节点组和 hosts；运行端口、TUN 和控制端配置由系统管理。生成配置使用两个固定的 TPROXY listener，分别绑定 `127.0.0.1:17893` 和 `[::1]:17893`，各自开启 TCP/UDP；不会沿用导入文件中的 listener。锁定 Mihomo 的全局 `tproxy-port` 在 `allow-lan=false` 时只绑定 IPv4，因此此处使用独立 listener，避免 IPv6 路由没有对应入口。支持 VMess / VLESS 等链接及 Base64 订阅。完整 V2Ray JSON 仍不是全量导入；`v2raypreview/` 用标准库预览可识别的 VMess/VLESS/Trojan/Shadowsocks 出站，并列出入站、路由、DNS 等不支持字段。手机设置可保存该预览结果，只有在打包了导入工具时才做转换校验。`--install-dir` 和 `--mihomo` 先用可信核心验证，再原子替换私有配置，错误不输出订阅凭据。

## 分应用身份

Android `ProxyPolicy.java` 保存版本 1 的包名策略：

```json
{"version":1,"mode":"default-direct","packages":[{"package":"org.example.browser","action":"proxy"}]}
```

动作是 `proxy`、`direct` 或 `block`。每次启用重新用当前用户的 PackageManager 解析 UID，避免卸载重装后继续使用旧 UID。共享 UID 的包必须使用一致动作，解析结果包含同 UID 的所有包名供界面提示。已卸载、禁用或不属于当前用户的应用导致激活失败；代理核心和互联组件保持直连。默认代理按当前已安装应用 UID 集合生成，不选择系统 UID、隔离 UID 或 SDK sandbox UID。安装/移除/启用状态及用户前后台变化由 `ProxyPackageReceiver` 重新解析当前用户的包名策略；Aurora 互联中的系统代理页可导入配置、切换当前配置并编辑分应用动作。重新解析不会启动内核执行器。

Go `policy/` 校验版本 1 的 UID JSON，仅作为当次运行的派生策略，不作为跨重装恢复身份。拒绝未知字段、非法动作、重复 UID 和尾随内容。

## 路由生成

`aurora-proxy-policy --routing-plan runtime-options.json` 从标准输入读 UID 策略，输出 JSON 路由计划，**不会执行网络命令**。运行选项来自受信系统网络组件，含 `core_uid`、`exempt_uids`、`application_uids`、`bypass_networks`、`route_table`、`rule_priority`。ZeroTier 组件 UID 和所选私网 CIDR 必须作为豁免提供。路由表及优先级必须由运行服务分配和检查冲突，不能使用导入订阅指定的值。

计划包含 IPv4/IPv6 的 mangle/filter restore 内容、挂接/脱离链命令、路由安装/删除和独立链清理参数。只标记所选应用的 TCP/UDP；阻断规则独立处理该 UID 的出站 IP 流量，存量 socket 清理仍须运行服务接入。保留显式绑定网络的 socket 直连；loopback、链路本地、组播和给定 ZeroTier 私网绕行。仅 loopback 上带自有标记的包送到 TPROXY 17893 端口，不接管其他网卡入站或共享网络流量。

当前基线 netd 定义位 21–28 为 reserved，计划选择位 28（`0x10000000`），通过掩码修改并保留其他网络位。源码一致性检查为：

```sh
python3 scripts/check-uwu-proxy-contract.py
```

该检查仅验证源码布局、掩码、优先级边界和端口，**不代表已在 netd 中完成标记预留或动态路由资源分配**。后续 privileged 网络接入需实现冲突检查、两种 IP 协议就绪后再挂接 OUTPUT、失败撤回、核心健康检查与崩溃清理。已挂接时更新各表并不构成跨表或跨 IP 协议原子切换，不能直接以计划生成替代事务控制。

## 启停事务控制

`policy/transaction.go` 新增路由启停状态机，状态为 new、preparing、active、stopping、cleanup-required、stopped。输入仍先经过同一个 UID 策略/运行参数校验，再由生成结果构造操作；不接收任意 shell 或程序路径。它复制传入参数，避免调用者在规则生成后修改资源预留参数。

启动先由 privileged 网络后端持有 mark、路由表、优先级和链名的独占租约，检查核心身份、IPv4/IPv6 TCP/UDP 监听、内核能力及 VPN/lockdown 状态。两种协议的路由和未挂接链全部准备后，再跨协议安装阻断/输入挂钩，最后才接 OUTPUT 标记。三个启用关口均检查健康状态；运行阶段每秒检查一次，单次探测最多五秒。停止、健康失败和启动失败都先移除两种协议的 OUTPUT 标记入口，再撤输入/阻断挂钩、路由及链。停止上下文与用户取消上下文分离，清理最多等待 30 秒。

OUTPUT 撤回失败时保留路由与租约，进入 cleanup-required；其他挂钩撤回失败时也不删除仍可能被引用的链。所有清理均要求后端核实资源已不存在，不把任意命令失败当作“已经删除”。清理可重试，成功停止后重复停止不再执行操作。**跨表、跨协议并不原子**。状态机不自行杀掉核心；网络 owner 只有在确认入口撤回后才可结束核心或释放租约，否则会把仍被选择的流量送往失效监听。

`routingBackend` 目前是未接线的系统后端接口，要求 claim 原子检查预留、commit 在修改内核前持久记录意图、release 核实所有资源消失。提交失败按“可能已经应用但响应丢失”处理，回退会对租约所拥有的全部资源核对清理。后端必须实现租约恢复、严格限制操作及与 netd 生命周期的串行；接口注释或内存模拟不能代替这些实现。命令行仍可生成计划。Android `ProxyService` 在源码中可调用策略工具的标准化路径，并在本机构建包含 `/system_ext/bin/aurora-proxy-policy` 时执行规范化；它不会调用 `--routing-session`，也不会启动内核执行器。因此此状态机和设置界面都不表示系统代理已能启用。

## 特权执行与恢复

`policy/android_kernel.go` 是给 ROM 系统控制器使用的执行后端。它只调用固定的 `/system/bin/ip`、`iptables`、`ip6tables` 和对应 `*-restore`，环境和超时固定，标准错误不会写入日志。服务启动时要求 `/system_ext/etc/aurora-proxy/reservation.json` 为 root 拥有、不可被组/其他用户写入的固定 v1 描述；当前资源池为表 900–931、规则优先级 9000–9031、mark `0x10000000/0x10000000`。`system/netd` 补丁把 fwmark bit 28 明确命名为 `auroraProxy`，增加编译期资源范围断言和单元测试，并将描述文件加入互联模块的 required 资源。准备脚本在复制互联模块前要求这组补丁已经应用。

启动控制器通过 `--routing-session <受信运行参数文件> --core-pid <专用核心 PID> --state-dir <私有目录>` 运行，运行参数中的表/优先级可为 0，由内核后端在双方当前规则和表均空闲时分配。运行参数仍必须由系统服务生成，UI 和导入配置不能提供它们。控制器先打开并锁定私有目录的 `routing.lock`，恢复已有 v1 租约；有未清理租约时拒绝新会话。每次修改前把受限操作加入原子 `routing.json`，重启恢复只接受由当前策略重建的操作，不执行日志内任意字符串。启动后每五秒检查核心 PID 的 `/proc` 启动时间、受信 `/system_ext/bin/aurora-mihomo` 可执行文件、real/effective/saved/fs UID 和 IPv4/IPv6 TCP/UDP loopback socket；健康丢失进入清理。规则检查使用数字路由表和固定 mark，iptables 规则必须属于自己的链，陌生链/表/优先级直接拒绝。

`--recover-routing --state-dir <私有目录>` 只清理中断租约，不启动核心；清理必须核实两个协议的入口、链、规则和表均消失后才删除租约日志。网络变化期间系统服务应停止会话，先确认清理成功，再重新分配资源；不允许热替换运行中的规则计划。此后仍需把系统服务入口、SELinux 域/文件标签、核心镜像和真实 netd 调度接入设备产品配置；当前执行后端和 netd 补丁尚未编译或在手机运行。

## 可重放源码准备

运行 `python3 scripts/prepare-uwu-proxy.py --output <已存在父目录下的新目录>`，从 `config/reference-sources.lock.json` 锁定的 Mihomo commit 归档源码，再将 Aurora 导入器和策略/事务源码放到同一 Go module 下的 `cmd/aurora-config-import`、`cmd/aurora-proxy-policy`。不复制上游未提交改动，也不编译。输出保留上游许可证，`AURORA-PROVENANCE.json` 记录基线和覆层源码摘要；加 `--check` 可核对准备结果。已有输出与当前基线/覆层不同时明确失败，保留已有目录，不覆盖其中的工作。

本地已准备并重复核对 `.work/uwu/proxy-sources-20261115-b`。等全部移植结束后，按项目规则在独立受限后台进程运行该目录下 `go test ./cmd/aurora-proxy-policy ./cmd/aurora-config-import`，以及核心 Android 编译和真实网络验收。策略目录的独立 `go.mod` 继续支持单独执行其标准库测试；导入器依赖 Mihomo，应使用准备后的完整 module，不临时追踪最新上游。

## 验证与剩余任务

新 Go 路由测试覆盖两种 IP 协议、各 UID 动作、ZeroTier 绕行、默认代理只选已解析应用、共享基础系统豁免、跨用户 UID、参数拒绝和标签不进入命令。2026-11-15 已用源码树预置 Go 1.26.10 在 `vendor/auroraos/interconnect/proxy/policy` 执行 `go test -count=1 ./...` 并通过；因 Go 的 syscall 表在 amd64 缺少 `NLM_F_DUMP_INTR`，netlink 清单改用 linux/netlink.h 中的本地常量 `0x10`。`v2raypreview` 的标准库测试同样通过。导入器测试仍须在准备后的完整 Mihomo module 中执行。事务用例另覆盖所有启动阶段失败/丢失响应、三个健康关口、取消上下文不阻断回退、撤回失败保留资源、清理重试、运行时健康丢失、显式停止及参数不可变性。导入器用例覆盖两种协议监听、上游 listener 构造校验、订阅使用相同入口和拒绝导入覆盖系统监听；导入器测试未在本轮的独立 module 中执行。统一编译阶段在独立后台进程进行 Android 集成验收和真实网络验证。

仍需：系统守护进程与核心打包、SELinux 域、netd 接口和资源分配、TPROXY 内核能力检测、DNS 接入、IPv6/Wi-Fi/蜂窝切换、VPN 与 lockdown 协调、规则事务及崩溃回退、代理配置加密云备份和端到端实际流量验证。手机导入及分应用 UI 已在源码接入，但在核心和系统控制器进入产品构建并完成真机验收前，不能宣称手机代理可用。当前对显式选网的绕行及 VPN 的限制必须向 UI 提供真实状态，不能标注“所有流量均已代理”或“不可被检测”。
