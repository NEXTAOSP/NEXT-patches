# Aurora 系统底层透明代理（AuroraProxy）

更新：2026-12-05。

## 1. 目的与定位

为 AuroraAOSP（uwuAOSP 17.0 基线）提供独立、系统底层、应用无感知且具备 FlClash 完整能力的内置代理子系统，替代旧 `vendor/auroraos/interconnect/proxy/` 与互联内嵌代理入口。

## 2. 架构与核心组件

真相源位于 `vendor/auroraos/proxy/`，通过可重放脚本 [prepare-aurora-proxy.py](../../scripts/prepare-aurora-proxy.py) 生成并暂存至 `source/vendor/aurora-proxy/`：

- **底层透明代理与隐蔽性**：
  - 复用已合入 `source/system/netd/include/Fwmark.h` 的 `fwmark bit 28`（`0x10000000/0x10000000`）、路由表池 `900–931` 与规则优先级池 `9000–9031`（由 [check-uwu-proxy-contract.py](../../scripts/check-uwu-proxy-contract.py) 校对）。
  - 不走 `VpnService`，不创建 `tun0`，不注册 `TRANSPORT_VPN`，不设置全局 `http.proxyHost` / `Settings.Global.HTTP_PROXY`。
  - 路由计划、双栈 TPROXY（`127.0.0.1:17893` / `[::1]:17893` TCP+UDP）、UID 分应用（黑名单/白名单 + 单应用 `proxy`/`direct`/`block`）、租约锁与崩溃恢复位于 `vendor/auroraos/proxy/daemon/policy/`。
- **独立系统守护进程 `aurora_proxy_daemon`**：
  - 由 `init`（`vendor/auroraos/proxy/init/aurora_proxy.rc`）拉起，通过 `init` 托管 Unix Socket `/dev/socket/aurora_proxy`（SELinux 仅允许平台签名 `platform_app` 访问）提供生命周期、策略校验、配置编译预览与 `/v1/core/*`（HTTP + WebSocket）反向代理。
  - 启动时自动执行 `--recover-routing` 清理异常断电/崩溃遗留规则。
- **代理核心 `aurora_proxy_core`**：
  - 基于 `config/reference-sources.lock.json` 锁定的 `reference/upstreams/mihomo` 基线与 `vendor/auroraos/proxy/core/` 覆层构建。
  - 内置 FlClash 兼容编译与覆写引擎（Clash YAML / V2Ray / Base64 订阅导入、前置/后置/禁用规则覆写、YAML 深度合并覆写、DNS Fake-IP/Redir-Host、Sniffer 嗅探），强制锁定系统双栈 TPROXY listener 与 UDS 控制器，防止订阅注入 `tun` 或开放控制端口。
- **MD3E + Prism 引擎特权应用 `AuroraProxy` (`org.auroraaosp.proxy`)**：
  - 基于 `aurora_prism_runtime` 的 `PrismHost` / `PrismShell` / `PrismNode`（含新增向后兼容的 `PrismNode.Custom`），默认 `BaselineMd3eArchetype` 并通过 `PrismThemePublication.observe()` 实时跟随系统激活的 `.prism` 主题。
  - 完整覆盖 FlClash 功能：仪表盘（开关/隐蔽诊断/实时双线速率图/流量与内存/出站模式/ZeroTier 快捷开关/IP 检测）、代理（策略组/双列节点网格/并发测速/排序搜索/Proxy Providers）、配置（订阅流量进度与到期日/URL/剪贴板/文件导入/YAML 编辑/FlClash 覆写与编译预览）、组网与流量（分应用黑名单与白名单/单应用代理直连阻断/共享 UID 提示、完整 ZeroTier 管理、活跃连接筛选与断开、实时分级日志流）、设置（TPROXY 与内核能力诊断/DNS/Sniffer/核心高级参数/生效规则查看/Rule Providers/Geo 资源更新/本地与 WebDAV 备份恢复）及 QS 快捷磁贴、开机自启与包变更自动重解析。
