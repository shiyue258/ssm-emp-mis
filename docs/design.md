# 设计图

本文件用 Mermaid 绘制，GitHub 与 VS Code（装 Markdown Preview Mermaid 插件）可直接渲染。
四张图对应评分表的「项目架构图、数据库 E-R 图、业务流程图」：架构、数据模型、状态流转、数据流。

---

## 一、系统架构

请求从浏览器到数据库的完整路径。注意两个容易画错的地方：拦截器在 DispatcherServlet **之后**、
Controller 调用**之前**；切面织入的是 Controller 方法，因此权限切面晚于参数校验——这正是加了
`PermissionInterceptor` 的原因。

```mermaid
flowchart TB
    subgraph Client["浏览器（单页，零外部依赖）"]
        UI["index.html<br/>9 个视图 + 注册"]
    end

    subgraph Tomcat["Tomcat 9（servlet 容器）"]
        Filter["CharacterEncodingFilter<br/>UTF-8"]
        DS["DispatcherServlet<br/>上下文路径 /"]
        LI["LoginInterceptor<br/>未登录 → 401"]
        PI["PermissionInterceptor<br/>参数解析前鉴权 → 403"]
        subgraph MVC["SpringMVC 子容器"]
            C["Controller 层<br/>11 个控制器 / 67 个接口"]
            A1["WebLogAspect<br/>请求日志（口令打码）"]
            A2["PermissionAspect<br/>鉴权兜底"]
            A3["AuditAspect<br/>写操作审计"]
        end
        subgraph Root["Spring 根容器"]
            S["Service 层<br/>事务边界"]
            M["Mapper 层<br/>MyBatis-Plus BaseMapper"]
            P["Druid 连接池"]
        end
    end

    DB[("MySQL 8.0<br/>ssm_emp / 13 张表")]

    UI -->|"fetch + JSESSIONID"| Filter --> DS --> LI --> PI --> C
    C -.->|"方法调用被织入"| A1
    C -.-> A2
    C -.-> A3
    C --> S --> M --> P --> DB
```

要点：

- **父子容器**：Controller 与切面必须在子容器，Service/Mapper 在根容器；切面若留在根容器会「注册成功但不执行」。
- **权限两道**：`PermissionInterceptor` 在参数解析前拒绝，`PermissionAspect` 兜底；同一请求用 request 标记避免重复查库。

---

## 二、数据库 E-R

13 张表。实线为真实外键（共 6 条），虚线为逻辑关联——`emp.dept` 存的是部门名称、
`attendance` / `salary_record` 只存 `emp_id` 而没有建外键，这是当初为了不改动既有接口做的取舍。

```mermaid
erDiagram
    dept ||..o{ emp : "按名称关联（无外键）"
    emp ||..o{ attendance : "emp_id（无外键）"
    emp ||..o{ salary_record : "emp_id（无外键）"
    emp ||--o{ salary_standard : "emp_id"

    sys_user ||--o{ user_role : "FK"
    role ||--o{ user_role : "FK"
    role ||--o{ role_permission : "FK"
    permission ||--o{ role_permission : "FK"

    category ||--o{ category : "parent_id 自引用 FK"
    category ||--o{ article : "FK"

    emp {
        int emp_id PK
        varchar emp_name
        varchar dept "部门名称"
        decimal salary
        tinyint status "在职/离职"
        tinyint deleted "逻辑删除"
    }
    dept {
        int dept_id PK
        varchar dept_name UK
        tinyint status
    }
    sys_user {
        int user_id PK
        varchar username UK
        varchar password_hash "SHA-256"
        tinyint status
    }
    role {
        int role_id PK
        varchar role_code UK
    }
    permission {
        int perm_id PK
        varchar perm_code UK "如 art:write"
    }
    user_role {
        int user_id PK,FK
        int role_id PK,FK
    }
    role_permission {
        int role_id PK,FK
        int perm_id PK,FK
    }
    attendance {
        int att_id PK
        int emp_id
        date work_date
        tinyint status "推导"
    }
    salary_record {
        int record_id PK
        int emp_id
        char month "YYYY-MM"
        decimal total
        tinyint status "待发/已发"
    }
    salary_standard {
        int std_id PK
        int emp_id FK
        decimal base
        date effective_from
    }
    category {
        int category_id PK
        int parent_id FK "NULL=根"
        varchar category_name
        int sort_no
        tinyint status
    }
    article {
        int article_id PK
        varchar title
        int category_id FK
        varchar author
        tinyint status "0/1/2/3"
        int version "乐观锁"
        tinyint deleted
    }
    op_log {
        bigint log_id PK
        varchar operator
        varchar action
        varchar target
        tinyint result
    }
```

