# scripts 说明

这些脚本原本散落在 `~/`，现收进仓库，便于换机器或交接后直接复现。
全部假设：**项目位于 `$HOME/projects/ssm-emp-mis`**，Tomcat 路径写在 `$HOME/opt/tomcat9.path`。

| 脚本 | 作用 | 依赖 |
| :--- | :--- | :--- |
| `check_env.sh` | 打印 JDK / Maven / Tomcat / MySQL 版本 | — |
| `deploy.sh` | 把 `target/ssm-emp-mis.war` 拷成 `webapps/ROOT.war`（上下文路径 `/`） | 先 `mvn clean package` |
| `run_tomcat.sh` | 前台运行 `catalina.sh run`，日志写 `logs/run.out` | **必须以后台任务方式启动** |
| `stop_tomcat.sh` | 停服并释放 | — |
| `verify_all.sh` | 主回归：员工、部门、账号、考勤、薪资 | 服务已启动、库为种子状态 |
| `verify_perm.sh` | 三角色权限、403、撤权即时生效、最后管理员保护 | 同上 |
| `verify_perm2.sh` | 路径冲突、删除带角色账号、角色 CRUD、删除在用角色（**自建临时账号/角色，跑完清理**） | 同上 |
| `verify_perm3.sh` | 分配不存在角色、角色删除后的关联清理 | 同上 |
| `verify_std.sh` | 薪资标准生效日期（补生成历史月份） | 同上 |
| `verify_cms.sh` | 内容模块：分类树/层级/环/删除守卫、文章状态机、乐观锁、批量发布下架、权限分档、注册（**自建自删**） | 同上 |
| `verify_perf.sh` | 响应耗时、连续 60 次、10 并发 | 同上 |

## 使用约定

```bash
# 一次完整的「改代码 → 上线 → 验证」
mvn -B clean package
bash scripts/deploy.sh
bash scripts/run_tomcat.sh        # 后台任务方式
bash scripts/verify_all.sh
```

## 已知差异

- `verify_all.sh` 的 `U01` 打印的是 `GET /users` 的 `total` 与「是否泄露 passwordHash」，
  种子有 5 个账号（admin / hr01 / editor01 / reviewer01 / viewer01），**`total=5` 即正确**。
- `verify_all.sh` 的 `T07` 验证的是「考勤状态由服务端推导」：客户端传 `status=5` 会被忽略，
  实际入库 `status=3`（缺勤）。该条记录由 `T11` 删除，脚本可反复执行。
- `verify_std.sh` 的「同月调薪」按 `date_format(curdate(), '%Y-%m-01')` 取当月标准，
  不写死月份——写死会在跨月后变成查不到（曾出现过一次）。
- `verify_cms.sh` 全程使用 `QA-` 前缀的分类/文章与 `qa_cms*` 账号，结束时清零；
  不修改种子的 6 个分类与 8 篇文章。
- `verify_perm2.sh` 不再删除种子账号 `hr01` 或种子角色 `HR`：外键级联与「删除在用角色」
  两项改用 `qa_perm` / `qa_perm2` / `QA_ROLE` 临时数据，结束时清零（G 段可核对计数）。
- 所有脚本以 `no_proxy='*'` 访问 `127.0.0.1`，避免 WSL 里残留的代理变量导致 curl 走代理。
