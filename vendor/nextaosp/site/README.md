# NEXTAOSP 网页与 OTA 分发站点

本目录保存 `103.11.76.29/NEXTAOSP/` 线上静态站点源码与 Caddy 部署配置示例（不包含大体积 `.zip` OTA 包与 `.sha256sum`）。

## 目录结构

- `web/index.html`：首页，展示支持设备（包含代号、SoC、Android 版本、维护者 `Artist_Rong` 与维护类型 `OFFICIAL`）。
- `web/assets/style.css`：极简方形线框样式（仅线条与边框、深浅色自适应、非线性动画）。
- `web/Waffle/index.html`：一加 12（`waffle`）设备介绍页（含维护者与维护类型）。
- `web/Waffle/ota/index.html`、`web/Waffle/ota/releases.json`：一加 12 OTA 列表与更新日志。
- `web/Cerro/ota/index.html`、`web/Cerro/ota/releases.json`：努比亚 Z60 Ultra（`cerro`）OTA 列表与更新日志。
- `deploy/Caddyfile.nextaosp.example`：Caddy 2 双协议（HTTP + HTTPS）与大小写无关路径路由示例。

## 维护约定

1. **维护者与维护类型**统一写在设备卡片、设备概览与 OTA 页头，不写入版本 `changelog`。
2. **HTTP 兼容**：Android WebView 在自签名证书环境下无法打开 HTTPS 页面，因此 `/NEXTAOSP/*` 在 HTTP 与 HTTPS 两个入口下同时直出。
3. **大小写无关路由**：`nextaosp_routes` 片段通过外层 `rewrite` 先剥离 `/nextaosp` 前缀，再在内层 `route` 中按从具体到一般的正则顺序规范化子路径；覆盖首页、设备目录、`ota`、`releases.json`、`index.html` 与 `assets/style.css`（`.zip` 文件名保持原始大小写）。
4. **发布新 OTA 包**：
   - 将 `.zip` 与 `.sha256sum` 上传至 `/var/www/NEXTAOSP/<Device>/ota/`；
   - 更新对应目录下的 `releases.json`（核对 `filename`、`size`、`sha256`、`date` 与 `changelog`）；
   - 通过 `curl -sI` 确认 HTTP/HTTPS 返回 `200`，并核对远端 `sha256sum -c`。
