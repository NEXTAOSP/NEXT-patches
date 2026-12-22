# NEXTAOSP Daily Q&A 部署配置（复用 zt-account VPS Caddy 443）

## Caddy 片段（加入 `/etc/caddy/Caddyfile` 对应站点块）

```caddy
handle_path /dailyqa/* {
    reverse_proxy 127.0.0.1:18444
}
```

## systemd 服务（`/etc/systemd/system/nextaosp-dailyqa.service`）

```ini
[Unit]
Description=NEXTAOSP Daily Q&A Server
After=network-online.target

[Service]
Type=simple
ExecStart=/usr/local/bin/nextaosp-dailyqa -bind 127.0.0.1:18444 -data /var/lib/nextaosp-dailyqa/data.json -admin-token CHANGE_ME
Restart=on-failure
RestartSec=3

[Install]
WantedBy=multi-user.target
```

管理后台：`https://103.11.76.29/dailyqa/admin/`
