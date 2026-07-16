# linux-server Docker 镜像

这是 `siyesummer/linux-server` 的镜像使用与发布说明。该服务为 `siyeWorld` 提供日志查询、聊天消息保存和历史查询 API。

## 镜像信息

- Docker Hub：`siyesummer/linux-server`
- 容器端口：`8081`
- 健康检查：`GET /health`
- 支持架构：`linux/amd64`、`linux/arm64`
- 运行时：Java 21
- 容器用户：非 root，UID/GID `10001`

正式环境使用明确版本，不依赖 `latest`：

```text
siyesummer/linux-server:0.0.1
```

每次发布还会生成 `sha-<git-commit-sha>` 标签，用于追溯源码提交。

## 接口

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `GET` | `/health` | 容器健康检查，不访问 MySQL 和日志文件 |
| `GET` | `/api/logs/query` | 日志查询 |
| `GET` | `/api/chat/messages` | 聊天历史分页查询 |
| `POST` | `/api/chat/messages` | 保存聊天消息 |

## Docker Compose 启动

镜像需要 MySQL。仓库的 `deploy/compose.example.yml` 使用官方 MySQL 固定版本镜像，MySQL 只加入内部 `data-net`，不映射宿主机端口。

```shell
cd deploy
cp .env.example .env
chmod 600 .env
```

修改 `.env` 内的两个 MySQL 密码和 CORS Origin，然后执行：

```shell
docker compose --env-file .env -f compose.example.yml config
docker compose --env-file .env -f compose.example.yml pull
docker compose --env-file .env -f compose.example.yml up -d --no-build
docker compose --env-file .env -f compose.example.yml ps
```

验证：

```shell
curl -fsS http://127.0.0.1:8181/health
docker compose --env-file .env -f compose.example.yml logs --tail=100 linux-server
```

`src/main/resources/schema.sql` 由 Spring Boot 在启动时幂等执行，创建 `chat_message` 表。正式环境后续出现更复杂迁移时，应改用 Flyway 或 Liquibase，不能只依赖镜像回滚。

## 运行时配置

| 环境变量 | 是否必填 | 说明 |
| --- | --- | --- |
| `SPRING_DATASOURCE_URL` | 是 | JDBC 地址；Compose 中使用 `mysql:3306` |
| `SPRING_DATASOURCE_USERNAME` | 是 | MySQL 业务账号 |
| `SPRING_DATASOURCE_PASSWORD` | 是 | MySQL 业务密码，只保存在服务器 `.env` |
| `APP_CORS_ALLOWED_ORIGINS` | 是 | 逗号分隔的完整 Origin 列表 |
| `JAVA_TOOL_OPTIONS` | 否 | JVM 运行参数，例如 `-XX:MaxRAMPercentage=75` |
| `TZ` | 否 | 默认为 `Asia/Shanghai` |

CORS 示例：

```dotenv
APP_CORS_ALLOWED_ORIGINS=http://localhost:8080,http://127.0.0.1:8080,https://siyefun.top,https://music.siyes.cn
```

Origin 必须包含协议和非默认端口，不包含路径和结尾 `/`。

## 日志文件

日志查询 API 默认读取容器内 `/var/log/siye` 的白名单文件。Compose 示例把宿主机 `${SIYE_LOG_DIR}` 只读挂载到该路径。UID `10001` 必须对文件和父目录具有读取/遍历权限，不要为了省事给目录设置 `777`。

## MySQL 密码与数据卷

`.env.example` 只能保存占位值，真实密码不得提交 Git、写入 Dockerfile 或打进镜像。MySQL 官方镜像只会在第一次初始化空数据卷时使用 `MYSQL_*` 创建账号；数据卷已存在时，只改 `.env` 不会修改数据库内的密码。

需要更换密码时，先在 MySQL 中执行 `ALTER USER`，再更新 `.env` 并重建 `linux-server` 容器。不要删除数据卷来“修复”密码。

## 更新和回滚

把 `.env` 中的 `LINUX_SERVER_IMAGE` 改为明确版本，然后执行：

```shell
docker compose --env-file .env -f compose.example.yml pull linux-server
docker compose --env-file .env -f compose.example.yml up -d --no-build linux-server
```

回滚时把标签恢复为上一个已验证版本，再执行相同命令。镜像回滚不会自动回滚 MySQL 结构和数据。

## 维护者发布流程

正式发布只在 GitHub Actions 手动触发 `Release linux-server image`：

1. 使用 Java 21 执行 `mvn --batch-mode clean verify`。
2. 按 `patch`、`minor` 或 `major` 计算新版本，首次为 `0.0.1`。
3. 构建并推送 `linux/amd64`、`linux/arm64` 镜像以及 commit SHA 标签。
4. 使用本文件同步 Docker Hub Description。
5. 通过 GitHub Release API 创建 `linux-server-v<version>` Tag 和 Release。

仓库需要 `DOCKERHUB_USERNAME` 和 `DOCKERHUB_TOKEN` Secrets。同步 Description 时 Token 需要 `Read, Write, Delete` 权限。
