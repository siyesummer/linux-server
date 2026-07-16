# easy-chat 聊天消息 MySQL 持久化部署步骤

## 一、目标

这次要实现的完整链路：

1. 页面进入聊天室时，默认加载最新 10 条消息。
2. 聊天框加载完成后，自动滚动到底部。
3. 用户向上滚到顶部时，如果还有历史消息，则继续加载更早消息。
4. 没有更多消息时，顶部显示“没有更多信息了”。
5. `easy-chat` Socket Server 只负责连接和实时广播消息。
6. 前端根据组件配置决定是否直接调用 `linux-server` 保存消息。
7. `linux-server` 使用 `MySQL` 持久化聊天消息，并提供保存和历史查询接口。

## 二、涉及项目和服务器目录

本地项目：

- 前端和 socket：`E:\本地项目\siyeWorld`
- Java 后端：`E:\本地项目\java-project\linux-server`

服务器目录：

- `easy-chat`：`/opt/easy-chat`
- `linux-server`：`/opt/linux-server`

## 三、数据库设计

数据库名：

- `siye_chat`

表名：

- `chat_message`

主要字段：

- `id`：自增主键，用于历史消息游标分页。
- `room_code`：聊天室编码，当前默认 `public-room`。
- `message_id`：前端消息唯一 ID，用于去重。
- `sender_id`：发送人 ID。
- `client_ip`：后端从请求连接中解析出的客户端 IP，用于辅助判断同一发送者；不接受前端请求体传入的 IP。
- `user_name`：发送人昵称。
- `content`：消息正文。
- `send_time`：消息发送时间字符串，中国本地时间。
- `type`：消息类型，当前默认 `USER`。
- `created_at`：服务端落库时间。

建库建表 SQL 已放在：

- `deploy/mysql-chat-storage.sql`
- 已有数据库升级脚本：`deploy/mysql-chat-client-ip-migration.sql`

## 四、linux-server 对外接口

### 1. 保存消息

```http
POST /api/chat/messages
```

请求体示例：

```json
{
  "roomCode": "public-room",
  "messageId": "a9d4668b-b6b8-4df9-a620-3a3eae7b4b6b",
  "senderId": "user-001",
  "userName": "夏天",
  "content": "大家好",
  "sendTime": "2026-07-10 15:40:00",
  "type": "USER"
}
```

### 2. 查询历史消息

```http
GET /api/chat/messages?roomCode=public-room&pageSize=10
GET /api/chat/messages?roomCode=public-room&pageSize=10&beforeId=123
```

说明：

- 首次不传 `beforeId`，返回最新 10 条。
- 继续向上翻历史时，传上一次返回的 `nextBeforeId`。
- 返回结果已经按时间正序排列，前端可直接渲染。

## 五、后端代码准备

### 1. linux-server

本地执行：

```powershell
cd E:\本地项目\java-project\linux-server
mvn test
mvn package -DskipTests
```

这里先进入 `linux-server` 项目目录，Maven 才能读取当前目录下的 `pom.xml`，知道要测试和打包哪个项目。

打包产物：

- `target/linux-server-0.0.1-SNAPSHOT.jar`

### 2. easy-chat

服务端替换文件建议使用：

- `deploy/easy-chat-server.js`
- `deploy/easy-chat.service`

这个版本的 Socket Server 不再调用 `linux-server`，因此 `easy-chat.service` 也不再配置 `CHAT_HISTORY_API_BASE_URL`。

## 六、服务器安装 MySQL

### 第 1 步：安装

```bash
sudo apt update
sudo apt install -y mysql-server
```

### 第 2 步：确认 MySQL 状态

```bash
sudo systemctl status mysql --no-pager
```

### 第 3 步：进入 MySQL

```bash
sudo mysql
```

### 第 4 步：执行建库建表 SQL

先把本地 SQL 上传到服务器：

