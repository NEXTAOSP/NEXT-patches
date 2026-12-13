# AuroraZT 自动恢复、官方维护与在线 OTA / 官网

日期：2026-12-13
状态：服务端已部署；OTA 已构建并上传；静态门禁通过；真机验收未执行

## 1. AuroraZT 清除数据后自动恢复

问题：清除应用数据后 Android Keystore 生成新的设备密钥；`lookup` 发现
`device_public_key` 与注册时不同，返回 `reauth_required`，用户必须重新登录。

改动（服务端）：

- `vendor/auroraos/zt-account/server/server_ops.go` `opLookup`
- 硬件标识（IMEI/serial tag）仍匹配、但公钥变化时，调用
  `store.RebindDevice(account, device, newKey)`，把已保存的 ZeroTier 配置重新
  封装到新公钥并返回 `registered`，不再要求登录。
- 旧的 `reauth_required` 分支保留在客户端作为旧服务端兼容，但新服务端不会返回它。

安全说明：这等于把“设备身份”绑定从密钥改为 IMEI/serial tag。能伪造这两个标识的
客户端可以触发重绑；这是本次用户明确要求的取舍。

部署：`/opt/aurorazt/aurora-zt-account` 已替换，`aurorazt.service` 已重启，
`/api/v1/health` 返回 `{"ok":true,"protocol":1}`。

## 2. 后台联网恢复（省电）

`vendor/auroraos/zt-account/app/`：

- `AutoJoin.run()` 返回 `ONLINE / UNREGISTERED / RETRY / DISABLED / NO_PAIRING`
- `JoinScheduler` 改为 JobScheduler 一次性任务：
  - 失败/无法连接：**2 分钟**后重试
  - 收到服务器任何响应（registered 或 unregistered）：**3 小时**后再试
  - 无配对/开关关闭：取消任务
- `AutoJoinJobService` 不再依赖 JobScheduler 的指数 backoff；按结果显式安排下一次
- `setPersisted(true)` + `NETWORK_TYPE_ANY` 保证重启后仍存在，且由系统批量调度，
  无常驻通知、无 wake lock
- 欢迎页新增“Aurora 互联”卡片：说明 2 分钟/3 小时策略，开关控制整个后台恢复服务
- `BootReceiver` 开机立即安排一次

## 3. 官方维护与 OTA

- `devices/nubia/cerro/aurora_branding.mk`：`ro.aurora.build.status=官方`，
  `VOLTAGE_BUILD_TYPE ?= OFFICIAL`
- `source/device/nubia/cerro/aurora_cerro.mk`：同步属性
- Updater：
  `source/packages/apps/Updater/app/src/main/res/values/strings.xml`
  `updater_server_url = https://103.11.76.29/AuroraAOSP/ota/{device}.json`
- 服务端 OTA JSON：`/var/www/AuroraAOSP/ota/cerro.json`
- 当前 OTA：4,913,942,485 B，sha256
  `c1e19efa86dba328824f7d1008287c730819b79480251348a101842c8fcd55b1`
- 下载：`http://103.11.76.29/AuroraAOSP/ota/aurora_cerro-ota.zip`

## 4. 官网

- 本地源：`vendor/auroraos/website/index.html`、`style.css`
- 线上：`https://103.11.76.29/AuroraAOSP/`（Caddy 443，自签 IP 证书）
- 极简风格：无边框卡片、文字链接、非线性 `cubic-bezier(.16,1,.3,1)` 动画、
  `prefers-reduced-motion` 降级；预览图位置先留占位，等用户提供截图
- ZeroTier 信息保存入口：`https://103.11.76.29/aurorazt/`
- Caddy 片段：`vendor/auroraos/website/Caddyfile.snippet`
- `/AuroraAOSP/ota/` 由同一 Caddy 站点静态提供

## 5. 验证

- `curl -k https://103.11.76.29/AuroraAOSP/` → 200
- `curl -k https://103.11.76.29/aurorazt/api/v1/health` → `{"ok":true,"protocol":1}`
- `AuroraZTAccount` 模块编译通过
- OTA 构建成功（14m19s），env-hide v2 静态门禁全部 PASS
- 待：Updater 真机检查、清除数据后自动重绑真机验证、JobScheduler
  2 分钟/3 小时真机日志、iOS/桌面端首页验收
