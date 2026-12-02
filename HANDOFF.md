# 交接说明（HANDOFF）

> 本文件用于把当前项目的全部上下文交给下一个对话/另一位开发者。
> 读完这一份即可接手，不需要再翻聊天记录。**最后更新：2026-11-25**。

---

## 一、一句话说清这是什么

**《JAVA框架技术(一)》课程实验二**的交付物：一个**传统 SSM**（Spring 5.3 + Spring MVC + MyBatis-Plus）的员工管理 MIS，
war 部署在外部 Tomcat 9 上，含 47 个 REST 接口、7 个页面的单页管理界面、11 张表的权限模型。

**另一条线**：桌面上的《课程项目设计评分表.docx》评的是**企业级 CMS 内容管理系统**（20 分制），
与本项目的「员工管理」业务域不一致。**这个域是否可用 EMP 替代，尚未向老师确认——这是当前最大的未决问题。**

---

## 二、路径清单（全部核实过）

### 2.1 代码仓库

| 用途 | 路径 |
| :--- | :--- |
| WSL 内 | `/home/wx/projects/ssm-emp-mis` |
| Windows 访问 | `\\wsl.localhost\Ubuntu-26.04\home\wx\projects\ssm-emp-mis` |
| 远端 | `github.com:shiyue258/ssm-emp-mis.git`（分支 main） |

### 2.2 仓库内文档（全部已提交，与实现同步）

| 文件 | 行数 | 作用 |
| :--- | --: | :--- |
| `README.md` | 915 | 主文档：环境、表设计、薪资/权限规则、构建、验证结果、路线图、变更记录 |
| `docs/api.md` | 688 | 67 个接口的请求/响应、错误码、调用顺序 |
| `docs/openapi.yaml` | 2011 | 41 路径 67 操作，可直接导入 ApiFox |
| `docs/test-cases.md` | 212 | 110 条用例（11 组），实际结果均为实测 |
| `docs/architecture.md` | 176 | 容器边界、请求链路、组件清单、跨模块规则 |
| `docs/troubleshooting.md` | 313 | 12 个坑，按故障暴露方式分组 |
| `docs/engineering-checklist.md` | 90 | 31 条规范对照 + 7 项未做到 |
| `sql/init.sql` | 480 | 建库建表 + 约束索引 + 种子；可重复执行 |
| `sql/demo-data.sql` | 952 | 演示数据（可选）：员工 48 / 文章 36 / 考勤 612，只追加不改种子 |
| `scripts/` | — | 部署与回归脚本（见 2.3） |

### 2.3 脚本（`scripts/`，已入仓）

| 脚本 | 用途 |
| :--- | :--- |
| `deploy.sh` | 打好的 war 拷到 Tomcat 的 `webapps/ROOT.war`（上下文路径为 `/`） |
| `run_tomcat.sh` | 前台启动 `catalina.sh run`，输出写 `logs/run.out` |
| `stop_tomcat.sh` | 停服 |
| `check_env.sh` | 打印 JDK/Maven/Tomcat/MySQL 版本 |
| `verify_all.sh` | 主回归（员工/部门/账号/考勤/薪资/协议边界 40+ 项） |
| `verify_perm*.sh` | 权限模型回归（五角色、403、撤权即时生效、最后管理员保护） |
| `verify_std.sh` | 薪资标准生效日期回归 |
| `verify_cms.sh` | 内容域回归（分类树/环/删除守卫、文章状态机/乐观锁/批量、注册） |
| `verify_perf.sh` | 响应耗时冒烟（单请求耗时、60 次连发） |
| `verify_load.sh` | 并发压力：50 并发 P50/P95/P99 + 同月并发生成的幂等校验 |
| `reset_db.sh` | 恢复 `sql/init.sql` 回归基线（DROP 重建） |
| `load_demo.sh` | 追加 `sql/demo-data.sql` 演示数据（员工 48 / 文章 36 / 考勤 612） |

> 注意：`deploy.sh`/`run_tomcat.sh` 依赖 `$HOME/opt/tomcat9.path`（内容为 Tomcat 绝对路径）
> 与 `$HOME/.sdkman/candidates/java/17.0.21-tem`。换机器需改这两处。

