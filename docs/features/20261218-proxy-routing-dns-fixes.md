# 代理守护进程路由/DNS 修复（2026-12-18）

基线：`vendor/auroraos/proxy`（NEXT-patches）→ 同步到 `NEXTAOSP/platform_vendor_aurora-proxy` `17`。

| # | 问题 | 修复 |
|---|---|---|
| 1 | `newDaemonServer` 未绑定 `onExit`，核心崩溃后路由规则残留、状态不更新 | `sup.onExit = d.handleCoreUnexpectedExit` |
| 2 | 守护进程从不传 `DNSPort`；配置里关闭核心 DNS 时 53 端口仍被重定向到无人监听的 1053，全机 DNS 失效 | 按编译后 profile 的 `dns.enable` 推导，关闭时 `DNSPort=-1`（不生成 nat 重定向与 853 拦截），刷新路由沿用启动时的取值 |
| 3 | fake-ip 模式下直连/例外应用解析到 `198.18.0.0/15` 后直发物理网卡，黑洞 | IPv4 mangle 链在核心/豁免 UID 放行之后、按应用例外之前，对该网段 tcp/udp 打代理标记交核心还原 |
| 4 | 默认 fake-ip-filter 缺少连通性探测域名，Wi-Fi 出现叹号 | 默认与用户自定义 fake-ip DNS 均追加 connectivitycheck/gstatic/msftconnecttest 等 |
| 5 | `handleStop/handleReload/handleRecover` 未持有 `lifecycleMu`，与 start/refresh 并发 | 加锁 |
| 6 | 路由会话启动成功后异常退出，核心变孤儿进程 | 失败时停止核心 |
| 7 | 首次拉取远程 provider 时 8s 等待过短 | 提升到 25s |

测试：`daemon` 下 `go test ./...` 通过；新增 `TestFakeIPTrafficAlwaysReachesCore`、`TestDNSEnabledInProfile`。`core/` 由 Soong 联编（依赖 mihomo），尚未单独编译验证。

未做 / 已知限制：
- IPv6 的 53 端口不重定向（nat66 不可用），未加拒绝规则，避免纯 IPv6 网络 DNS 失效。
- 与 VoltageOS 防火墙（`POLICY_REJECT_ALL`）的 UI 融合、`noVPN()` 误判排查属于新功能/需真机日志，另行立项。
- 尚未真机验证。