```powershell
scp "E:\本地项目\java-project\linux-server\deploy\mysql-chat-storage.sql" ubuntu@106.52.222.106:/tmp/
```

服务器执行：

```bash
sudo mysql < /tmp/mysql-chat-storage.sql
```

注意：

- 把 SQL 里的 `REPLACE_WITH_REAL_PASSWORD` 换成你自己的真实密码后再上传执行。
- 这里建议数据库账号就用 `siye_chat`，后续服务配置更清晰。

### 第 5 步：验证数据库和表

```bash
sudo mysql -e "SHOW DATABASES LIKE 'siye_chat';"
sudo mysql -e "USE siye_chat; SHOW TABLES;"
sudo mysql -e "USE siye_chat; DESC chat_message;"
```

## 七、部署 linux-server

### 部署前先执行已有表迁移

如果 `siye_chat.chat_message` 已经存在，`CREATE TABLE IF NOT EXISTS` 不会自动增加新字段，必须先上传并执行：

```powershell
scp "E:\本地项目\java-project\linux-server\deploy\mysql-chat-client-ip-migration.sql" ubuntu@106.52.222.106:/tmp/
```

服务器执行：

```bash
sudo mysql siye_chat < /tmp/mysql-chat-client-ip-migration.sql
sudo mysql -e "USE siye_chat; SHOW COLUMNS FROM chat_message LIKE 'client_ip'; SHOW INDEX FROM chat_message WHERE Key_name = 'idx_chat_message_client_ip';"
```

旧消息的 `client_ip` 会保持 `NULL`，不会伪造历史 IP；新消息从迁移完成后开始记录。

### 第 1 步：上传 jar 和 service 文件

```powershell
scp "E:\本地项目\java-project\linux-server\target\linux-server-0.0.1-SNAPSHOT.jar" ubuntu@106.52.222.106:/tmp/
scp "E:\本地项目\java-project\linux-server\deploy\linux-server.service" ubuntu@106.52.222.106:/tmp/
scp "E:\本地项目\java-project\linux-server\deploy\linux-server.env.example" ubuntu@106.52.222.106:/tmp/
```

### 第 2 步：替换文件

```bash
sudo mkdir -p /opt/linux-server
sudo chown -R ubuntu:ubuntu /opt/linux-server

cp /opt/linux-server/linux-server-0.0.1-SNAPSHOT.jar /opt/linux-server/linux-server-0.0.1-SNAPSHOT.jar.bak 2>/dev/null || true
mv /tmp/linux-server-0.0.1-SNAPSHOT.jar /opt/linux-server/
mv /tmp/linux-server.env.example /opt/linux-server/
sudo mv /tmp/linux-server.service /etc/systemd/system/linux-server.service
```

### 第 3 步：建立独立环境文件

打开：

- `/etc/linux-server/linux-server.env`

仓库的 `deploy/linux-server.env.example` 只保存占位值。在服务器创建只允许 root 读取的真实配置：

```bash
sudo mkdir -p /etc/linux-server
sudo cp /opt/linux-server/linux-server.env.example /etc/linux-server/linux-server.env
sudo chmod 600 /etc/linux-server/linux-server.env
sudo nano /etc/linux-server/linux-server.env
```

确认这几行和实际数据库账号密码一致：

```ini
SPRING_DATASOURCE_URL=jdbc:mysql://127.0.0.1:3306/siye_chat?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true
SPRING_DATASOURCE_USERNAME=siye_chat
SPRING_DATASOURCE_PASSWORD=你的真实密码
```

### 第 4 步：重载并启动

```bash
sudo systemctl daemon-reload
sudo systemctl enable linux-server
sudo systemctl restart linux-server
sleep 3
systemctl status linux-server --no-pager
```

### 第 5 步：查看启动日志

```bash
journalctl -u linux-server -n 100 --no-pager
```

## 八、部署 easy-chat

### 第 1 步：上传文件