### 2.4 项目外部材料（不在仓库）

| 材料 | 路径 |
| :--- | :--- |
| 评分表 | `C:\Users\wx\Desktop\JAVA项目设计\课程项目设计评分表.docx` |
| 指导书 | `C:\Users\wx\Desktop\JAVA项目设计\` 目录下（实验二 PDF/docx） |

---

## 三、运行环境（已验证可用）

| 组件 | 版本 / 位置 |
| :--- | :--- |
| OS | Windows 11 + WSL2（发行版 `Ubuntu-26.04`） |
| JDK | Temurin **17.0.21**（`~/.sdkman/candidates/java/17.0.21-tem`） |
| Maven | 3.9.12 |
| Spring | **5.3.31**（`javax.servlet` 命名空间，非 Boot） |
| MyBatis-Plus | **3.5.3.1** |
| Druid | 1.2.20（initialSize 5 / maxActive 20 / maxWait 3s） |
| MySQL | 8.0.46，Docker 容器 **`dev-mysql`**，`127.0.0.1:3306`，root/123456，库 `ssm_emp` |
| Tomcat | **9.0.123**，`/home/wx/opt/apache-tomcat-9.0.123` |
| 应用地址 | `http://localhost:8080`（war 部署为 ROOT，上下文路径 `/`） |

### 3.1 常用命令

```bash
# 1) 导入数据库（必须带 utf8mb4，否则中文乱码）
docker exec -i dev-mysql mysql --default-character-set=utf8mb4 -uroot -p123456 \
  < sql/init.sql

# 2) 构建
mvn -B clean package        # 产出 target/ssm-emp-mis.war

# 3) 部署
bash scripts/deploy.sh

# 4) 启动（必须以后台任务方式跑，别用 nohup/&，否则会话结束即被杀）
bash scripts/run_tomcat.sh

# 5) 健康检查
curl -s http://127.0.0.1:8080/health
```

**Windows 侧调用方式**（本会话一直这么用）：

```bash
MSYS_NO_PATHCONV=1 "/c/Windows/System32/wsl.exe" -d Ubuntu-26.04 -- bash -lc '<命令>'
```

### 3.2 账号

| 用户名 | 口令 | 角色 | 权限数 |
| :--- | :--- | :--- | --: |
| `admin` | `123456` | ADMIN | 12（全量） |
| `hr01` | `123456` | HR | 8（员工/部门/考勤/薪资读写） |
| `viewer01` | `123456` | VIEWER | 5（只读＋审计） |

---

## 四、技术决策（为什么这么做，避免接手后推翻）

1. **不用 Spring Boot**。评分表标题是「基于实验二 SSM 整合升级」，任务 3 是「SSM 全注解整合配置」，
   用 Boot 会把被考核的整合工作整个跳过。当前是 `ServletContainerInitializer` 编程式注册，
   **无 `web.xml`**，war 部署外部 Tomcat。
2. **权限实时查库、不缓存进 session**。撤权必须立即生效；缓存会产生「已撤权但还能用」。
   代价是每个受保护请求多 3 次索引查询。
3. **权限判定分两层：拦截器前置、切面兜底**。`LoginInterceptor` 答「有没有登录」（401），
   `PermissionInterceptor` 在参数解析前读 `@RequirePermission` 并查库判定（403），
   `PermissionAspect` 保留兜底（覆盖非 MVC 调用）；拦截器通过后写请求级标记，切面不再重复查库。
   前置的原因：`@Valid` 早于方法调用，只靠切面会让越权请求先看到字段校验信息。
   仍然不按 URL 前缀判断——读的是方法上的注解，新增接口不会漏。
