# ssm-emp-mis

基于 **Spring 5.3 + SpringMVC 5.3 + MyBatis-Plus 3.5** 全注解整合（无 `web.xml`）的企业级 CMS 内容管理与后台运营系统，打包为标准 `war` 部署于 Tomcat 9，数据层使用 MySQL 8.0，内置零依赖单页管理界面。

`JDK 17` · `Spring 5.3.31` · `MyBatis-Plus 3.5.3.1` · `MySQL 8.0` · `Tomcat 9` · `13 Tables` · `67 APIs`

## 核心功能

系统覆盖身份权限、内容管理、组织运营与审计监控 4 个业务域（11 个子模块，67 个 REST 接口）：

| 业务域 | 模块 | 核心能力 |
| :--- | :--- | :--- |
| **身份与权限** | 认证与会话 | Session 登录、SHA-256 口令摘要、自助注册（默认绑定 `VIEWER`） |
| | 账号与 RBAC | 5 类角色 / 17 项权限点动态分配，撤权即时生效，保护最后一个管理员 |
| **内容管理** | 多级分类树 | 最多 3 层树形结构，同级重名与父级成环校验，存在子节点或文章拒绝删除 |
| | 文章生命周期 | 草稿 → 待审 → 已发布 → 已下架四态流转、`@Version` 乐观锁、批量发布/下架 |
| **组织运营** | 员工与部门 | 多条件模糊分页、白名单排序、逻辑删除；部门改名事务级联同步员工所属部门 |
| | 考勤与薪资 | 打卡时间自动推导考勤状态；按生效日期取薪资标准、考勤扣款联动、按月并发生成与发放锁定 |
| **运维与审计** | 健康检查与审计 | `/health` 与 `/health/db` 探针；`AuditAspect` 独立事务（`REQUIRES_NEW`）记录全部写操作 |

## 快速开始

### 环境要求

- JDK 17+（`maven.compiler.release=17`）
- Maven 3.9+
- MySQL 8.0+（默认库名 `ssm_emp`，连接配置见 `src/main/resources/jdbc.properties`）
- Apache Tomcat 9.0.x（`javax.servlet` 4.0）

### 1. 初始化数据库

```bash
# 导入基线表结构（13 表 / 6 外键）与种子数据，显式指定 utf8mb4 避免中文乱码
mysql --default-character-set=utf8mb4 -uroot -p123456 < sql/init.sql

# （可选）导入扩展演示数据（48 员工 / 10 部门 / 14 分类 / 36 文章 / 612 考勤 / 110 薪资）
mysql --default-character-set=utf8mb4 -uroot -p123456 < sql/demo-data.sql
```

> 使用本地 Docker 容器 `dev-mysql` 时，也可直接运行 `bash scripts/reset_db.sh` 与 `bash scripts/load_demo.sh`。

### 2. 编译打包与部署

```bash
# 运行全部单元测试并打包 target/ssm-emp-mis.war
mvn -B clean package

# 部署为 Tomcat ROOT 应用（上下文路径 /）
cp target/ssm-emp-mis.war "$CATALINA_HOME/webapps/ROOT.war"
```

启动 Tomcat 后验证探针：

```bash
curl -s http://localhost:8080/health      # {"code":200,"message":"success","data":"UP"}
curl -s http://localhost:8080/health/db   # {"code":200,"message":"success","data":48}（基线库为 12）
```

### 3. 登录后台与接口调试

浏览器访问 `http://localhost:8080/` 即可使用管理后台。内置 5 个角色的演示账号（初始口令均为 `123456`）：

| 账号 | 角色 | 权限范围 |
| :--- | :--- | :--- |
| `admin` | `ADMIN` | 全部 17 项权限点 |
| `hr01` | `HR` | 员工、部门、考勤、薪资 8 项读写权限 |
| `editor01` | `EDITOR` | 分类与文章维护、提交审核（4 项，无发布权限） |
| `reviewer01` | `REVIEWER` | 内容只读 + 文章发布/下架审核（3 项） |
| `viewer01` | `VIEWER` | 全模块只读查询（7 项，自助注册默认角色） |

接口调试可将 [docs/openapi.yaml](docs/openapi.yaml) 直接导入 Apifox，前置 URL 设为 `http://localhost:8080`（先调 `POST /login` 获取 `JSESSIONID`）。统一返回格式为 `{"code": 200, "message": "success", "data": ...}`：未登录返回 HTTP `401`，无权限或跨站校验失败返回 `403`，参数类型错误返回 `400`，业务规则失败返回 HTTP `200` + `code=500`。

## 技术栈与设计要点