- **系统底层 ZeroTier 完整集成（复用 `aurora_zerotier_system`）**：
  - 通过 Binder AIDL（`aurora_zerotier_system_interface-java` -> `aurora_zerotier` 服务）直接驱动系统级 ZeroTier 守护进程与无 VPN 接口虚拟网卡 `aurorazt0`（SELinux 放行 `platform_app` 访问 `aurora_zerotier_system_service`）。
  - 支持多 ZeroTier 网络保存与切换、Allow Global 全局路由开关、10 位 Node ID 展示与复制、`aurorazt0` IPv4/IPv6/MAC/MTU 实时状态、路由与对端连通性检测、270 字符 `identity.secret` 节点身份备份与导入替换、开机自动连接，以及启动 TPROXY 透明代理时自动读取 `aurorazt0` 网段并注入 `bypass_networks` 实现代理与 ZeroTier 无缝共存。

## 3. 接入方式与旧入口退役

- 产品配置：`source/vendor/uwu/config/common.mk` 引入 `vendor/aurora-proxy/product.mk`。
- SELinux：`source/device/nubia/cerro/BoardConfig.mk` 引入 `vendor/aurora-proxy/sepolicy/private`。
- 旧互联入口：`vendor/auroraos/interconnect/zerotier/src/org/auroraaosp/interconnect/ProxyActivity.java` 已自动重定向至 `org.auroraaosp.proxy.ACTION_OPEN`。

## 4. 验证记录

