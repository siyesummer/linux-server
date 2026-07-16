# 日志查询页接入 easy-chat 历史消息部署步骤

## 一、目标

让现有日志查询页除了查：

- `music-api` 日志
- `socket` 日志

还可以继续查：

- `easy-chat` 已发送并落到 MySQL 的历史消息

最终效果：

1. 日志查询页服务筛选多一个 `easy-chat-history`
2. `service=all` 时，日志和聊天历史会一起参与查询
3. 支持关键字按昵称、发送者 ID、消息内容筛选

## 二、实现方式

这次没有新开接口，而是在原来的日志接口上扩展：

```http
GET /api/logs/query
```

新增一个服务类型：

- `chat-history`

后端处理逻辑：

- `music-api` / `socket`：继续从 `/var/log/siye/*.log` 读取
- `chat-history`：从 `MySQL.siYe_chat.chat_message` 表读取
- `all`：把两部分数据合并后统一分页返回

## 三、涉及代码

### 前端

- `E:\本地项目\siyeWorld\src\components\LogQuery.vue`

### Java 后端

- `E:\本地项目\java-project\linux-server\src\main\java\com\siyesummer\linuxserver\service\LogQueryService.java`
- `E:\本地项目\java-project\linux-server\src\test\java\com\siyesummer\linuxserver\service\LogQueryServiceTest.java`

## 四、本地已完成验证

已完成：

- `mvn test`
- `mvn package -DskipTests`
- `yarn build`

## 五、服务器部署步骤

### 第 1 步：重新打包 linux-server

本地执行：

```powershell
C:\Users\siyesummer\tools\apache-maven-3.9.9\bin\mvn.cmd test
C:\Users\siyesummer\tools\apache-maven-3.9.9\bin\mvn.cmd package -DskipTests
```

产物：

- `E:\本地项目\java-project\linux-server\target\linux-server-0.0.1-SNAPSHOT.jar`

### 第 2 步：上传新 jar

本地执行：

```powershell
scp "E:\本地项目\java-project\linux-server\target\linux-server-0.0.1-SNAPSHOT.jar" ubuntu@106.52.222.106:/tmp/
```

### 第 3 步：服务器替换 jar

```bash
cp /opt/linux-server/linux-server-0.0.1-SNAPSHOT.jar /opt/linux-server/linux-server-0.0.1-SNAPSHOT.jar.bak-log-query-chat 2>/dev/null || true
mv /tmp/linux-server-0.0.1-SNAPSHOT.jar /opt/linux-server/
```

### 第 4 步：重启 linux-server

```bash
sudo systemctl restart linux-server
sleep 3
systemctl status linux-server --no-pager
```

### 第 5 步：如果启动失败，查看日志

```bash
journalctl -u linux-server -n 100 --no-pager
```

## 六、接口自测

### 1. 单独查聊天历史

```bash
curl "http://127.0.0.1:8081/api/logs/query?service=chat-history&page=1&pageSize=10"
```

### 2. 按关键字查聊天历史

```bash
curl "http://127.0.0.1:8081/api/logs/query?service=chat-history&keyword=%E5%93%88%E5%93%88&page=1&pageSize=10"
```

### 3. 全部一起查

```bash
curl "http://127.0.0.1:8081/api/logs/query?service=all&page=1&pageSize=10"
```

## 七、前端联调

本地日志页现在固定请求：

- `http://106.52.222.106:8081/api/logs/query`

打开：

- `http://localhost:8080/log-query`

重点验证：

1. 服务下拉里出现 `easy-chat-history`
2. 选中它后能查出聊天历史
3. 关键字输入昵称或消息内容时能筛出结果
4. 选 `全部` 时能同时看到日志和聊天历史

## 八、返回数据说明

聊天历史在日志查询接口里会被统一转成日志结构：

- `source`：`easy-chat-history / chat_message`
- `level`：固定 `INFO`
- `timestamp`：聊天消息的 `send_time`
- `lineNo`：聊天消息表里的 `id`
- `content`：会带上昵称、senderId、roomCode 和消息正文

示例：

```json
{
  "source": "easy-chat-history / chat_message",
  "level": "INFO",
  "timestamp": "2026-07-10 16:46:57",
  "lineNo": 1,
  "content": "[chat-history] 匿名用户 (senderId: uwviZKyYRopJPIjKstU3mWB1OA4qUJjp, room: public-room) 第一条信息哈哈哈"
}
```