唯一键与索引（摘要）：`emp` 无业务唯一键，靠 `deleted` 逻辑删除；考勤 `(emp_id, work_date)`、
薪资 `(emp_id, month)`、标准 `(emp_id, effective_from)` 三组联合唯一键承担幂等；分类
`(parent_id, category_name)` 唯一，但 **NULL 不参与比较**，所以根层同名由服务层预检查。

---

## 三、文章状态机

四态单向流转，非法流转一律拒绝。发布与下架需要 `art:audit`，编辑与提交只需要 `art:write`。

```mermaid
stateDiagram-v2
    [*] --> 草稿 : 新建
    草稿 --> 待审 : submit（art:write）
    待审 --> 已发布 : publish（art:audit，写 publishTime）
    已发布 --> 已下架 : offline（art:audit）
    草稿 --> [*] : 删除（逻辑）
    待审 --> [*] : 删除（逻辑）
    已下架 --> [*] : 删除（逻辑）
    已发布 --> 已发布 : 编辑被拒绝（需先下架）
    已下架 --> 已下架 : 编辑被拒绝（新建草稿）
```

两条并发规则写在服务层：

1. 流转用 `UPDATE ... WHERE status = 期望值`，影响行数为 0 即代表状态已被他人改动；
2. 编辑用 `@Version` 乐观锁，版本不匹配返回「该文章已被他人修改，请刷新后重试」。

---

## 四、考勤 → 薪资的数据流

薪资不由人手工填基数，而是「标准表取基数 + 当月考勤算扣款」。这条链路决定了
`salary_standard` 必须按生效日期留存历史，否则补生成历史月份会用错基数。

```mermaid
flowchart LR
    E["emp<br/>在职员工"] -->|"入职日写初始标准"| STD["salary_standard<br/>emp_id + effective_from"]
    A["attendance<br/>当月打卡"] -->|"状态推导<br/>正常/迟到/早退/缺勤"| D["SalaryRule<br/>日薪 = base / 21.75<br/>缺勤按日扣、迟到早退按次扣"]
    STD -->|"取当月生效基数"| G["按月生成<br/>幂等：已存在即跳过"]
    D --> G
    G --> R["salary_record<br/>待发放"]
    R -->|"发放"| P["已发放（锁定）"]
    R -->|"补录考勤后"| RC["重算<br/>只动待发放"]
    RC --> R
```

---

## 五、权限模型

`user → user_role → role → role_permission → permission`，四个关联表加两个主表。
权限点编码与 `@RequirePermission` 的取值一一对应，前端只用 `/me` 返回的集合隐藏入口。

```mermaid
flowchart LR
    U["sys_user"] -->|user_role| R["role"]
    R -->|role_permission| P["permission<br/>emp:read / art:audit ..."]
    P -->|"@RequirePermission"| API["接口方法"]
    API --> I["PermissionInterceptor<br/>参数解析前"]
    API --> AS["PermissionAspect<br/>兜底"]
```

五个内置角色：`ADMIN`（17 全量）、`HR`（8）、`EDITOR`（4）、`REVIEWER`（3）、`VIEWER`（7 只读）。
撤权即时生效——权限每次查库，不缓存进会话。
