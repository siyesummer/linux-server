# Linux 服务端落地步骤

本文中的 `203.0.113.10` 是 RFC 5737 文档专用地址，用于代称腾讯云服务器，不是真实公网 IP。

当前登录用户：
- `ubuntu`

当前已存在服务：
- `music-api.service`
- `easy-chat.service`
- `linux-server.service`

当前服务器目录：
- `music-api` -> `/opt/music-api/NeteaseCloudMusicApi-4.13.8`
- `easy-chat` -> `/opt/easy-chat`
- `linux-server` -> `/opt/linux-server`

当前 `deploy/` 目录建议保留这些可直接上传替换的文件：
- `music-api-app.js`
- `easy-chat-server.js`
- `linux-server.service`
- `linux-server-0.0.1-SNAPSHOT.jar`（可选，也可以直接从 `target/` 上传）

## 目标

让下面四个日志文件稳定生成，并由 `linux-server` 提供查询接口：
- `/var/log/siye/music-api.log`
- `/var/log/siye/music-api-error.log`
- `/var/log/siye/socket.log`
- `/var/log/siye/socket-error.log`

## 第一步：创建日志目录

```bash
sudo mkdir -p /var/log/siye
sudo chown -R ubuntu:ubuntu /var/log/siye
sudo chmod 755 /var/log/siye
```

## 第二步：配置 systemd 输出日志

### music-api

`/etc/systemd/system/music-api.service`

```ini
[Unit]
Description=music-api
After=network.target

[Service]
Type=simple
User=ubuntu
WorkingDirectory=/opt/music-api/NeteaseCloudMusicApi-4.13.8
ExecStart=/home/ubuntu/.nvm/versions/node/v20.0.0/bin/node app.js
Restart=always
RestartSec=5
Environment=NODE_ENV=production
StandardOutput=append:/var/log/siye/music-api.log
StandardError=append:/var/log/siye/music-api-error.log

[Install]
WantedBy=multi-user.target
```

### easy-chat

`/etc/systemd/system/easy-chat.service`

```ini
[Unit]
Description=easy-chat socket service
After=network.target

[Service]
Type=simple
User=ubuntu
WorkingDirectory=/opt/easy-chat
ExecStart=/home/ubuntu/.nvm/versions/node/v20.0.0/bin/node server.js
Restart=always
RestartSec=5
Environment=NODE_ENV=production
StandardOutput=append:/var/log/siye/socket.log
StandardError=append:/var/log/siye/socket-error.log

[Install]
WantedBy=multi-user.target
```

## 第三步：如需升级日志格式，替换 Node 入口文件

### music-api

先把本地 `deploy/music-api-app.js` 上传到服务器 `/tmp/music-api-app.js`，然后执行：

```bash
cp /opt/music-api/NeteaseCloudMusicApi-4.13.8/app.js /opt/music-api/NeteaseCloudMusicApi-4.13.8/app.js.bak-20260709
mv /tmp/music-api-app.js /opt/music-api/NeteaseCloudMusicApi-4.13.8/app.js
chown ubuntu:ubuntu /opt/music-api/NeteaseCloudMusicApi-4.13.8/app.js
```

### easy-chat

先把本地 `deploy/easy-chat-server.js` 上传到服务器 `/tmp/easy-chat-server.js`，然后执行：

```bash
cp /opt/easy-chat/server.js /opt/easy-chat/server.js.bak-20260709
mv /tmp/easy-chat-server.js /opt/easy-chat/server.js
chown ubuntu:ubuntu /opt/easy-chat/server.js
```

## 第四步：重载并重启服务

```bash
sudo systemctl daemon-reload
sudo systemctl restart music-api
sudo systemctl restart easy-chat
sudo systemctl status music-api --no-pager
sudo systemctl status easy-chat --no-pager
```

## 第五步：确认日志已经落盘

```bash
ls -l /var/log/siye
tail -n 20 /var/log/siye/music-api.log
tail -n 20 /var/log/siye/socket.log
```

## 第六步：部署 linux-server

先准备目录：

```bash
sudo mkdir -p /opt/linux-server
sudo chown -R ubuntu:ubuntu /opt/linux-server
```

### 1. 上传 jar

本地可上传以下任一文件：
- `target/linux-server-0.0.1-SNAPSHOT.jar`
- `deploy/linux-server-0.0.1-SNAPSHOT.jar`

建议上传到服务器临时目录：
- `/tmp/linux-server-0.0.1-SNAPSHOT.jar`

然后执行：

```bash
cp /opt/linux-server/linux-server-0.0.1-SNAPSHOT.jar /opt/linux-server/linux-server-0.0.1-SNAPSHOT.jar.bak 2>/dev/null || true
mv /tmp/linux-server-0.0.1-SNAPSHOT.jar /opt/linux-server/
```

### 2. 上传并安装 service 文件

先把本地 `deploy/linux-server.service` 上传到服务器 `/tmp/linux-server.service`，然后执行：

```bash
sudo mv /tmp/linux-server.service /etc/systemd/system/linux-server.service
sudo systemctl daemon-reload
sudo systemctl enable linux-server
sudo systemctl restart linux-server
sudo systemctl status linux-server --no-pager
```

## 第七步：未来域名恢复后，新增独立 Nginx 配置文件

当前服务器已有站点配置：
- `/etc/nginx/sites-available/draw.siyefun.top`
- `/etc/nginx/sites-available/music.siyefun.top`
- `/etc/nginx/sites-available/music-api.siyefun.top`
- `/etc/nginx/sites-available/socket.siyefun.top`

日志查询接口后续不要直接塞进现有 `music.siyefun.top` 配置里，建议新建一个独立站点配置文件，单独代理到 `linux-server` 的 `8081` 端口。

例如后续如果确定日志域名为 `logs.siyefun.top`，可以新建：
- `/etc/nginx/sites-available/logs.siyefun.top`

示例配置：

```nginx
server {
    listen 80;
    server_name logs.siyefun.top;

    location / {
        proxy_pass http://127.0.0.1:8081;
        proxy_http_version 1.1;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }
}
```

启用方式：

```bash
sudo ln -s /etc/nginx/sites-available/logs.siyefun.top /etc/nginx/sites-enabled/logs.siyefun.top
sudo nginx -t
sudo systemctl reload nginx
```

如果最终使用的不是 `logs.siyefun.top`，把文件名和 `server_name` 一起替换成实际域名即可。

## 第八步：接口自测

本机自测：

```bash
curl "http://127.0.0.1:8081/api/logs/query?service=music-api&page=1&pageSize=10"
curl "http://127.0.0.1:8081/api/logs/query?service=socket&page=1&pageSize=10"
curl "http://127.0.0.1:8081/api/logs/query?service=all&page=1&pageSize=10"
```

公网直连自测：

```bash
curl "http://203.0.113.10:8081/api/logs/query?service=all&page=1&pageSize=10"
```