4. **薪资按 `salary_standard` 的生效日期取基数**，不用 `emp.salary`（那是当前值，补生成历史月份会算错账）。
5. **员工逻辑删除、考勤/薪资物理删除**。前者要留历史，后者是录错了要能真删。
6. **确认框用自定义 `<dialog>`**，不用原生 `confirm()`——后者阻塞渲染线程且样式不可定制。
7. **审计用 `REQUIRES_NEW` 独立事务**，业务回滚不影响「这次操作失败了」的记录。
8. **部门以名称关联员工**（非 dept_id）。改名时同事务级联刷新，删除前统计员工数。
9. **权限点只对应真实存在的接口**。分类/文章的 5 个权限点随模块一起加入（`cat:read/write`、`art:read/write/audit`），不做「有权限点、无接口」的僵尸数据。
10. **文章状态机收在服务层**：控制器只做协议适配，将来新增入口（批量导入等）也绕不过状态校验；流转用「条件更新 + 影响行数」判断，而不是先查再改。
11. **文章编辑用 `@Version` 乐观锁**：两人同时编辑同一篇，后提交者更新 0 行，返回「已被他人修改，请刷新」。比悲观锁轻，也比「后写覆盖先写」诚实。
12. **注册与管理员建号是两个 DTO**：注册接口固定发 VIEWER、状态启用，请求体里没有角色/状态字段；共用 DTO 迟早点就会有人把「状态」接到开放接口上。
13. **分类 `parent_id` 用 NULL 表示根**：自引用外键要求父值合法，写死 0 会被拒。代价是 MySQL 唯一键不约束 NULL，根层同名只能靠服务层预检查。

---

## 五、当前状态（2026-12-01 复检）

```text
提交       以 `git log --oneline | wc -l` 为准（不写死数字，避免每次提交后失效）
HEAD       以 `git log -1` 为准
标签       v1.0.0 / v1.0.1 / v1.1.0 / v1.2.0 / v1.3.0 / v1.4.0（v1.4.0 落后多条提交，未发 v1.4.1）
工作区     干净
CI         GitHub Actions 通过（mvn clean verify，15 个 JUnit）
接口       67 个
数据表     13 张（emp/dept/sys_user/attendance/salary_record/salary_standard/category/article/role/permission/user_role/role_permission/op_log）
界面       9 个视图：员工、部门、考勤、薪资、分类、文章、账号、角色、审计
用例       110 条（全部实测）
```

### 5.1 已验证的关键结论

| 项 | 结论 |
| :--- | :--- |
| 权限 | admin 17 / hr 8 / editor 4 / reviewer 3 / viewer 7；viewer 写员工 403、editor 发布 403、reviewer 新建 403 |
| 内容 | 文章四态流转全通；非法流转（重复提交、已发布直接改、已下架再改、草稿直接发布）全部拒绝；乐观锁第二次提交被拒且库里 version+1；批量发布/下架对非目标状态整批拒绝 |
| 分类 | 3 层上限生效；父级设成子孙被拒（环检测）；同级重名被拒；有子级/有文章时删除被拒；停用分类不能挂文章 |
| 撤权即时性 | 清空 HR 权限 → 下次请求立即 403；恢复 → 立即 200 |
| 最后管理员 | 降级被拒：「这是最后一个管理员账号，不能取消其管理员角色」 |
| 薪资标准 | 18500→20000 后，补生成 2026-09 用 18500，生成 2026-12 用 20000；同月重复调薪只留 1 条 |
| 批量删除 | `DELETE /emps [11,12]` → 200，12→10 条 |
| 打码 | 日志中 `grep -c 123456` = 0 |
| XSS | `<img onerror>` 原样显示为文本 |
| 性能 | 查询 9–27 ms，写 24–54 ms；连续 60 次 0 失败；10 并发全 200（2026-11-29 复测） |
| 复检 | 2026-12-01：构建 + 7 个接口脚本 + 18 项界面用例全部通过（含新增 `verify_cms.sh`） |
| 复检2 | 2026-11-29：war 由 HEAD 重建并部署，与 11-25 结果逐项一致，无代码改动 |
| 演示数据 | 2026-12-02：新增 `sql/demo-data.sql`（只追加、固定 ID 段、可重复执行）。导入后部门 10 / 员工 48（在职 42）/ 分类 14（含三层分支）/ 文章 36（四态齐全）/ 考勤 612 / 薪资 110 / 审计 40+。配套 `scripts/load_demo.sh`、`scripts/reset_db.sh` 一键切换 |
| 测试解耦 | 2026-12-02：UI 回归改为**数据无关**——断言从「共 12 条」改成「界面数字 == 接口返回数字」（页面内 `fetch` 取参照值），种子基线与演示数据下均 18/18 通过；注册步骤兼容「账号已存在」；新增 `pagination_stress.py` 逐页翻到末页核对行数与页码 |
| 单测补充 | 2026-12-02：新增 `ContentDomainTest`（4 例：分类 3 层上限、环检测、文章状态机、乐观锁）、`SalaryRuleTest`（4 例：日薪四舍五入、空基数、缺勤+迟到早退组合、罚金与工资无关）、`AttendanceStatusTest`（3 例：四态推导、客户端状态被覆盖、矛盾输入被拒）；`SalaryGenerateTest`（2 例：标准+考勤串起来的完整生成、重复生成幂等）；`mvn test` 从 4 例增至 **17 例**全绿，并用变异检验确认用例真的会红 |
| 缺陷排查 | 2026-12-02：对抗性探测 40 余项（分页极值、超长字段、注入串、越界 ID、类型错配、并发发布、空月份）。查出并修复 3 处，另确认 2 处为设计取舍，详见下表 |
| 界面改版 | 2026-12-02：登录页纯视觉重做（`index.html` 的登录段落）。左栏品牌区改为常规企业登录页写法：大标题「企业级 CMS 内容管理系统」+ 一句说明 + 版权行，去掉功能清单；右栏层级改为「标识 + 产品名 → 登录」，输入框加内嵌图标与聚焦光环。id 与提交逻辑未动，界面用例 18/18 |
| 取消移动端 | 2026-12-02：按「只做网页端」的要求删除 `index.html` 全部 4 个 `@media` 断点（登录 940 / 薪资列 860 / 紧凑 1100 / 导航 760）与隐藏滚动条规则，改为 `body{min-width:1100px}`；删 `mobile_smoke.py`，`width_audit.py`、`login_visual.py` 收敛为桌面分辨率。1100–1920 五档零溢出，界面 18/18、接口 7 脚本全绿 |

