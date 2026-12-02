# AI-HANDOFF

> 给接手的 AI 看的一页说明。人类读者请看 `README.md` 与 `HANDOFF.md`。
> 快照时间：2026-12-02，对应提交 `c3e15fd`。

## 这是什么

`ssm-emp-mis`：Spring 5.3 + SpringMVC + MyBatis-Plus 全注解整合的单体应用，跑在 Tomcat 9 / JDK 17，
前端是**一个** `src/main/webapp/index.html`（原生 HTML/CSS/fetch，零外部依赖、零构建）。
登录页对外叫「企业级 CMS 内容管理系统」，实际功能是员工/部门/考勤/薪资 + 内容管理（分类/文章）+ 账号/角色/审计，共 9 个视图、67 个接口、13 张表。

## 六条硬约束（改之前先看）

1. **不做移动端**。全站只有桌面布局，`body{min-width:1100px}`，没有 `@media`、没有 `<meta viewport>`。
   用户明确要求删过一次，不要以"响应式最佳实践"为由加回来。
2. **不要改这些 id**：`#u #p #loginForm #toRegister` `#ru #rp #rd #backLogin #registerForm`。
   `ui_regression.py` 的 18 项用例全靠它们定位。
3. **拦截器顺序固定**：`LoginInterceptor → CsrfInterceptor → PermissionInterceptor`。
   调换会让未登录请求拿到 403 而不是 401。
4. **薪资生成与重算共用一把命名锁** `salary:month:<YYYY-MM>`（`DbLockMapper`）。
   只给其中一个加锁会造成两者并发时互等。
5. **`sql/init.sql` 是回归基线**，条数被脚本当对照值用。要加演示数据写进 `sql/demo-data.sql`
   （只操作固定 ID 段：emp 13–48 / category 7–14 / article 9–36）。
6. **注释写"为什么"，不写"这行做了什么"**。现有代码里大量注释记录的是"试过什么不行"，保留它们。

## 跑起来

```bash
# 数据库（容器名固定 dev-mysql，口令 123456）
bash scripts/reset_db.sh          # 回到基线：12 员工 / 6 分类 / 8 文章
bash scripts/load_demo.sh         # 灌演示数据：48 员工 / 36 文章 / 612 考勤（可重复执行）

# 构建与部署（依赖 $HOME/opt/tomcat9.path 与 JDK 17）
mvn -B clean package              # 17 个单测，产物 target/ssm-emp-mis.war
bash scripts/deploy.sh            # 拷到 Tomcat webapps/ROOT.war（上下文为 /）
bash scripts/run_tomcat.sh        # 前台启动；日志 logs/run.out
curl -s http://127.0.0.1:8080/health
```

## 怎么验（全部要跑，别只跑一种）

| 层 | 命令 | 期望 |
| :--- | :--- | :--- |
| 单测 | `mvn -B clean package` | 17 / 17 |
| 接口 | `for s in verify_cms verify_std verify_perm verify_perm2 verify_perm3 verify_all verify_perf; do bash scripts/$s.sh; done` | 全 EXIT=0 |
| 并发 | `bash scripts/verify_load.sh 50 20` | 0 失败请求；8/8 并发生成成功 |
| 界面 | `python <工作区>/.workbuddy/ui-test/ui_regression.py` | 18 / 18 |
| 其它界面 | 同目录 `pagination_stress.py` / `ui_edge_probe.py` / `width_audit.py` / `login_visual.py` | 0 问题 |

界面脚本不在仓库里，在 `C:\Users\wx\Desktop\JAVA项目设计\.workbuddy\ui-test\`（未纳入 git）。

## 代码地图

```
controller → service(impl) → mapper → MySQL
              ├ common/      SalaryRule（薪资公式）、Result、PasswordEncoder、LoginUser
              ├ interceptor/ 登录 / CSRF / 权限
              ├ aspect/      WebLog（请求日志）、Audit（写操作落 op_log）、Permission（鉴权兜底）
              └ config/      SpringConfig（根容器）、SpringMvcConfig、MybatisPlusConfig、ServletContainersInitConfig
```

关键规则所在：薪资公式 `common/SalaryRule`；考勤状态推导 `AttendanceServiceImpl#deriveStatus`；
文章状态机 `ArticleServiceImpl`；分类层级与环 `CategoryServiceImpl#validateParent`。

## 五个坑（都踩过）

1. **`synchronized` 包不住事务**：提交发生在方法返回之后，锁释放时数据可能还没落库。跨事务互斥只能用
   数据库命名锁（`SELECT GET_LOCK`），它随提交释放。
2. **空区间 `SELECT ... FOR UPDATE` 不能做互斥**：InnoDB 给的是共享间隙锁，多个事务可同时持有，
   插入时互相等待 → 必死锁。这个错误在本仓库里留了两次试错记录。
3. **并发插同月薪资仍会死锁**：靠 `INSERT IGNORE` 兜底 + 命名锁串行化，两者都要。
4. **`verify_*.sh` 只打印、不断言**：看到满屏输出不等于通过，要按"期望"一列人工比对。
5. **`ui_edge_probe.py` 有破坏性**：它会真的删掉一页员工，跑完记得 `bash scripts/reset_db.sh`。

## 看似 bug 但不是

- 月度考勤汇总只统计"有考勤记录的员工"，不是全员 —— 口径是"已录入天数"。
- 一篇文章挂在停用分类下（归档专区）—— 有意保留，演示历史内容。
- 首页 `/me` 返回 401 会在控制台留一条网络错误 —— 会话探测的既定语义。

## 当前状态

- 提交 `c3e15fd`，本地与 origin/main 一致，CI 绿。
- 服务在 8080，数据库停在演示数据：48 员工 / 14 分类 / 36 文章 / 612 考勤 / 110 薪资。
- 未验证的三件事：只测过 Chrome；单机部署无集群；`openapi.yaml` 未实际导入 ApiFox。

## 文档分工（新内容写进对应文件，不要另起一份说明）

| 文件 | 管什么 |
| :--- | :--- |
| `README.md` | 主文档：表设计、构建、验证结果、评分点对照、变更记录 |
| `HANDOFF.md` | 变更时间线、缺陷排查结论、已知限制 |
| `docs/api.md` / `docs/openapi.yaml` | 接口契约（67 个端点） |
| `docs/test-cases.md` | 110 条接口用例与实测结果 |
| `docs/architecture.md` | 容器边界、请求链路、分层原则 |
| `docs/troubleshooting.md` | 12 个历史坑的排错路径 |
| `docs/engineering-checklist.md` | 31 条规范对照 + 未做到项 |
