# 数据库初始化

先创建空数据库 `campus_classroom`，再启动后端。Spring Boot 自动执行以下建表脚本，仅创建缺失表：

- `backend/src/main/resources/base-schema.sql`
- `backend/src/main/resources/integration-schema.sql`

设置 `DB_PASSWORD` 或 `SPRING_DATASOURCE_PASSWORD`。新部署没有管理员时，需设置 `BOOTSTRAP_ADMIN_USERNAME` 与至少 12 位的 `BOOTSTRAP_ADMIN_PASSWORD`。

仓库不包含数据库备份、真实用户记录、原教室数据和旧演示账号。历史 `database/init.sql` 仅保留在原开发机器上，不用于部署。