**2026-12-02 缺陷排查结论**

| 现象 | 性质 | 处理 |
| :--- | :--- | :--- |
| `?page=abc` 把 `Failed to convert property value of type 'java.lang.String'...` 原样回给前端 | 真缺陷：泄露内部类名，且与路径变量的提示不一致 | `handleBind` 改走 `fieldMessage()`，绑定失败统一为 `参数格式不正确：page`；用例 X05 |
| `GET /salaries?month=2026-1` 静默返回空列表，而 `POST /salaries/generate?month=2026-1` 报错 | 真缺陷：同一参数两种口径，格式写错会被误读成「这个月没数据」 | 列表查询也走 `normalizeMonth`；用例 X06 |
| 删完末页数据后界面停在「第 2 / 1 页」且 0 行，需手动点上一页 | 真缺陷：分页越界未回落 | 新增 `fixPage()`，越界自动落到最后一页并重载，4 个分页视图接入 |
| `?size=100000` 是否无上限 | **非缺陷**：`MAX_SIZE=100` 已在服务层与 `EmpQueryDTO` 钳制，实测返回 `size=100` | 不动，仅记录 |
| 月度考勤汇总只含有考勤记录的员工（在职 10 人只出 6 条） | 设计取舍：汇总口径是「已录入天数」，不是「全月应出勤」 | 文档未写清，若被追问需口头说明；如需改为全员需连左连接 + 用例同步 |
| 并发发布同一篇 | 正常：一个 200、一个「只有待审的文章可以发布」，库里 version=2 | 无需处理 |
| **并发生成薪资**：8 个请求同时生成同一月份，7 个返回「请勿重复提交」或「系统繁忙」 | **真缺陷**：接口承诺幂等，并发下却报错。根因是 8 个事务同时向同一唯一索引插入，InnoDB 判死锁并回滚整个事务，捕获异常后继续执行也不在事务内 | 两处改动：① `DbLockMapper` 用 MySQL 命名锁 `GET_LOCK` 串行化同月的**生成与重算**（两者共用一把锁，锁随事务提交释放）；② 插入改 `INSERT IGNORE`，由唯一键兜底。复测 **8/8 返回 200**，42 条无重复；再测 4 个生成 + 4 个重算并发，同样 8/8 通过 |
| 手机宽度（390px）导航只露出 4 项 | **当时按缺陷修复，后按需求整体放弃移动端**：本工程定位桌面管理系统 | 先加 `@media (max-width:760px)` 两行换行；2026-12-02 晚些时候删除全部 4 个断点，改 `body{min-width:1100px}`，窄窗口整页横向滚动 |
| 无 CSRF 防护 | **真缺陷**：Cookie 鉴权下第三方页面可代发写请求 | 新增 `CsrfInterceptor`（Origin 同源校验，不同源 403）+ `META-INF/context.xml` 显式 `SameSite=Lax`；用例 X07–X09 |