- **Go 单元测试**：`aurora-proxy-daemon`、`aurora-proxy-daemon/policy`、`github.com/metacubex/mihomo/cmd/aurora-proxy-core` 全部通过；`arm64` 静态二进制 `aurora_proxy_daemon`、`aurora_proxy_core` 构建并通过 [prepare-aurora-proxy.py](../../scripts/prepare-aurora-proxy.py) 暂存至 `source/vendor/aurora-proxy/`。
- **源码合同校验**：`python3 scripts/check-uwu-proxy-contract.py` 通过。
- **AOSP 模块与 SELinux 编译**：已完成 Soong / Kati / Make 图解析验证，修复了 `reservation.json` 重复模块冲突（复用 `aurora-proxy-network-reservation`）与 `aurora_proxy_daemon.te` 中 `sock_file` neverallow 检查；续跑增量编译时因 `source/out` 正被并发的 `aurora_prism_core / AuroraPrismStudio` 构建占用（`uni: another uni process is using /data/AuroraAOSP/source/out`）而暂停，待该并发构建结束后再执行最终编译与产物核对。
- **真机初测与修复（2026-12-06，cerro `320243913409`）**：
  - 实机核对 `AuroraProxy.apk`、`aurora_proxy_daemon`、`aurora_proxy_core`、`aurora_proxy.rc` 已全部编入 `/system_ext/`，SELinux 文件标签生效。
  - 通过 `dmesg` 与实机测试定位出 3 个启动问题并已在源码与暂存树修复：
    1. Android `init` 的 `socket` 指令只执行 `bind()` 不调用 `listen()`，导致 Go `net.FileListener()` 退出码 1；已在 `daemon/main.go` 补上 `syscall.Listen(fd, 128)`。
    2. `durable.go` 要求路由租约目录严格为 `0700 root:root`，而 `/data/misc/aurora_proxy` 为 `0750 root:inet`；已拆出独立 `0700` 子目录 `/data/misc/aurora_proxy/routing` 给租约状态使用。
    3. `AuroraProxy`（`platform_app`，非 `uid=1000`）需要 DAC 可连接 `/dev/socket/aurora_proxy`；已将 `aurora_proxy.rc` 调整为 `0666 system system`（SELinux `aurora_proxy_socket` 仍严格仅放行 `platform_app`）。
  - **二次真机排障与修复（2026-12-06 晚，cerro `320243913409`）**：
    - 确认 `aurora_proxy_daemon`、`aurora_zerotier_system` 均已正常 `running`，`/dev/socket/aurora_proxy` 返回 `stealth_mode_ready: true`（5 项内核 TPROXY/owner/socket/IPv6/reservation 能力全就绪）。
    - 实机复现用户配置（`e630ca70.yaml`）启动流程，定位出 3 个运行时阻断根因并已修复：
      1. **纯 Go 缺少 Android 根证书路径**：`CGO_ENABLED=0 GOOS=linux` 下 Go `crypto/x509` 默认查找 `/etc/ssl/certs`（Android 不存在），导致 `aurora_proxy_core` 下载 `geoip.metadb` / DoH / TLS 全部报 `x509: certificate signed by unknown authority`；已在 `core/main.go` 与 `daemon/core_supervisor.go` 自动注入 `SSL_CERT_DIR=/apex/com.android.conscrypt/cacerts:/system/etc/security/cacerts`，并在 `aurora_proxy_daemon.te` 放行读取 `system_security_cacerts_file`（真机实测注入 `SSL_CERT_DIR` 后立即 `COMPILE_OK`）。
      2. **降权子进程丢失 `CAP_NET_ADMIN`**：`daemon` 降权到 `net_raw (3004)` 拉起 `aurora_proxy_core` 时未设置 `AmbientCaps`，会导致 TPROXY `IP_TRANSPARENT` 绑定失败；已在 `core_supervisor.go` 添加 `AmbientCaps: [CAP_NET_ADMIN, CAP_NET_BIND_SERVICE]`，并在 `aurora_proxy.rc` / `aurora_proxy_daemon.te` 补齐 `SETPCAP` 能力。
      3. **`core.sock` 目录写权限**：原路径 `/data/misc/aurora_proxy/core.sock` 所在目录为 `0750 root:inet`（`net_raw` 无写权限）；已迁至 `core-home`（`0750 net_raw:inet`）内的 `core-home/core.sock` 并同步 `chown` 校验期间生成的 `geoip.metadb`/`GeoSite.dat`。
    - 以上修复已通过全量 Go 单测、重编 `arm64` 版 `aurora_proxy_daemon` 与 `aurora_proxy_core` 并暂存至 `source/vendor/aurora-proxy/`，待下一次 `system_ext` / `otapackage` 编译刷入后生效。
  - **三次排障与 SELinux `platform_app_36` 根因修复（2026-12-07）**：
    - 现象：用户点击启动提示「守护进程未连接，permission denied」。
    - 根因：Android 17（`seapp_contexts:192`）将所有 `seinfo=platform` 应用分配到独立类型 **`platform_app_36`**（不再是 `platform_app`），此前 `aurora_proxy_daemon.te` 仅放行了 `platform_app`，导致 `org.auroraaosp.proxy`（运行于 `u:r:platform_app_36:s0:c512,c768`）连接 `/dev/socket/aurora_proxy` 与访问 `aurora_zerotier_system_service` 均被 SELinux 拒绝（`EACCES`）。
    - 修复：在 `vendor/auroraos/proxy/sepolicy/private/aurora_proxy_daemon.te` 中同步放行 `{ platform_app platform_app_36 }` 连接 `aurora_proxy_socket`/`aurora_proxy_daemon` 与调用 `aurora_zerotier_system`，同时补齐 `system_file:lnk_file`、`self:lnk_file` 与 `self:netlink_netfilter_socket` 规则。
    - 另据宽容模式实机报错 `open /data/misc/aurora_proxy/core-home/.aurora-tmp-*: permission denied` 定位到 Linux DAC 权限根因：`aurora_proxy_daemon` 不带 `CAP_DAC_OVERRIDE`，而 `core-home` 为 `0750 net_raw:inet`（组无写权）且 `core.sock` 原为 `0600`；已将 `core-home` 统一调整为 `0770 root:net_raw`、`core.sock` 调整为 `0660 net_raw:net_raw` 并在启动前自动 `chown`/`chmod` 修复脏刷旧目录。
  - **四次实机全链路压测与修复（2026-12-07 晚，cerro `320243913409`）**：
    - 实机复现并连续定位修复 3 个底层运行时问题：
      1. `aurora_proxy_core compile --validate` 期间 Mihomo `logrus` 将 `level=info` 日志输出到 `stdout`，污染了 `runtime-config.yaml` 首行导致核心报 YAML 解析失败；已在 `core/main.go` 静默 `compile`/`inspect` 日志并让 `core_supervisor.go` 改走 `--output` 临时文件，同时合并捕获核心 `stdout+stderr`。
      2. Android 17 `netd` 开机默认在优先级 `11000` 安装 `uidrange 0-0` 的 OIF 规则（即使无 VPN），导致 `android_kernel.go` 的 `noVPN`（原检查 `10000..14000`）误判为 VPN 激活；已收窄至真实 VPN/lockdown 区间 `12000..14000`。
      3. `android_kernel.go` 调用 `/system/bin/ip` 时传入了 Android `iproute2` 不支持的 `-numeric` 参数导致 `cannot inspect reserved routing table`；已移除 `-numeric`。
      4. Android `/proc` 挂载了 `hidepid=invisible`（`gid=3009 readproc`），导致无 `readproc` 的 `aurora_proxy_daemon` 读不到降权子进程 `/proc/<core_pid>/stat` 与 `/proc/<core_pid>/fd` 而误报 `proxy core is not running`；已将 `android_kernel.go` 改为 `kill(corePID, 0)` 存活检查 + `/proc/self/net/{tcp,udp,tcp6,udp6}` 校验 4 个 17893 回环监听 socket 归属 `coreUID (3004)`，无需 `readproc` 或 `CAP_SYS_PTRACE`。
      5. 同步在 `aurora_proxy_daemon.te` 补齐 `proc_stat:file r_file_perms` 与 `dontaudit tun_device:chr_file getattr`。
    - **端到端真机验收通过**（在 `320243913409` 上使用重编的 `arm64` 二进制 + 用户真实配置 `e630ca70.yaml` 实测）：
      - `POST /v1/start` -> `200 OK`（`state=running`, `core_running=true`, `routing_active=true`, `route_table=900`, `rule_priority=9000`）。
      - `GET /v1/core/proxies` 经 UDS 反向代理返回真实 Mihomo 策略组与节点 JSON（`200 OK`）。
      - 内核策略路由 `9000: from all fwmark 0x10000000/0x10000000 lookup 900` 与 `aurora_proxy_out` 链正确生效，且 `tun0` 不存在（无 VPN 接口）。
      - `POST /v1/stop` -> `200 OK`，停止后 `ip rule` 与 `iptables` 链 100% 清理无残留。
    - 修复后的二进制与 SELinux 策略已全部暂存至 `source/vendor/aurora-proxy/`；另在 Enforcing 模式下通过热挂载 + `ksud sepolicy patch` 实测抓出 Android 17 MLS 隔离约束（`platform_app_36` 携带 `:s0:c512,c768`），已为 `aurora_proxy_socket` 补上 `mlstrustedobject`、为 `aurora_proxy_daemon` 补上 `mlstrustedsubject`，实测 Enforcing 模式下 App 连接守护进程与 ZeroTier 均达到零 AVC 拒绝（`ZERO_NEW_DENIALS`），并已同步落盘至 `vendor/auroraos/proxy/sepolicy/private/aurora_proxy_daemon.te` 与 `source/vendor/aurora-proxy/`。
  - **五次排障（2026-12-07 晚，cerro `320243913409`，init 拉起路径）**：核心进程与监听都正常，但启动必然失败、停止请求永久挂起。逐项定位：
    1. **失去 `CAP_KILL` 后不能用信号探测或结束核心**：`aurora_proxy_daemon` 由 init 以 `user root` + 固定 capability 集（`CapEff=0x35c1`，不含 `CAP_KILL`/`CAP_SYS_PTRACE`）拉起，核心又已降权到 `net_raw (3004)`，因此 `kill(pid, 0)` 与 `SIGTERM` 一律 `EPERM`。旧健康检查把 `kill(pid,0)` 当作存活判据，于是每次启动都在首个事务关口报 “proxy core is not running”；旧 `Stop()` 忽略信号失败后无限等待 `Wait()`，`/v1/stop` 卡死并让守护进程停在 `stopping`。
       - 修复：健康判据改为 `/proc/self/net/{tcp,udp,tcp6,udp6}` 中四个 `17893` 回环监听归 `coreUID` 所有（与核心同生共死，可代替存活探测）；核心改为**stdin EOF 即优雅退出**（守护进程持写端，关闭即退出，父进程崩溃也会触发），`Stop()` 以 EOF 为主通道、信号仅作 best-effort，并给等待加上 5s + 3s 上界，超时返回错误而不是挂起。
       - `/proc` 以 `hidepid=invisible,gid=3009` 挂载，守护进程读不到核心的 `/proc/<pid>/stat`，启动时间身份校验按“不可见”降级；`processStart` 的错误文案改为如实报告可见性问题。
    2. **核心就绪与监听顺序竞态**：守护进程在 `core.sock` 可连接时就返回成功，而入站监听可能稍后才绑定。`RunSession` 在分配资源前最多等 3 秒监听就绪，避免首个健康关口误判。
    3. **启动失败遗留孤儿核心**：事务回滚后原逻辑只把状态置为 `error`，核心继续运行。现在确认路由已撤除、租约已释放后由守护进程主动结束核心。
    4. **SELinux 策略缺项（源码已补，需随镜像生效）**：`/proc/self/net/{tcp,udp}` 在 Android 17 标记为 `proc_net_tcp_udp`（不是 `proc_net`），`ip` 需要读 netd 的 `net_data_file`（`/data/misc/net/rt_tables`），`ip route/rule add|del` 需要 `netlink_route_socket nlmsg_write`（`create_socket_perms_no_ioctl` 不含 `nlmsg_*`），`iptables` 会探测 netd 共享 BPF（`fs_bpf*`，属 `bpfloader.te` neverallow 范围，只能 `dontaudit`）。这些规则已写入 `vendor/auroraos/proxy/sepolicy/private/aurora_proxy_daemon.te`，并用宿主编译的 `secilc` 基于设备自带 CIL（含 neverallow 检查）验证通过。
    5. **旧策略下的降级就绪凭据**：策略未更新前 `/proc/self/net` 读取会被拒，守护进程改用核心在绑定入站后写入 `core-home/core-ready.json` 的就绪凭据（含每次启动的随机 token、pid、uid、属主与权限校验）作为回退；策略更新后自动回到监听校验。
  - **本轮验收**：以上修复经 `go test ./...`（daemon + policy + core）与 `source/vendor/aurora-proxy` 重新构建；在 Permissive 下以真机 App 与 `/v1/start` 复核：`state=running`、`routing_active=true`（表 900/优先级 9000）、真实 TProxy 连接（`inbound=aurora-tproxy-v4`、`127.0.0.1:17893`）与流量计数出现、`/v1/stop` 6 秒内回到 `stopped` 且 `ip rule`/`iptables` 链与租约全部清空。
  - **遗留（必须提级）**：设备当前镜像的 SELinux 策略是在本轮补丁之前编译的，Enforcing 下 `route-add` 仍会因缺 `nlmsg_write` 被拒；**需重新编译并刷入 `system`（plat policy）与 `system_ext`（模块二进制/rc）后，Enforcing 才能启动并验收**。本轮未敢把宿主编译的自制策略直接 `cat > /sys/fs/selinux/load`：设备 CIL 自行编译出的二进制与运行中策略大小不一致（1.78 MB vs 2.39 MB），无法证明等价，不做未验证的策略热替换。
  - **六次排障与平台策略修复（2026-12-08，Enforcing 启动的最后一层阻碍）**：
    1. **现象**：Enforcing 下 `iptables-restore --noflush` 在 COMMIT 处报 `line N failed`/`iptables: Permission denied.`，事务回滚使启动必失败；Permissive 下同一请求完全正常。`CapEff` 含 `CAP_NET_ADMIN`、`ip route/rule` 正常、`iptables -L` 正常，且 dmesg **没有**该域的 AVC（因此此前被误判为“策略已补齐”）。
    2. **根因**：Android 的 mangle 表并非空表——netd 的带宽模块会写入 `-m bpf --object-pinned /sys/fs/bpf/netd_shared/prog_netd_skfilter_egress_xtbpf`。`iptables` 在整表读改写（`--noflush` 保留既有规则）时会重新解析这条规则并通过 `bpf(BPF_OBJ_GET)` 取回 pinned 程序；内核 `selinux_bpf_prog` 钩子按 `bpf:prog_run` 检查，未被允许即返回 `EACCES`（错误发生在 setsockopt 提交阶段，且 denial 不对应文件名/套接字权限，常规 AVC 检索容易漏掉）。AOSP 对此有明确注释：`netutils_wrapper` 获得 pinned BPF 访问正是为了“vendor code that update the iptables rules at runtime … reload the whole chain including the xt_bpf rules”。
    3. **修复**：`bpfdomain` 要求域不得持有 `net_admin/net_raw`（例外表仅有 netd/netutils_wrapper/system_server 等），因此需要平台策略配合：
       - 在 plat 策略中声明域（`system/sepolicy/private/aurora_proxy_daemon.te`，`domain, coredomain, mlstrustedsubject`），使 neverallow 可引用；
       - `bpfdomain.te` 的能力 neverallow 例外表加入 `-aurora_proxy_daemon`；
       - `bpfloader.te` 的 `fs_bpf_netd_shared:file` 读取 neverallow 例外表加入 `-aurora_proxy_daemon`；
       - 模块策略增加 `typeattribute aurora_proxy_daemon bpfdomain;`、`bpfloader:bpf prog_run`、`fs_bpf`/`fs_bpf_netd_shared` 的 dir search 与 file read，删除原先只做静默的 `dontaudit`。
       - 平台改动以 `patches/aurora/proxy-bpf-policy/`（`series.json` + `sepolicy.patch`）与 `scripts/apply-aurora-proxy-bpf-policy.py` 重放；改动会随 `system` 分区（plat policy）编入 OTA。
    4. **并发/状态机加固**（同一轮）：`/v1/start` 现在在持锁时一次性抢占 `starting` 状态并在停止旧会话前完成，避免两个并发启动同时改写 iptables；路由句柄在等待期间即登记，使并发停止总能取消并等待本次激活；`routeDone/routeCancel` 在会话结束后清空，避免旧错误被当作“停止失败”反复回放；激活完成（全部事务关口通过）后才向 App 返回成功，失败即回滚并结束核心。
  - **本轮验收（2026-12-08，Permissive 下的完整功能面）**：使用干净重编的 `aurora_proxy_daemon`（含并发修复）真机复核：启动后 TProxy 双向规则/策略路由生效、真实连接与速率可见；代理页节点测速与切换、配置页 YAML 编辑、分应用策略切换并“立即刷新生效”、设置页诊断（TPROXY/xt_owner/资源预留）、停止后规则/租约清理均正常。ZeroTier 侧：系统守护进程在线、`aurorazt0` 获取 `10.186.55.15/24`、App 显示在线/节点 ID/网卡信息、断开与重连均生效、代理按 `10.186.55.0/24` 自动绕行、`auto_bypass_in_proxy` 与身份备份入口可用。**Enforcing 验收待刷入含上述平台策略的 `system`/`system_ext` 镜像后进行。**
  - **2026-12-10 Enforcing 实机排障与修复（`cerro` / `17.0.184-20261210`）**：
    - **根因**：12-10 构建在 SELinux `Enforcing` 模式下守护进程、Socket、权限与策略路由本身均已正常（零 `aurora_proxy` AVC 拒绝），但新机 `/data/misc/aurora_proxy/core-home/` 内缺少 `geoip.metadb` / `GeoIP.dat` / `GeoSite.dat`。任何带 `GEOIP`/`GEOSITE` 规则或 `dns.fallback` 的配置在 `aurora_proxy_core compile --validate` 阶段都会触发 Mihomo 同步直连 GitHub 下载 Geo 数据库，在境内网络阻塞超 20s 后被 `CompileProfile` 超时 `SIGKILL`，导致 `/v1/status` 报 `last_error: "signal: killed"`。
    - **永久修复**：在 `vendor/auroraos/proxy/geo/` 预置 `geoip.metadb`、`GeoIP.dat`、`GeoSite.dat`，通过 `Android.bp` + `product.mk` 打包安装至 `/system_ext/etc/aurora_proxy/geo/`；`daemon/core_supervisor.go` 在 `ensureCoreHome()` 中自动将缺失或空文件原子拷贝到 `core-home/`（不覆盖用户已更新的非空文件），并在 `CompileProfile` 超时时返回明确中文提示而非 `signal: killed`。
    - **实机验证（Enforcing）**：向真机 `/data/misc/aurora_proxy/core-home/` 补齐三份 Geo 数据库后，用户真实配置 `compile --validate` 耗时降至 `0.40s`；`POST /v1/start`、`ip rule`（9000 -> table 900）、`iptables -t mangle`（`aurora_proxy_out` / `aurora_proxy_in`）、`127.0.0.1:17893` / `[::1]:17893` 监听、以应用 UID `10229` 经 TPROXY 访问 `https://www.google.com/generate_204` 返回 `HTTP/1.1 204 No Content`、`/v1/core/connections` 有流量记录、`POST /v1/stop` 清理均在 `Enforcing` 下通过且无 `aurora_proxy` AVC 拒绝。Go 单测（含 `TestEnsureCoreHomeSeedsGeoDatabases`）与 `scripts/prepare-aurora-proxy.py`、`scripts/check-uwu-proxy-contract.py` 全部通过；完整 ROM 打包验证待下一次构建刷入后确认。
  - **2026-12-14 全栈深度审计与全量 Bug 修复**：
    - **路由 / TPROXY / DNS / Netlink（`daemon/policy/`）**：新增 `nat OUTPUT` `aurora_proxy_dns` 链（UDP/TCP 53 重定向至 Mihomo DNS `1053`，豁免 `CoreUID`、`lo`、`aurorazt+`、`LOCAL`）并在开启 DNS 接管时在 `filter OUTPUT` 拒绝非核心 TCP/853 DoT 以避免 DNS 泄漏与 `fake-ip` 失效；补齐 `LOCAL`/`BROADCAST`/`aurorazt+`/`0x20000`（`protectedFromVpn`）绕行与 TCP `CONNMARK`（防 `TIME_WAIT`/孤儿包泄漏）；接入 `CoreAlive` 实时探活消除 `core-ready.json` 死核心黑洞；修复 `durable.go` `Close()` 泄漏 `routing.lock`、加入 `boot_id` 校验与跨 OTA `PlanDigest` 宽容清理；`netlink.go` 支持 `EINTR`/`NLM_F_DUMP_INTR` 重试与 `>=1ms` 超时保护，`monitor()` 容忍连续 3 次瞬态网络切换抖动；补全 `noVPN()` 优先级区间（`10000`/`12000..14000`/`24000`/`27000`/`28000`）与非掩码 `fwmark` 判断；修复重复 jump 清理、`aurora_proxy_block` 放行 `lo`、`stderr` 捕获、`ProbeCapabilities` 回退与 `0.0.0.0/0` 拒绝。
    - **守护进程 / 核心 / init（`daemon/`、`core/`、`init/`）**：修复 `coreSupervisor` 启动秒退竞态与 `stdinW` FD 泄漏并接入异常退出即时撤路由回调；`Reload()` 改为经 `core.sock` 调 Mihomo `PUT /configs?force=true`（绕开无 `CAP_KILL` 导致 `SIGHUP` 必报 `EPERM`）；`api.go` 加入外层 `lifecycleMu` 串行化启停/重载/恢复并修复 `err.Error()` 空指针与状态覆盖；`main.go` 改为先 `httpServer.Shutdown` 再 `stopInternal` 并接入 `SO_PEERCRED` 校验；`CompileProfile` 降权到 `coreUID` 并递归 `chownCoreHome()`；`compile.go` 修复 `DNSOverride`/`SnifferConfig` `*bool` 合并、`respect-rules` 自动补全 `proxy-server-nameserver`、强制锁死 `dns.listen=127.0.0.1:1053` 与敏感字段清理、修复订阅重名/保留名冲突；`/v1/core/*` 补齐 `CloseIdleConnections`、`%2F` `RawPath` 与 WebSocket 半关闭；`aurora_proxy.rc` 将 `writepid` 升级为 `task_profiles ServiceCapacityLow`。
    - **Android 应用（`app/`）**：`ProxyPackageReceiver` 移除 `ACTION_PACKAGE_CHANGED`、过滤 `EXTRA_REPLACING` 并改为 3s 防抖 `ProxyPackageSyncJobService`；`ProxyBootReceiver` 改为 `ProxyBootJobService` 等待 `aurorazt0` 并退避重试守护进程；修复 `ProfileSyncJobService` 复用崩溃、`ProfileSyncScheduler` 重复取消与 `state.json` 并发写竞态；`DaemonClient` WebSocket 设 `soTimeout=0`、取消即关 socket、支持分片帧与前台自动重连；`PackageUidResolver` 支持多用户/工作资料/分身应用 UID 并透出警告；`ZeroTierClient` 取消反射直调 `svc.lastError` 并过滤非法前缀；`ProxyTileService` 与 `ProxyActivity` 文件/SAF I/O 全量移出主线程；补齐 `profileFile` 路径穿越校验、订阅跨协议跳转与 16MB 上限、前台生命周期门控、编辑前预校验与 `exported="false"`。
    - **验证状态**：`go test -race ./...`（`aurora-proxy-daemon` 9/9、`aurora-proxy-daemon/policy` 37/37）、`cmd/aurora-proxy-core`（5/5）、`scripts/prepare-aurora-proxy.py`（重编 `arm64` 二进制并全量同步至 `source/vendor/aurora-proxy/`）、`scripts/check-uwu-proxy-contract.py` 与 `app/`/`init/`/`sepolicy/` 双向零差异核对均全部通过；`AuroraProxy.apk` 的 AOSP 编译与真机验收待后续统一编译刷入后确认。
