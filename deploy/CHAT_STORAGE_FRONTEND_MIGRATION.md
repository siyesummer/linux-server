# easy-chat 持久化职责迁移发布步骤

## 一、变更目标

旧链路：

```text
前端 -> Socket Server -> linux-server -> MySQL
```

新链路分成两条：

```text
前端 -> Socket Server -> 其他在线客户端
前端 -> linux-server -> MySQL
```

Socket Server 只负责实时连接和广播，不再知道 `linux-server` 的地址。前端组件通过 `persistMessages` 决定是否保存，默认值为 `true`。

## 二、为什么必须按顺序发布

迁移需要同时兼容旧 Socket Server 和新前端。推荐顺序：

1. 先发布幂等增强后的 `linux-server`。
2. 再发布新增直接保存逻辑的前端，此时旧 Socket Server 暂时保留保存逻辑。
3. 确认新前端保存成功后，最后发布移除保存逻辑的 Socket Server。

第一步先发布的原因：迁移窗口内，旧 Socket Server 和新前端可能会用同一个 `messageId` 重复提交。数据库的 `(room_code, message_id)` 唯一键配合 Java 的 `DuplicateKeyException` 处理，可以保证最终只保存一条。

第 2 步会短暂双写，但不会丢消息，也不会产生重复数据。不能在新前端验证成功前执行第 3 步，否则旧前端发送的消息只会实时广播，不会入库。

## 三、本地发布前验证

### 1. Java 测试和打包

在 PowerShell 执行：

```powershell
cd E:\本地项目\java-project\linux-server
mvn test
mvn package -DskipTests
```

`mvn test` 会执行包含并发重复保存场景的单元测试；`mvn package -DskipTests` 在测试已通过后生成待部署 JAR。

### 2. Node 语法检查

```powershell
node --check "E:\本地项目\siyeWorld\packages\easy-chat\server.js"
node --check "E:\本地项目\java-project\linux-server\deploy\easy-chat-server.js"
```

### 3. 前端构建

```powershell
cd E:\本地项目\siyeWorld
yarn lint
yarn build
```

只有上述命令全部通过后才进入服务器替换步骤。

## 四、一次上传发布文件

在本地 PowerShell 执行：

```powershell
scp `
  "E:\本地项目\java-project\linux-server\target\linux-server-0.0.1-SNAPSHOT.jar" `
  "E:\本地项目\java-project\linux-server\deploy\easy-chat-server.js" `
  "E:\本地项目\java-project\linux-server\deploy\easy-chat.service" `
  ubuntu@106.52.222.106:/tmp/
```

PowerShell 使用反引号续行；如果在传统 `cmd.exe` 中执行，应写成一行，不能使用反引号。

前端 `dist` 应按现有 `siyeWorld` 发布流程单独上传。先验证 Java 服务，再发布前端，最后才替换 Socket Server。

## 五、先发布 linux-server

### 1. 备份与替换

```bash
cp /opt/linux-server/linux-server-0.0.1-SNAPSHOT.jar \
  /opt/linux-server/linux-server-0.0.1-SNAPSHOT.jar.bak-frontend-storage-$(date +%Y%m%d-%H%M%S)
mv /tmp/linux-server-0.0.1-SNAPSHOT.jar /opt/linux-server/
```

### 2. 重启和验证

```bash
sudo systemctl restart linux-server
sleep 5
systemctl is-active linux-server
journalctl -u linux-server -n 100 --no-pager
curl "http://127.0.0.1:8081/api/chat/messages?roomCode=public-room&pageSize=10"
```

只有 `is-active` 返回 `active` 且接口返回 `code: 0`，才进入下一步。失败时立即按 `DEPLOY_ROLLBACK_SOP.md` 回滚 JAR。

## 六、再发布前端

发布前确认 `packages/easy-chat/config/index.js` 的 `CHAT_HISTORY_API_BASE_URL` 指向本次要使用的 Java 服务。当前 Docker 第二套演练端口为 `8084`，systemd 主链路端口为 `8081`，不能混用。

替换前端 `dist` 后，在浏览器执行以下验证：

1. 默认 `<EasyChat />`：发送一条带唯一内容的消息，Socket 实时显示，Network 中 `POST /api/chat/messages` 返回成功，刷新后仍能读到该消息。
2. 查询 MySQL，确认相同 `message_id` 只有一条。此时旧 Socket Server 和新前端都可能提交，但后端应幂等去重。
3. 暂时不要在正式站点设置 `persistMessages=false`，该模式留到演练环境验证。

