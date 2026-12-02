# 本地真实 HTTP 接口测试

验证时间：2026-11-29T18:36:54+03:00（Europe/Minsk）

服务地址：http://localhost:8085  
接口文档：http://localhost:8085/docs  
运行方式：Java 21 / Spring Boot 4.1.3 / 本地 H2 文件数据库。

Docker Desktop 在本次启动时报告 `opening tray: starting electron: unmarshaling start request: unexpected EOF` 后退出，因此使用项目已有的本地 Java 模式运行。此次没有对停止中的 PostgreSQL 进行新的测试；之前的 PostgreSQL 验证记录仍单独保留。

## 结果

- 健康检查 200，数据库探测返回 UP。
- Swagger 文档页面 200，OpenAPI 包含 43 个路径。
- 初始化通过真实 API 完成五个合成账号、师生档案、课程、选课、成绩发布/更正和隐私请求处理。
- 完整业务回归通过：四角色登录、开课、选课、草稿隐藏、发布、更正、归档、个人导出、退出。
- 接口边界及权限检查：**38 项通过，0 项失败**。
- 本次 Java 服务日志中的 ERROR/未处理请求异常：0 条。

## 可复现命令

```bash
python3 scripts/verify-demo.py --credentials .local/java-demo-accounts.json --deployment 'Local Java 21 / H2' --report docs/test-results/local-http-regression.json
python3 scripts/check-api-boundaries.py --credentials .local/java-demo-accounts.json --deployment 'Local Java 21 / H2'
```

本机合成账号的随机密码保存在 `.local/java-demo-accounts.json`，不在测试报告中记录。

## 单项检查

| 检查 | 结果 | HTTP 实际 / 预期 |
| --- | --- | --- |
| health | 通过 | 200 / 200 |
| database health is UP | 通过 | 内容断言 |
| anonymous identity access denied | 通过 | 401 / 401 |
| login without CSRF denied | 通过 | 403 / 403 |
| wrong credentials denied | 通过 | 401 / 401 |
| student: real login | 通过 | 200 / 200 |
| student: session rotation and protected cookie | 通过 | 内容断言 |
| teacher: real login | 通过 | 200 / 200 |
| teacher: session rotation and protected cookie | 通过 | 内容断言 |
| admin: real login | 通过 | 200 / 200 |
| admin: session rotation and protected cookie | 通过 | 内容断言 |
| student cannot list admin accounts | 通过 | 403 / 403 |
| student cannot view another student profile | 通过 | 403 / 403 |
| student cannot view audit log | 通过 | 403 / 403 |
| teacher cannot list all student profiles | 通过 | 403 / 403 |
| admin can list accounts | 通过 | 200 / 200 |
| authenticated write without CSRF denied | 通过 | 403 / 403 |
| mass assignment rejected | 通过 | 400 / 400 |
| identity remains readable | 通过 | 200 / 200 |
| rejected update did not change role or email | 通过 | 内容断言 |
| invalid page size rejected | 通过 | 400 / 400 |
| malformed UUID rejected | 通过 | 400 / 400 |
| unknown route is 404 | 通过 | 404 / 404 |
| unsupported method is 405 | 通过 | 405 / 405 |
| oversized JSON rejected | 通过 | 413 / 413 |
| untrusted CORS origin rejected | 通过 | 403 / 403 |
| configured CORS origin accepted | 通过 | 200 / 200 |
| CORS allows credentials only for configured origin | 通过 | 内容断言 |
| teacher can list own offerings | 通过 | 200 / 200 |
| teacher can read assigned gradebook | 通过 | 200 / 200 |
| score outside 0 to 100 rejected | 通过 | 400 / 400 |
| gradebook remains readable | 通过 | 200 / 200 |
| invalid grade caused no data change | 通过 | 内容断言 |
| own data export | 通过 | 200 / 200 |
| export is own account without credentials | 通过 | 内容断言 |
| personal responses disable caching | 通过 | 内容断言 |
| logout | 通过 | 204 / 204 |
| logged out session cannot access identity | 通过 | 401 / 401 |

机器可读记录：[边界检查](live-api-boundaries.json)、[业务回归](local-http-regression.json)、[初始化流程](local-seed-http.json)。

本次是本地接口功能验证，不包含浏览器前端页面联调、生产部署和负载压测。
