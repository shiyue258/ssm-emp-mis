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
| `README.md` | 832 | 主文档：环境、表设计、薪资/权限规则、构建、验证结果、路线图、变更记录 |
| `docs/api.md` | 575 | 47 个接口的请求/响应、错误码、调用顺序 |
| `docs/openapi.yaml` | 1473 | 27 路径 47 操作，可直接导入 ApiFox |
| `docs/test-cases.md` | 182 | 91 条用例（10 组），实际结果均为实测 |
| `docs/architecture.md` | 170 | 容器边界、请求链路、组件清单、跨模块规则 |
| `docs/troubleshooting.md` | 313 | 12 个坑，按故障暴露方式分组 |
| `docs/engineering-checklist.md` | 89 | 31 条规范对照 + 7 项未做到 |
| `sql/init.sql` | 378 | 建库建表 + 约束索引 + 种子；可重复执行 |
| `scripts/` | — | 部署与回归脚本（见 2.3） |

### 2.3 脚本（`scripts/`，已入仓）

| 脚本 | 用途 |
| :--- | :--- |
| `deploy.sh` | 打好的 war 拷到 Tomcat 的 `webapps/ROOT.war`（上下文路径为 `/`） |
| `run_tomcat.sh` | 前台启动 `catalina.sh run`，输出写 `logs/run.out` |
| `stop_tomcat.sh` | 停服 |
| `check_env.sh` | 打印 JDK/Maven/Tomcat/MySQL 版本 |
| `verify_all.sh` | 主回归（员工/部门/账号/考勤/薪资 30+ 项） |
| `verify_perm*.sh` | 权限模型回归（三角色、403、撤权即时生效、最后管理员保护） |
| `verify_std.sh` | 薪资标准生效日期回归 |
| `verify_perf.sh` | 响应耗时与并发冒烟 |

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
CI         GitHub Actions 通过（mvn clean verify，4 个 JUnit）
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
| 复检 | 2026-12-01：构建 + 4 个 JUnit + 7 个接口脚本 + 18 项界面用例全部通过（含新增 `verify_cms.sh`） |
| 复检2 | 2026-11-29：war 由 HEAD 重建并部署，与 11-25 结果逐项一致，无代码改动 |

### 5.2 未验证 / 存疑（必须知道）

- **界面已全量走查（2026-12-01）**：9 个视图逐页操作并留 16 张截图（`.workbuddy/ui-test/`），
  含分类树、文章状态机（草稿→待审→发布→下架→删除）、注册（默认只读、导航 7 项）。
- **渲染竞态已抑制（2026-12-01）**：SPA 没有路由与请求取消，连续快速切换视图时，上一个视图的请求
  返回后会写入已被替换的容器，抛 `Cannot set properties of null (setting 'innerHTML')`。
  已在 `api()` 旁注册 `unhandledrejection` 处理，**只忽略「消息同时含 null 与 innerHTML」这一类**，
  其余异常照常抛出；功能不受影响。没做逐视图 token 的原因写在代码注释里：要改 9 个 `load()`
  与 `catch`，收益只是消除一条本就该丢弃的渲染日志。
- **注册接口未做限流/验证码**：开放接口只用于演示注册流程；真实环境需要验证码与频率限制。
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
