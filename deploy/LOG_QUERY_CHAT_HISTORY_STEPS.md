# 日志查询页接入 easy-chat 历史消息部署步骤

## 当前日志访问权限

访客可查询音乐接口、搜索词、歌曲和用户 ID、来源站点、Socket 连接和聊天历史。请先确认这些内容适合公开。访客查询会在匹配、计数和分页前移除来源 IP。管理员可以查看和筛选完整 IP。来源站点和客户端由请求头推断，无法证实调用者身份。

在服务器上备份当前 Compose 配置和环境文件，保留权限。只在服务端的 `.env` 中设置 `LOG_ADMIN_TOKEN`，用独立且难猜的可打印 ASCII 字符串。令牌不要求固定长度或十六进制。只在 `linux-server` 的 `environment` 下添加这一项，保留其他环境变量。

```yaml
      LOG_ADMIN_TOKEN: ${LOG_ADMIN_TOKEN:-}
```

先用 `sudo docker compose config --quiet` 检查配置，再更新查询服务。清空令牌后重新创建查询容器即可关闭 IP 查看权限，访客查询继续正常工作。不要把令牌放进网址、前端环境变量或构建参数。

1. 先上线 linux-server。匿名 GET 和 POST 请求应返回 `data.ipVisible=false`，错误的 Authorization 请求头应返回 401，未配置令牌时带认证的请求返回 503。
2. 更新 siye-world。页面使用 POST JSON 发送筛选条件。在 HTTPS 日志页点击「查看来源 IP」，输入令牌后，页面通过 `Authorization: Bearer <token>` 验证。确认 `data.ipVisible=true`，退出后重新验证访客结果。
3. 最后分别更新 music-api、easy-chat。进行搜索和聊天连接，核对两种视图。新日志中 `via=edge` 采用受信任的网关设置的地址，`peer` 表示直连地址，`legacy` 表示旧版未经验证的转发来源。历史缺失字段无法补齐。
4. 如需回滚，保留支持访问控制的日志查询版本。旧查询版本可能将磁盘里的完整 IP 公开。优先只回滚写入端，必要时先在入口关闭日志查询再回退查询端。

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
scp "E:\本地项目\java-project\linux-server\target\linux-server-0.0.1-SNAPSHOT.jar" ubuntu@203.0.113.10:/tmp/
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

- `http://203.0.113.10:8081/api/logs/query`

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
