# Kirakara Server

Kirakara 公益服务器源码。当前实现以 [plan.md](plan.md) 为唯一架构基准。

仓库结构：

- `backend/`：Java 21、Spring Boot、PostgreSQL 与 Flyway；
- `admin-web/`：Ant Design Pro v6 精简管理后台；
- `deploy/`：NGINX 与运行配置样例；
- `docs/`：契约、开发和部署补充文档。

本项目不会向 Kirakara App 提供动态曲库查询 API。App 读取 NGINX 下固定的
`/catalog/artists.json`、`songs.json`、`categories.json` 和 `rankings.json`。

Phase 0-7 的环境准备、首个管理员初始化、数据导入、目录管理、投稿、资源上传、审核、固定静态 JSON 发布、构建和验证命令见
[docs/development.md](docs/development.md)。前后端可替换边界见
[docs/architecture-baseline.md](docs/architecture-baseline.md)。Windows Server 2022
单机部署目录、服务、TLS 与验证流程见
[docs/windows-server-deployment.md](docs/windows-server-deployment.md)。
