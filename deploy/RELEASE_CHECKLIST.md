# linux-server / easy-chat 发布前检查清单

## 适用范围

适用于以下任一改动准备发到服务器前：

- `linux-server` Java 后端
- `easy-chat` socket 服务
- `music-api` 入口脚本
- `systemd service` 文件
- 数据库脚本

## 一、发布前必须确认

### 1. 改动范围确认

- 这次改了哪些文件
- 会影响哪个服务启动
- 会不会影响数据库结构
- 会不会影响接口返回结构
- 会不会影响现有前端联调

### 2. 本地代码检查

- 所有新增配置项都有默认值或部署说明
- 没有临时测试代码残留
- 没有只为了单元测试新增、但会影响 Spring 注入/运行时行为的代码
- 没有把测试专用构造器、调试分支、临时日志直接带进正式代码

### 3. 后端构建检查

对 `linux-server`：

```powershell
C:\Users\siyesummer\tools\apache-maven-3.9.9\bin\mvn.cmd test
C:\Users\siyesummer\tools\apache-maven-3.9.9\bin\mvn.cmd package -DskipTests
```

必须满足：

- `mvn test` 通过
- `mvn package -DskipTests` 通过
- 新 jar 成功生成

### 4. 前端构建检查

对 `siyeWorld`：

```powershell
yarn build
```

必须满足：

- 构建通过
- 没有新的编译错误

### 5. 脚本语法检查

对 Node 服务入口文件：

```powershell
node --check "E:\本地项目\siyeWorld\packages\easy-chat\server.js"
```

如果有独立 deploy 文件，也要检查：

```powershell
node --check "E:\本地项目\java-project\linux-server\deploy\easy-chat-server.js"
```

### 6. 数据库兼容性检查

涉及 SQL 变更时，必须确认：

- SQL 语法和服务器当前数据库版本兼容
- 建表/索引语句不要使用目标版本不支持的写法
- 数据初始化脚本可重复执行时要考虑幂等

尤其注意：

- `MySQL` 和 `H2 / SQLite` 语法并不完全一致
- 本地测试通过，不代表线上数据库一定能执行

### 7. 冒烟启动检查

只要改了 `linux-server`，发布前必须做一次接近真实环境的启动检查：

```powershell
java -jar target\linux-server-0.0.1-SNAPSHOT.jar
```

至少确认：

- Spring 能正常启动
- 没有 Bean 注入错误
- 没有 SQL 初始化错误
- 没有端口绑定前就直接退出

如果本机环境和服务器差异较大，也要在服务器上先手动冒烟，再 `systemctl restart`。

## 二、发布动作前必须准备

### 1. 回滚文件准备

发布前必须知道旧版本备份在哪里：

- `linux-server-0.0.1-SNAPSHOT.jar.bak-*`
- `server.js.bak-*`
- `index.js.bak-*`
- `app.js.bak-*`

### 2. 回滚命令准备

发布前，先把回滚命令写好或心里明确，不要等服务挂了再现想。

### 3. 服务检查命令准备

至少提前准备这几条：

```bash
systemctl status linux-server --no-pager
systemctl status easy-chat --no-pager
journalctl -u linux-server -n 100 --no-pager
journalctl -u easy-chat -n 100 --no-pager
```

## 三、服务器发布顺序

推荐固定顺序：

1. 上传新文件
2. 备份旧文件
3. 替换文件
4. 手动启动或直接 `java -jar` 冒烟
5. 确认无异常后再 `systemctl restart`
6. 立即做接口自测
7. 再做前端联调

聊天持久化职责从 Socket Server 迁移到前端时，服务之间还要遵循这个顺序：

1. 先发布支持数据库唯一键并发幂等的 `linux-server`。
2. 再发布直接调用 `linux-server` 保存消息的 `siyeWorld` 前端。
3. 确认前端保存成功后，最后发布只负责实时广播的 `easy-chat` Socket Server。

第 2、3 步之间会短暂出现前端和旧 Socket Server 双写同一条消息，`linux-server` 会通过唯一键幂等去重。这个顺序不会产生“不入库”窗口；不能在新前端验证成功前先移除 Socket Server 的保存逻辑。

## 四、禁止事项

以下情况不要直接重启正式服务：

- 本地测试没跑
- 新 jar 没打包验证
- SQL 只在脑子里觉得“应该能跑”
- 改了 Spring 构造器/配置注入但没做启动验证
- 没有旧包备份
- 没有回滚命令

## 五、上线后第一时间自测

至少做：

- 服务状态检查
- 关键接口自测
- 日志检查
- 前端页面联调

例如：

```bash
curl "http://127.0.0.1:8081/api/logs/query?service=all&page=1&pageSize=10"
curl "http://127.0.0.1:8081/api/chat/messages?roomCode=public-room&pageSize=10"
curl "http://127.0.0.1:3030/health"
```

## 六、这次事故对应的经验

本次已发生过两类不该进服务器的问题：

1. SQL 语法与线上 MySQL 版本不兼容，导致 `linux-server` 启动失败
2. Spring Bean 构造器设计不严谨，导致 `linux-server` 启动失败

后续凡是会影响启动链路的改动，都要按“正式发布标准”执行，不再按“本地临时调试标准”处理。