### 5.2 未验证 / 存疑（必须知道）

- **界面已全量走查（2026-12-01）**：9 个视图逐页操作并留 18 张截图（`.workbuddy/ui-test/`），
  含分类树、文章状态机（草稿→待审→发布→下架→删除）、注册（默认只读、导航 7 项）。
  用例 `ui_regression.py` 稳定 18/18 通过。
- **渲染竞态已抑制（2026-12-01）**：SPA 没有路由与请求取消，连续快速切换视图时，上一个视图的请求
  返回后会写入已被替换的容器，抛 `Cannot set properties of null (setting 'innerHTML')`。
  已在 `api()` 旁注册 `unhandledrejection` 处理，**只忽略「消息同时含 null 与 innerHTML」这一类**，
  其余异常照常抛出；功能不受影响。没做逐视图 token 的原因写在代码注释里：要改 9 个 `load()`
  与 `catch`，收益只是消除一条本就该丢弃的渲染日志。
  `nav_stress.py` 连点 54 次切换实测 **pageerror = 0**。
- **控制台只剩一条预期报错**：未登录启动时 `GET /me` 返回 401 属会话探测的既定语义（接口文档与
  用例均断言 401），浏览器必然会记录该网络失败，无法从 JS 侧屏蔽，属正常现象。原先的
  `/favicon.ico` 404 已通过内联 SVG 图标消除（不新增文件）。
- **UI 回归脚本要求种子基线**：用例含固定条数断言，且第 16 步用固定账号 `uiqa01` 注册，
  跑前须重置数据库，否则重名会连锁污染后续 4 个步骤（脚本头部已注明）。
- **注册接口未做限流/验证码**：开放接口只用于演示注册流程；真实环境需要验证码与频率限制。
- **`openapi.yaml` 已补齐到 41 条路径 / 67 个操作**（内容管理、注册、月份查询都已录入），
  但尚未在 ApiFox 里实际导入验证；`api.md` 与实现一致。
- **`openapi.yaml` 已补齐到 41 条路径 / 67 个操作**（内容管理、注册、月份查询都已录入），
  但尚未在 ApiFox 里实际导入验证；`api.md` 与实现一致。

- **`scripts/verify_all.sh` 的 T07 已改为按实际语义断言**（状态由服务端推导，客户端传值被忽略），
  并加了 T11 清理该条考勤，脚本可反复执行；`verify_perm2.sh` 已改为自建临时账号/角色，不再删 `hr01` 与 HR 角色。
- ApiFox 未录入（只能提供 `openapi.yaml`）。

---

## 六、按评分表的完成度（官方 20 分制，我的估算）

| 维度 | 满分 | 估计 | 主要缺口 |
| :--- | :-: | :-: | :--- |
| 一 架构与数据库 | 4 | 2.0 | 需求分析文档、ER 图、业务流程图 |
| 二 核心功能 | 6 | 2.6 | **分类管理 0、文章管理 0**（CMS 域）；注册缺失 |
| 三 进阶拓展 | 4 | 3.3 | ApiFox 未录；SQL 优化缺量化数据 |
| 四 代码规范 | 3 | 3.0 | — |
| 五 AI 应用 | 2 | 0.5 | 无 AI 交互记录目录 |
| 六 文档与部署 | 1 | 0.5 | 结题报告未写 |
| **合计** | **20** | **≈11.9** | |

> 估算依据是评分表逐条对照，非官方评分。补完下列 1–3 项约可到 14；再做 CMS 模块可到 16–17。