- **技术选型**：Spring 5.3.31 / SpringMVC 5.3.31 · MyBatis-Plus 3.5.3.1 / Druid 1.2.20 · Hibernate Validator 6.2.5 / Jackson 2.15.3 · SLF4J + reload4j · JUnit 4.13.2 · 原生 HTML5/Fetch 单页前端。
- **父子容器隔离**：`SpringConfig` 根容器显式排除 `@Controller`、`aspect`、`interceptor` 与 `SpringMvcConfig`，避免纯容器测试期误扫 `@EnableWebMvc`。
- **先鉴权、后验参**：`PermissionInterceptor` 位于参数绑定之前，越权请求直接返回 `403`，不触发 `@Valid` 泄露字段校验规则；通过后写入请求标记，`PermissionAspect` 兜底且跳过重复查库。
- **考勤汇总 N+1 消除**：由循环逐条查员工改写为「当月考勤明细 + `emp_id IN (...)` 批量查姓名 + 内存聚合」，恒定 2 条业务 SQL。
- **同月并发薪资一致性**：生成与重算共用 MySQL 命名锁 `GET_LOCK('salary:month:YYYY-MM')`（`finally` 释放），配合唯一键 `(emp_id, month)` 与 `INSERT IGNORE` 兜底幂等，消除并发死锁与重复入账。

## 测试与性能基准

```bash
mvn -B test                       # 17 个 JUnit 单元/集成测试
bash scripts/verify_all.sh        # 核心接口自动化回归
bash scripts/verify_load.sh 50 20 # 50 并发读 + 8 并发薪资生成压测（压测数据自动清理）
bash scripts/verify_perf.sh       # 主要接口响应耗时采样
```

实测结果（Tomcat 9 + JDK 17 + MySQL 8.0）：

| 验证项 | 实测结果 |
| :--- | :--- |
| JUnit 单元与集成测试 | 5 个测试类共 17 个用例全部通过（`BUILD SUCCESS`） |
| 接口功能回归 | 11 组共 110 条用例通过；Apifox 核心场景 6/6 通过（平均 87 ms） |
| 50 并发读（1000 次 `/emps`） | 0 失败，总耗时 3.53 s（~283 req/s），P50 `146.6 ms` / P95 `258.9 ms` / P99 `308.2 ms` |
| 8 并发薪资生成 | 8/8 返回 `200`，在职 42 人写入 42 条，重复 `0` 条 |
| 考勤汇总 N+1 优化（204 条明细） | 205 SQL（`322 ms`）→ **2 SQL（`6 ms`）** |

## 项目结构

```text
ssm-emp-mis/
├── pom.xml                           # Maven 构建配置（依赖版本集中管理）
├── sql/
│   ├── init.sql                      # 13 张表结构、6 条外键与基线种子数据
│   └── demo-data.sql                 # 可选扩展演示数据
├── docs/                             # 架构、接口、OpenAPI 契约、用例与排错文档
├── scripts/                          # 数据库重置、部署、回归与压测脚本
└── src/
    ├── main/
    │   ├── java/com/lab/emp/
    │   │   ├── config/               # 全注解容器配置与 MyBatis-Plus 自动填充
    │   │   ├── interceptor/          # Login(401) -> Csrf(403) -> Permission(403)
    │   │   ├── aspect/               # 请求日志、AOP 鉴权兜底、写操作审计
    │   │   ├── controller/           # 11 个 REST Controller
    │   │   ├── service/              # 业务接口与 @Transactional 实现
    │   │   ├── mapper/               # 13 个业务 Mapper + DbLockMapper
    │   │   ├── entity/ & dto/        # 领域实体与请求/响应传输对象
    │   │   └── common/               # 统一返回、全局异常处理、密码摘要与规则工具
    │   ├── resources/                # jdbc.properties / log4j.properties
    │   └── webapp/                   # 单页管理后台 index.html 与 context.xml
    └── test/java/com/lab/emp/        # 薪资、考勤、内容域与声明式事务测试用例
```

## 相关文档

| 文档 | 说明 |
| :--- | :--- |
| [docs/architecture.md](docs/architecture.md) | 系统架构、父子容器隔离与请求链路设计 |
| [docs/api.md](docs/api.md) | 67 个 REST 接口详细说明 |
| [docs/openapi.yaml](docs/openapi.yaml) | OpenAPI 3.0.3 契约（可直接导入 Apifox） |
| [docs/test-cases.md](docs/test-cases.md) | 11 组共 110 条接口用例与实测记录 |
| [docs/troubleshooting.md](docs/troubleshooting.md) | 装配、部署、编码与并发常见故障排查 |