数据库核对：

```bash
sudo mysql -e "USE siye_chat; SELECT message_id, COUNT(*) AS count FROM chat_message GROUP BY message_id HAVING count > 1;"
sudo mysql -e "USE siye_chat; SELECT id, room_code, message_id, user_name, content, send_time FROM chat_message ORDER BY id DESC LIMIT 10;"
```

第一条 SQL 预期没有结果。前端保存请求成功且数据库无重复后，才执行下一步。

## 七、最后发布 easy-chat

### 1. 备份、检查和替换

```bash
cp /opt/easy-chat/server.js /opt/easy-chat/server.js.bak-frontend-storage-$(date +%Y%m%d-%H%M%S)
sudo cp /etc/systemd/system/easy-chat.service \
  /etc/systemd/system/easy-chat.service.bak-frontend-storage-$(date +%Y%m%d-%H%M%S)
mv /tmp/easy-chat-server.js /opt/easy-chat/server.js
sudo mv /tmp/easy-chat.service /etc/systemd/system/easy-chat.service
sudo chown ubuntu:ubuntu /opt/easy-chat/server.js
node --check /opt/easy-chat/server.js
sudo systemd-analyze verify /etc/systemd/system/easy-chat.service
```

### 2. 重启和验证

```bash
sudo systemctl daemon-reload
sudo systemctl restart easy-chat
sleep 3
systemctl is-active easy-chat
curl -s http://127.0.0.1:3030/health
tail -n 50 /var/log/siye/socket-error.log
```

再确认旧依赖已删除：

```bash
grep -n "CHAT_HISTORY_API_BASE_URL\|persistChatMessage" \
  /opt/easy-chat/server.js /etc/systemd/system/easy-chat.service || true
```

预期没有输出。

在演练环境把组件改成 `<EasyChat :persist-messages="false" />` 后发送消息：实时显示应正常，但 Network 中没有保存请求，MySQL 也不新增该消息。

## 八、解耦验证

在可控的演练环境中短暂停止 `linux-server`：

```bash
sudo systemctl stop linux-server
```

此时预期：

- Socket 实时连接和广播仍正常。
- 前端保存请求和历史查询失败。
- 前端触发 `message-persist-error`，但不会阻断 Socket 发送。

验证后立即恢复：

```bash
sudo systemctl start linux-server
systemctl is-active linux-server
```

不要在有真实用户使用时执行停服演练。

## 九、回滚原则

如果新前端有问题，回滚顺序与发布顺序同样重要：

- 如果已经发布了只广播的新 Socket Server，先回滚 Socket Server 及旧 `easy-chat.service`，确认它恢复保存能力，再回滚到旧前端。
- 如果尚未执行第 3 步，旧 Socket Server 仍在保存，可以直接回滚前端。
- `linux-server` 的幂等增强可以保留，它兼容新旧两种调用方。
- 回滚 Socket Server 后，要恢复旧 `easy-chat.service` 中的 `CHAT_HISTORY_API_BASE_URL`，执行 `daemon-reload` 并验证服务。

回滚时仍按“先恢复能保存消息的调用方，再恢复旧前端”的顺序，避免产生不入库窗口。

## 十、按 IP 辅助识别发送者

聊天消息现在还会保存后端解析出的 `client_ip`。历史查询接口不会把 IP 返回给前端，只返回 `isSelf`：当前请求 IP 与消息 IP 相同时，`isSelf` 为 `true`，前端会将消息显示在右侧。

这意味着：即使浏览器清理 `senderId` 并生成了新的发送人 ID，只要请求仍来自同一个 IP，历史消息仍会被判断为同一发送者。

发布顺序：

1. 先执行 `mysql-chat-client-ip-migration.sql`，增加 `client_ip` 字段和索引。
2. 再发布新的 `linux-server` JAR。
3. 最后发布前端。

验证字段：

```bash
sudo mysql -e "USE siye_chat; SELECT id, sender_id, client_ip, user_name, content FROM chat_message ORDER BY id DESC LIMIT 10;"
```

安全注意：公网客户端不能通过请求体伪造 IP；只有来自本机或内网反向代理的请求才会读取 `X-Forwarded-For`。同一家庭、公司或运营商 NAT 下的多个用户可能共享公网 IP，因此 IP 只能作为辅助识别，不能替代登录账号。
