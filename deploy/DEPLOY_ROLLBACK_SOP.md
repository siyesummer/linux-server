# Linux 服务器部署与回滚 SOP

本文中的 `203.0.113.10` 是 RFC 5737 文档专用地址，用于代称腾讯云服务器，不是真实公网 IP。

## 一、目标

这份 SOP 用来规范：

- 发布 `linux-server`
- 发布 `easy-chat`
- 服务异常时快速回滚

核心原则：

- 先备份，再替换
- 先冒烟，再重启
- 先验证，再结束

## 二、linux-server 发布 SOP

### 0. 数据库字段迁移

涉及聊天 IP 识别时，先执行一次数据库迁移，再替换 JAR：

```powershell
scp "E:\本地项目\java-project\linux-server\deploy\mysql-chat-client-ip-migration.sql" ubuntu@203.0.113.10:/tmp/
```

```bash
sudo mysql siye_chat < /tmp/mysql-chat-client-ip-migration.sql
sudo mysql -e "USE siye_chat; SHOW COLUMNS FROM chat_message LIKE 'client_ip';"
```

只有字段确认存在后，才继续下面的 JAR 发布步骤。

### 1. 上传新 jar

本地：

```powershell
scp "E:\本地项目\java-project\linux-server\target\linux-server-0.0.1-SNAPSHOT.jar" ubuntu@203.0.113.10:/tmp/
```

### 2. 备份旧 jar

服务器：

```bash
cp /opt/linux-server/linux-server-0.0.1-SNAPSHOT.jar /opt/linux-server/linux-server-0.0.1-SNAPSHOT.jar.bak-$(date +%Y%m%d-%H%M%S) 2>/dev/null || true
```

### 3. 替换新 jar

```bash
mv /tmp/linux-server-0.0.1-SNAPSHOT.jar /opt/linux-server/
```

### 4. 手动冒烟

```bash
cd /opt/linux-server
timeout 20 /usr/bin/java -jar /opt/linux-server/linux-server-0.0.1-SNAPSHOT.jar
```

说明：

- 如果这里直接报错，就不要急着 `systemctl restart`
- 先修问题

### 5. 重启服务

```bash
sudo systemctl restart linux-server
sleep 3
systemctl status linux-server --no-pager
```

### 6. 查看日志

```bash
journalctl -u linux-server -n 100 --no-pager
```

### 7. 接口自测

```bash
curl "http://127.0.0.1:8081/api/logs/query?service=all&page=1&pageSize=10"
curl "http://127.0.0.1:8081/api/chat/messages?roomCode=public-room&pageSize=10"
```

## 三、linux-server 回滚 SOP

### 1. 查看可用备份

```bash
ls -lt /opt/linux-server/linux-server-0.0.1-SNAPSHOT.jar.bak*
```

### 2. 选最近一个备份回滚

示例：

```bash
cp /opt/linux-server/linux-server-0.0.1-SNAPSHOT.jar.bak-20260710-171500 /opt/linux-server/linux-server-0.0.1-SNAPSHOT.jar
```

### 3. 重启服务

```bash
sudo systemctl restart linux-server
sleep 3
systemctl status linux-server --no-pager
```

### 4. 再做接口验证

```bash
curl "http://127.0.0.1:8081/api/logs/query?service=all&page=1&pageSize=10"
```

## 四、easy-chat 发布 SOP

### 1. 上传文件

本地：

```powershell
scp "E:\本地项目\java-project\linux-server\deploy\easy-chat-server.js" ubuntu@203.0.113.10:/tmp/
scp "E:\本地项目\java-project\linux-server\deploy\easy-chat.service" ubuntu@203.0.113.10:/tmp/
```

### 2. 备份旧文件

```bash
cp /opt/easy-chat/server.js /opt/easy-chat/server.js.bak-$(date +%Y%m%d-%H%M%S) 2>/dev/null || true
sudo cp /etc/systemd/system/easy-chat.service /etc/systemd/system/easy-chat.service.bak-$(date +%Y%m%d-%H%M%S) 2>/dev/null || true
```

### 3. 替换文件

```bash
mv /tmp/easy-chat-server.js /opt/easy-chat/server.js
sudo mv /tmp/easy-chat.service /etc/systemd/system/easy-chat.service

sudo chown ubuntu:ubuntu /opt/easy-chat/server.js
```

### 4. 手动语法检查

```bash
node --check /opt/easy-chat/server.js
```

### 5. 重启服务

```bash
sudo systemctl daemon-reload
sudo systemctl restart easy-chat
sleep 3
systemctl status easy-chat --no-pager
```

### 6. 健康检查

```bash
curl -s http://127.0.0.1:3030/health
tail -n 50 /var/log/siye/socket.log
tail -n 50 /var/log/siye/socket-error.log
```

## 五、easy-chat 回滚 SOP

### 1. 查看备份

```bash
ls -lt /opt/easy-chat/server.js.bak*
sudo ls -lt /etc/systemd/system/easy-chat.service.bak*
```

### 2. 回滚文件

示例：

```bash
cp /opt/easy-chat/server.js.bak-20260710-164000 /opt/easy-chat/server.js
sudo cp /etc/systemd/system/easy-chat.service.bak-20260714-180000 /etc/systemd/system/easy-chat.service
```

### 3. 重启服务

```bash
sudo systemctl daemon-reload
sudo systemctl restart easy-chat
sleep 3
systemctl status easy-chat --no-pager
```

### 4. 再做健康检查

```bash
curl -s http://127.0.0.1:3030/health
```

## 六、服务异常时的统一排查顺序

### 1. 先看状态

```bash
systemctl status linux-server --no-pager
systemctl status easy-chat --no-pager
```

### 2. 再看日志

```bash
journalctl -u linux-server -n 120 --no-pager
journalctl -u easy-chat -n 120 --no-pager
```

### 3. 必要时手动启动冒烟

```bash
cd /opt/linux-server
timeout 20 /usr/bin/java -jar /opt/linux-server/linux-server-0.0.1-SNAPSHOT.jar
```

```bash
node --check /opt/easy-chat/server.js
```

### 4. 判断是代码问题还是配置问题

常见情况：

- SQL 初始化失败：数据库脚本问题
- Bean 注入失败：Spring 配置或构造器问题
- 端口占用：已有进程未释放
- 跨域或接口异常：服务已启动但接口行为不对

## 七、正式发布建议

如果后面真的进入正式线上环境，建议再补：

- 独立测试环境
- 灰度发布
- 服务监控与告警
- Nginx 健康探测
- 自动化回滚脚本

当前这台学习服务器，至少先严格执行这份 SOP，避免再出现“服务重启后才发现启动不起来”的情况。