```powershell
scp "E:\本地项目\java-project\linux-server\deploy\easy-chat-server.js" ubuntu@106.52.222.106:/tmp/
scp "E:\本地项目\java-project\linux-server\deploy\easy-chat.service" ubuntu@106.52.222.106:/tmp/
```

### 第 2 步：替换文件

```bash
cp /opt/easy-chat/server.js /opt/easy-chat/server.js.bak-before-frontend-storage 2>/dev/null || true
sudo cp /etc/systemd/system/easy-chat.service /etc/systemd/system/easy-chat.service.bak-before-frontend-storage 2>/dev/null || true
mv /tmp/easy-chat-server.js /opt/easy-chat/server.js
sudo mv /tmp/easy-chat.service /etc/systemd/system/easy-chat.service
sudo chown ubuntu:ubuntu /opt/easy-chat/server.js
```

### 第 3 步：先做语法和配置检查

```bash
node --check /opt/easy-chat/server.js
sudo systemd-analyze verify /etc/systemd/system/easy-chat.service
grep -n "CHAT_HISTORY_API_BASE_URL\|persistChatMessage" /opt/easy-chat/server.js /etc/systemd/system/easy-chat.service || true
```

最后一条命令应当没有输出，表示 Socket Server 和 systemd 服务都已经移除持久化依赖。

### 第 4 步：重载并启动

```bash
sudo systemctl daemon-reload
sudo systemctl restart easy-chat
sleep 3
systemctl status easy-chat --no-pager
```

## 九、接口和数据自测

### 1. 手动写入一条消息

```bash
curl -X POST "http://127.0.0.1:8081/api/chat/messages" \
  -H "Content-Type: application/json" \
  -d '{
    "roomCode":"public-room",
    "messageId":"manual-test-001",
    "senderId":"tester",
    "userName":"测试用户",
    "content":"这是一条手动测试消息",
    "sendTime":"2026-07-10 15:50:00",
    "type":"USER"
  }'
```

### 2. 查询最新 10 条

```bash
curl "http://127.0.0.1:8081/api/chat/messages?roomCode=public-room&pageSize=10"
```

### 3. 直接查 MySQL 数据

```bash
sudo mysql -e "USE siye_chat; SELECT id, room_code, user_name, content, send_time FROM chat_message ORDER BY id DESC LIMIT 10;"
```

### 4. 查看 socket 日志

```bash
tail -n 50 /var/log/siye/socket.log
tail -n 50 /var/log/siye/socket-error.log
```

## 十、前端联调检查点

打开本地 `siyeWorld` 页面后，重点检查：

1. 进入聊天室就默认看到最新 10 条。
2. 聊天框首次加载后自动滚动到底部。
3. 向上滚到顶部时继续加载历史。
4. 没有更多时，顶部显示“没有更多信息了”。
5. 新消息发送后实时出现。
6. 刷新页面后还能读到刚才的消息，说明消息已经落到 MySQL。
7. 浏览器 Network 中，同一条消息应同时出现 Socket `clientMsg` 事件和 `POST /api/chat/messages` 请求。
8. 临时将组件改为 `<EasyChat :persist-messages="false" />` 后，实时聊天仍正常，但浏览器不再发起保存请求，数据库也不新增消息。

前端使用 `packages/easy-chat/config/index.js` 中的 `CHAT_HISTORY_API_BASE_URL` 访问 Java 服务。测试阶段要确保该地址与当前使用的 `linux-server` 端口一致，例如 Docker 第二套演练为 `http://106.52.222.106:8084`，systemd 主链路为 `http://106.52.222.106:8081`。

## 十一、后续扩展建议

这套方案已经比较接近常见企业后端分层思路，后面可以继续往这些方向练：

- 把聊天室从单房间扩展到多房间 `roomCode`
- 增加撤回、删除、禁言、敏感词
- 增加登录用户体系
- 引入 MyBatis / JPA
- 引入 Redis 做在线状态和热点缓存
- 对保存失败增加用户提示、有限次数重试或本地待发送队列
