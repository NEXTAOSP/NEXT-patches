# NEXTAOSP Daily Q&A 部署配置（复用 Caddy 443）

## Caddy 片段（加入 `/etc/caddy/Caddyfile` 对应 `https://` 站点块）

```caddy
redir /dailyqa /dailyqa/ 308
handle_path /dailyqa/* {
    reverse_proxy 127.0.0.1:18444 {
        header_up Host {host}
        header_up X-Forwarded-Proto {scheme}
        header_up X-Forwarded-Host {host}
        header_up X-Forwarded-For {remote_addr}
    }
}
```

## systemd 服务（`/etc/systemd/system/nextaosp-dailyqa.service`）

管理口令通过权限为 `0600` 的独立文件传入，避免明文出现在进程命令行或仓库中：

```ini
[Unit]
Description=NEXTAOSP Daily Q&A Server
After=network-online.target

[Service]
Type=simple
ExecStart=/usr/local/bin/nextaosp-dailyqa -bind 127.0.0.1:18444 -data /var/lib/nextaosp-dailyqa/data.json -admin-token-file /var/lib/nextaosp-dailyqa/admin_token
Restart=on-failure
RestartSec=3

[Install]
WantedBy=multi-user.target
```

健康检查：`https://103.11.76.29/dailyqa/healthz`  
管理后台：`https://103.11.76.29/dailyqa/admin/`