---

## 七、待办（按性价比排序）

### 7.1 不依赖外部确认、收益确定

1. **需求分析文档**（1 分）——写清核心业务场景。若走 CMS 域，需按文章/分类/审核写；若 EMP 域，按员工全生命周期写。
2. **ER 图 + 业务流程图**（1 分）——我无法可靠自检图片渲染，建议用 draw.io 按 `docs/architecture.md` 的 ASCII 拓扑重画。
3. **AI 交互记录目录**（1 分）——需用户导出本会话记录，我负责整理成 `docs/ai-log/`。
4. **结题报告**（0.5 分）——六节中五节可写，AI 使用记录需本人补。

### 7.2 代码侧剩余

| 项 | 分值 | 说明 |
| :--- | :-: | :--- |
| 注册（`POST /register` → 默认 VIEWER） | 0.2 | 需新增开放接口，注意限流与默认权限 |
| 分类管理（多级 `parent_id`、排序、启停） | 1.5 | CMS 域 |
| 文章管理（草稿→待审→发布→下架 + 批量发布/下架 + 检索） | 1.5 | CMS 域 |

### 7.3 建议顺序

```text
先问一句：评分表的 CMS 域能否用 EMP 替代？
  能 → 只补文档（第 7.1 节），代码到此为止
  不能 → 先补文档，再做分类/文章（约 2 天），最后补注册
```

---

## 八、接手前的环境自检清单

```bash
# 1. 容器在跑
docker ps | grep dev-mysql

# 2. 库有数据
docker exec -i dev-mysql mysql -uroot -p123456 -N -e \
  "select concat((select count(*) from ssm_emp.emp),'/',(select count(*) from ssm_emp.role));"

# 3. 服务在跑
curl -s http://127.0.0.1:8080/health

# 4. 能登录
curl -s -c /tmp/c -X POST http://127.0.0.1:8080/login \
  -H 'Content-Type: application/json' -d '{"username":"admin","password":"123456"}'
curl -s -b /tmp/c http://127.0.0.1:8080/me

# 5. 跑一遍主回归
bash scripts/verify_all.sh
```

---

## 九、这个会话踩过的坑（新对话不要再踩）

| 坑 | 规避方式 |
| :--- | :--- |
| 用 `nohup ... &` 起 Tomcat，命令结束进程就被杀 | 用后台任务方式启动（本会话用 `run_in_background`） |
| `mvn clean compile` 会删掉 war，导致部署后首页 404 | 部署前必须 `clean package`，并确认 `target/*.war` 存在 |
| 用 `sed`/`python` 批量改 Markdown，反引号被 shell 当命令执行，文件被改坏 | 改文档一律用编辑工具；必须用脚本时避免反引号，改完立刻 diff |
| 原生 `confirm()` 阻塞页面，自动化工具全部超时 | 已改自定义 `<dialog>`，不要再引入 `alert/confirm` |
| `init.sql` 加外键后 `DROP TABLE` 顺序报 3730 | 脚本首尾已加 `SET FOREIGN_KEY_CHECKS=0/1`，保持幂等 |
| 删账号撞 `user_role` 外键，报「系统繁忙」 | 已在 `UserServiceImpl.remove` 里先清关联；全局也补了 `DataIntegrityViolationException` 处理 |
| 浏览器自动化时好时坏 | 关键改动同时留接口层证据；不要只依赖截图 |

---

## 十、给下一个对话的开场提示（可直接粘贴）

> 接手一个 SSM 课程项目，仓库在 `~/projects/ssm-emp-mis`（Windows 侧 `\\wsl.localhost\Ubuntu-26.04\home\wx\projects\ssm-emp-mis`），
> 先读仓库根目录的 `HANDOFF.md`，再读 `README.md`、`docs/architecture.md`。
> 当前 47 接口 / 11 表 / 91 用例 / CI 通过，HEAD 以 `git log -1` 为准。
> 待办是：文档（需求分析、ER 图、AI 记录、结题报告）与 CMS 域的分类/文章模块；
> 关键未决问题是「评分表的 CMS 要求能否用 EMP 业务域替代」。
> 不要引入 Spring Boot。
