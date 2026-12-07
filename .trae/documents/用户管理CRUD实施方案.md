# 用户管理功能实施方案（独立模块版）

## Context

系统当前没有用户表，登录用户硬编码在 [application.yml](file:///Users/alden/code/ai-customer-service/src/main/resources/application.yml#L19-L28) 的 `app.auth.users`，由 `AuthProperties` 承载。本次只新增一个**独立的用户管理模块**（SQLite 表 + CRUD 接口 + 管理页面），**不改造登录流程**：`AuthService`、`AuthInterceptor`、`WebConfig`、`AuthController` 均不改动。

**已确认决策**

| 项 | 决策 |
| --- | --- |
| 与登录的关系 | 本次完全解耦，但表结构与 DAO 按"后续可接入登录"设计，下一阶段只改 `AuthService` 即可切换 |
| 权限 | 不做额外角色限制，沿用现有 `/api/**` 登录拦截 |
| 字段 | id、username、password、role、enabled、created_at、updated_at |
| 删除语义 | 软删除：只做启用/禁用，不提供物理删除 |
| 密码 | 继续明文，字段注释标注后续应改哈希 |
| 前端 | 新建独立 `users.html`，表格 + 搜索 + 后端分页 + 新增/编辑弹窗 + 启用/禁用 |

**明确的边界**：数据库里的用户不能登录，修改密码/禁用也不影响现有认证结果；不迁移 `application.yml` 中的账号。这是本次范围的取舍，不是缺陷。

## 1. 数据模型

在 [DataSourceConfig.java](file:///Users/alden/code/ai-customer-service/src/main/java/com/ai/customerservice/dal/DataSourceConfig.java#L38-L54) 的 `dataSource()` 中，与现有两张表一起追加：

```sql
CREATE TABLE IF NOT EXISTS users (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    username TEXT NOT NULL UNIQUE,
    password TEXT NOT NULL,                 -- 明文，仅演示，后续接入登录时应改哈希
    role TEXT NOT NULL DEFAULT 'user' CHECK (role IN ('admin', 'user')),
    enabled INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0, 1)),
    created_at DATETIME NOT NULL DEFAULT (datetime('now', 'localtime')),
    updated_at DATETIME NOT NULL DEFAULT (datetime('now', 'localtime'))
)
```

不做种子数据迁移，避免出现"配置里一套用户、页面里另一套"的混淆；页面初始为空，可手动新增。

## 2. 后端改动

| 文件 | 动作与要点 |
| --- | --- |
| `dal/UserAccount.java` | 新增实体：id、username、password、role、enabled、createdAt、updatedAt。命名避开 `AuthProperties.User` |
| `dal/UserAccountDao.java` | 新增 DAO，沿用 [ChatHistoryDao](file:///Users/alden/code/ai-customer-service/src/main/java/com/ai/customerservice/dal/ChatHistoryDao.java) 的 `JdbcTemplate` 手写 SQL 风格：`findById`、`findByUsername`、`findPage(page,size,keyword)`（返回 `records/total/page/size/totalPages`，keyword 模糊匹配 username）、`insert`、`update`、`updateEnabled`、`existsByUsername`。写入时同步刷新 `updated_at` |
| `controller/UserController.java` | 新增，`@RequestMapping("/api/users")`；入参用 `Map<String,Object>`、返回 Map，与 [AuthController](file:///Users/alden/code/ai-customer-service/src/main/java/com/ai/customerservice/controller/AuthController.java) 风格一致；手动校验（username/password 非空、role 只能为 admin/user、enabled 只接受布尔、size 限制 1~100）；响应中不返回 password |

不改动的文件：`AuthService`、`AuthInterceptor`、`WebConfig`、`AuthController`、`AuthProperties`。

## 3. 接口契约

| 方法 | 路径 | 入参 | 返回 |
| --- | --- | --- | --- |
| GET | `/api/users/page` | `page`、`size`、`keyword`（可空） | `{success,records,total,page,size,totalPages}`，records 不含 password |
| POST | `/api/users` | `{username, password, role}` | 200 `{success, id}`；重名 409；参数缺失 400 |
| PUT | `/api/users/{id}` | `{username, role, password?}`（password 为空则不改） | 200 `{success}`；404 / 409 / 400 |
| PUT | `/api/users/{id}/status` | `{enabled}` | 200 `{success}`；404 / 400 |

软删除用独立 `/status` 接口，语义单一，避免编辑弹窗误覆写密码或启用状态。用户名重复：先 `existsByUsername` 预检，同时捕获 `DuplicateKeyException` 兜底转 409。

## 4. 前端

- 新建 `src/main/resources/static/users.html`，复用 [history.html](file:///Users/alden/code/ai-customer-service/src/main/resources/static/history.html) 的单文件内联结构：深色渐变背景、`bg-orb`、`.page-container`、`.page-header`、表格容器、`.pagination/.page-btn`。
- 页面结构：顶部返回首页 + 关键字搜索 + 刷新 + "新增用户"按钮；用户表格（用户名 / 角色 / 状态 / 创建时间 / 操作）；后端分页。
- 交互：新增弹窗（用户名、密码、角色）；编辑弹窗（用户名、角色、密码留空表示不修改）；操作列提供"编辑"和"启用/禁用"，禁用前二次确认。
- 复用 history.html 的 `loadData`、`renderPagination`、`getPageNumbers`、`escapeHtml`、`formatTime` 函数，只替换接口 URL、列与操作区。
- 错误处理：401 跳 `/login.html`；403 提示无权限并跳 `/index.html`；其余错误在页面内提示后端 `error` 文案。
- 入口：在 [index.html](file:///Users/alden/code/ai-customer-service/src/main/resources/static/index.html#L741-L749) 的 `.header-actions` 中、会话历史链接前插入 `<a href="/users.html" class="header-icon-btn">`，图标沿用现有实体编码风格。不做角色显隐控制。

## 5. 测试

- `src/test/resources/schema-test.sql` 追加 `users` 表，**必须用 H2 语法**（`INTEGER PRIMARY KEY AUTO_INCREMENT`、`TIMESTAMP DEFAULT CURRENT_TIMESTAMP`），不能照抄 SQLite 的 `AUTOINCREMENT` 和 `datetime('now','localtime')`。
- 新增 `src/test/java/com/ai/customerservice/dal/UserAccountDaoTest.java`，结构对齐 [ChatHistoryDaoTest](file:///Users/alden/code/ai-customer-service/src/test/java/com/ai/customerservice/dal/ChatHistoryDaoTest.java#L26-L45)（H2 + `schema-test.sql`），覆盖：插入与回填 id、按名查询、分页与关键字过滤、更新、启用禁用、重复用户名。取主键用 `GeneratedKeyHolder`，不要用 SQLite 的 `last_insert_rowid()`。
- `AuthServiceTest` 不改动（登录逻辑未变）。

## 6. 实施顺序

1. `DataSourceConfig` 增加 users 建表
2. `UserAccount` 实体 + `UserAccountDao`
3. `UserController` 四个接口
4. `users.html` 页面
5. `index.html` 增加入口
6. `schema-test.sql` 追加建表 + 新增 `UserAccountDaoTest`

## 7. 验收

- 单测：`mvn -q -Dtest=UserAccountDaoTest test`，随后 `mvn test` 全绿（`AuthServiceTest` 应保持通过）。
- 手动流程：
  1. 启动应用，用任意现有账号登录，首页出现"用户管理"入口。
  2. 进入页面，列表为空；新增用户 `test01`，列表出现该用户，默认状态启用。
  3. 编辑 `test01` 的角色为 admin、密码留空保存，角色变化且密码未变（可通过再次编辑验证）。
  4. 新建同名 `test01` 返回 409，页面提示错误。
  5. 禁用 `test01`，状态列变化；重新加载后状态保持。
  6. 关键字搜索 `test` 能过滤，分页在超过 10 条时正常。
  7. 未登录直接请求 `/api/users/page` 返回 401，页面跳转登录。

## 8. 风险与注意事项

- 本地已存在的 `data/customer_service.db` 不受影响，`CREATE TABLE IF NOT EXISTS` 会补建新表。
- 本次用户表与认证完全脱钩，管理页的数据变化不会影响登录；后续接入登录时需要：把 `AuthService.login` 改为查 `UserAccountDao`、校验 `enabled`、并决定 `application.yml` 中账号的迁移方式。
- `role` 字段本次仅存储与展示，不参与任何鉴权。
