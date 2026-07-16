# linux-server

`linux-server` 是 `siyeWorld` 的 Spring Boot 后端服务，当前负责：

- 查询白名单内的 `music-api` 和 `easy-chat` 日志
- 保存聊天消息到 MySQL
- 分页查询聊天历史
- 根据后端解析的请求 IP 返回 `isSelf`，不向前端暴露真实 IP

## 技术栈

- Java 21
- Spring Boot 3.3.2
- Spring JDBC
- MySQL 8
- Maven

## 本地校验

```shell
mvn --batch-mode clean verify
```

测试使用 H2，不会连接或修改真实 MySQL。

首次克隆后启用仓库内的 `pre-push` Hook：

```shell
git config core.hooksPath .githooks
```

启用后，`git push` 会先执行同一条 Maven 校验命令，失败时阻止 push。本地 Hook 可以被手动绕过，因此 GitHub Actions 发布流程仍会再次执行测试作为最终门禁。

## 本地启动

启动前先准备 MySQL，然后通过环境变量提供连接信息：

```shell
export SPRING_DATASOURCE_URL='jdbc:mysql://127.0.0.1:3306/siye_chat?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true'
export SPRING_DATASOURCE_USERNAME='siye_chat'
export SPRING_DATASOURCE_PASSWORD='replace-with-real-password'
export APP_CORS_ALLOWED_ORIGINS='http://localhost:8080,http://127.0.0.1:8080'

mvn spring-boot:run
```

默认端口为 `8081`，启动后可执行：

```shell
curl -fsS http://127.0.0.1:8081/health
```

## API

- `GET /health`
- `GET /api/logs/query`
- `GET /api/chat/messages`
- `POST /api/chat/messages`

## Docker 发布

正式 Dockerfile、Compose 示例、环境变量、更新和回滚说明见 [`deploy/README.md`](deploy/README.md)。Docker Hub Description 也由该文件在每次镜像发布时同步。

正式镜像仓库：`siyesummer/linux-server`。正式发布由 GitHub Actions 手动触发，不在服务器现场构建源码。
