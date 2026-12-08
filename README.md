# Kirakara Server

基于Java和Node.js构建的，适用于[Kirakara](https://github.com/FMPeach/Kirakara-App)的服务器程序。

仓库结构：

- `backend/`：Java 21、Spring Boot、PostgreSQL 与 Flyway；
- `admin-web/`：Ant Design Pro v6 精简管理后台；
- `deploy/`：NGINX 与运行配置样例。

本项目暂不提供部署教程，请自行研究。

## 许可证

Copyright (C) 2026 键盘Office

除另有标注的第三方内容外，Kirakara Server 以
[GNU Affero General Public License v3.0 only](LICENSE)（`AGPL-3.0-only`）提供。
AGPL 不禁止收费、商业使用或商业分发；它要求分发者保留相同的自由，并要求修改后通过
网络与用户交互的版本按许可证第 13 条向这些用户显著提供对应源代码。

[Kirakara Player](https://github.com/FMPeach/Kirakara-Player)、
[Kirakara App](https://github.com/FMPeach/Kirakara-App) 与
[Kirakara Show](https://github.com/FMPeach/Kirakara-Show) 是彼此独立的仓库，分别使用
各自的 MIT License。Server 中引用或派生的 MIT / Apache 内容仍分别适用其上游许可证。

## 第三方许可证

`admin-web/src/features/player/engine/`、`admin-web/src/features/player/project.ts` 及其
对应测试包含从 Kirakara Player 移植或派生的 MIT 许可实现：

> Copyright (c) 2026 键盘Office

完整 MIT 文本见 [LICENSES/MIT.txt](LICENSES/MIT.txt)。`backend/mvnw` 与
`backend/mvnw.cmd` 包含 Apache Maven Wrapper 启动代码并保留原始文件头，完整许可文本
见 [LICENSES/Apache-2.0.txt](LICENSES/Apache-2.0.txt)。Maven 与 pnpm 安装的其他依赖
继续适用各自的上游许可证。
