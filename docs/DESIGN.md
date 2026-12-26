# Schedule Admin 整体架构设计与技术实现方案

> **适用技术基线**：Java 21+（编译目标 `--release 21`，兼容 JDK 21/25 运行） · Spring Boot 4.2.x (Spring Framework 7.x) · db-scheduler 17.2.x · Vue 3 / Vben Admin 5.x (TDesign Vue Next) · Gradle 9.x
>
> **定位**：面向 Spring Boot 4.x 项目的嵌入式分布式定时任务调度与可视化管理组件。业务项目仅需引入 `schedule-admin-starter` 一个依赖，即可获得基于 `db-scheduler` 的蓝图任务自动发现、动态 Cron 实例管理、手动触发、执行日志审计、多渠道状态预警（钉钉/Webhook）及开箱即用的内嵌 Web 管理控制台。

---

## 1. 架构审查与核心设计原则

### 1.1 现状审查结论摘要

针对当前工程骨架，以下是需要优先修正的工程与架构问题（详细改造方案见第 9 章）：

| 维度 | 现状问题 | 优化目标 |
| :--- | :--- | :--- |
| **Gradle 插件配置** | 根 `build.gradle` 在 `subprojects` 中全局应用了 `org.springframework.boot` 插件，且全局强制引入了 `spring-boot-devtools` | 仅 `schedule-admin-example` 应用 Boot 插件与 `developmentOnly` devtools；`core` 与 `starter` 作为纯 `java-library` 打包发布，避免生成不可依赖的 `bootJar` 及污染宿主类加载器 |
| **模块依赖关系** | `starter` 未依赖 `core` 和 `db-scheduler-spring-boot-4-starter`；`example` 未依赖 `starter`；`core/starter` 硬编码了 `mysql-connector-j`、`commons-pool2` 和完整 `spring-boot-starter-web`（绑死 Tomcat） | 建立清晰的单向依赖链 `example -> starter -> core`；去除 `core/starter` 中的数据库驱动与冗余池依赖；Web 依赖不绑定具体 Servlet 容器 |
| **JDK 版本基线** | `gradle.properties` 中写死 `project_jdk=25` | 确定将 `core` 与 `starter` 编译目标降级为 **Java 21**（`--release 21`），全面兼容 JDK 21/25 的 Spring Boot 4.x 宿主项目 |
| **db-scheduler 17.x 适配** | 参考项目中的 `DbSchedulerCustomizer` 与 Jackson 2 在 17.x / Boot 4 下已废弃或不兼容 | 全面使用 `db-scheduler 17.x` 的 `DbSchedulerOverrides`、`Jackson3Serializer`（基于 Jackson 3 `JsonMapper`）和 `SchedulerListener` |
| **数据访问层选型** | 旧项目 `momo-task-service` 强绑定 JPA + QueryDSL | Starter 严禁引入 ORM 框架，统一使用 Spring 7 内置 `JdbcClient` / `JdbcTemplate`，零侵入兼容宿主 MyBatis / JPA / JDBC；同时提供 MySQL / PostgreSQL / H2 建表 SQL 与可选自动初始化开关（默认关闭，`example` 开启） |
| **前端工程体量** | `schedule-admin-frontend` 整仓引入了 `vue-vben-admin` 5 套 UI 框架与文档站，构建极重且打包体积过大 | 裁剪为单一 **TDesign Vue Next (`web-tdesign`)** 应用，删除其余 4 套 UI 模板及无关目录；采用 `base: './'` + Hash 路由 + 动态 `runtime-config.js` 解决任意 `context-path` 挂载问题 |

### 1.2 核心设计原则

1. **单依赖零侵入接入**：业务方仅需引入 `schedule-admin-starter`，零实体扫描冲突、零容器冲突、零 Spring Security 强绑定。
2. **原生引擎能力最大化**：完全复用 `db-scheduler` 的数据库乐观锁、集群抢占、心跳检测、死任务恢复（Dead Execution）与失败退避机制，不重复造分布式锁轮子。
3. **动态调度与静态任务共存**：既支持自动发现并纳管业务方已有的原生 `RecurringTask` / `OneTimeTask`，又提供极简的动态 Cron 蓝图任务模型（基于 `RecurringTaskWithPersistentSchedule` + 配置元数据表），支持暂停、恢复、在线改 Cron 与参数。
4. **可观测与高可用解耦**：执行日志记录与预警发送均通过 `SchedulerListener` 异步解耦，配合有界队列与背压策略，绝不阻塞调度主链路。

---

## 2. 总体架构与模块划分

### 2.1 四模块架构定位

维持 **4 模块结构**，职责边界清晰、不过度拆分：

```mermaid
flowchart TB
    subgraph Build["构建与发布产物"]
        FE["schedule-admin-frontend\n(精简版 Vben Admin Vue3 源码)"]
        CORE["schedule-admin-core\n(纯后端核心库：扫描/调度/日志/告警/鉴权/API)"]
        STARTER["schedule-admin-starter\n(Spring Boot 4 自动配置 + 打包内嵌前端静态资源)"]
        EXAMPLE["schedule-admin-example\n(集成示例工程：演示各类任务与配置)"]
    end

    FE -- "Gradle 构建任务复制 dist\n至 META-INF/resources/schedule-admin" --> STARTER
    STARTER -- "api 传递依赖" --> CORE
    STARTER -- "api 传递依赖" --> DBS["db-scheduler-spring-boot-4-starter:17.2.0"]
    EXAMPLE -- "implementation 仅引入单依赖" --> STARTER
```

各模块具体职责说明：

1. **`schedule-admin-core`（核心功能模块）**
   - **蓝图扫描与元数据注册**：扫描所有 `Task<?>` Bean 与 `@TaskMeta` 元信息，区分任务类型与可操作能力。
   - **动态任务抽象**：提供 `DynamicTaskData`（实现 `ScheduleAndData`）及 `ScheduleAdminTasks` 建造者工具，支持动态 Cron、时区与 JSON 业务参数。
   - **调度编排服务**：封装 `Scheduler` / `SchedulerClient`，协同 `scheduled_tasks` 表与 `schedule_admin_job_config` 表实现增删改查、启用/停用、Cron 表达式校验与未来执行时间预测、立即触发。
   - **执行日志引擎**：基于 `AbstractSchedulerListener` 监听执行开始/完成/死任务事件，使用 Snowflake ID 异步批量/单条持久化，内置日志定时清理任务。
   - **预警通知引擎**：基于策略模式抽象 `AlertNotifier`，内置钉钉机器人（支持加签 Secret 与 `@` 提醒）和通用 Webhook，支持连续失败阈值、死任务、超时告警、恢复通知及冷却防风暴。
   - **轻量化鉴权**：独立 Servlet Filter + 无状态 HMAC-SHA256 Token 签发与 AK/SK 校验，不强依赖 Spring Security。
   - **管理端 REST API**：提供统一的后端接口控制器，**不包含前端静态产物**。

2. **`schedule-admin-starter`（Spring Boot 4 快速集成模块）**
   - 聚合传递依赖 `schedule-admin-core` 与 `db-scheduler-spring-boot-4-starter`。
   - 提供 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 标准自动装配入口。
   - 提供 `ScheduleAdminProperties` 统一配置属性绑定（配合 `spring-boot-configuration-processor` 生成 IDE 智能提示）。
   - 配置 `DbSchedulerOverrides`（默认启用 `Jackson3Serializer`，并在开启虚拟线程时自动适配 `Executors.newVirtualThreadPerTaskExecutor()`）。
   - 承载 `schedule-admin-frontend` 构建后的静态资源，配置资源映射、入口重定向及动态 `runtime-config.js` 下发。

3. **`schedule-admin-frontend`（前端管理界面源码模块）**
   - 基于裁剪后的 `vue-vben-admin`（仅保留 `apps/web-tdesign` / TDesign Vue Next），独立维护开发、调试与构建。
   - 通过 Gradle 任务自动集成到 `schedule-admin-starter` 的资源打包流程中（提供 `-PskipFrontend=true` 开关供后端日常开发提速）。

4. **`schedule-admin-example`（集成示例与端到端验证模块）**
   - 唯一应用 `org.springframework.boot` 插件的模块。
   - 仅引入 `schedule-admin-starter`、数据库驱动（如 H2 / MySQL）与 Web Starter，演示动态 Cron 蓝图任务、静态周期任务、一次性任务、异常重试告警、AK/SK 登录的完整运行效果。

### 2.2 系统分层与运行时交互

```mermaid
flowchart LR
    User["运维/开发人员浏览器"] --> UI["内嵌 Vben 管理页面\n/{ctx}/schedule-admin/"]
    UI -- "X-Schedule-Token / AK-SK" --> Filter["ScheduleAdminAuthFilter"]
    Filter --> API["REST Controllers\n/{ctx}/schedule-admin/api/**"]

    API --> BlueprintSvc["TaskBlueprintService\n(扫描 Task Bean)"]
    API --> JobMgrSvc["JobInstanceService\n(动态 Cron / 启停 / 立即触发)"]
    API --> LogQuerySvc["ExecutionLogService\n(日志检索与统计)"]
    API --> AlertCfgSvc["AlertConfigService\n(通道管理与测试)"]

    JobMgrSvc --> ConfigRepo[("schedule_admin_job_config")]
    JobMgrSvc --> Scheduler["db-scheduler Scheduler"]
    Scheduler <--> NativeTable[("scheduled_tasks")]

    Scheduler -- "生命周期回调" --> Listener["CompositeSchedulerListener"]
    Listener -- "异步有界队列" --> LogWriter["ExecutionLogWriter"]
    Listener -- "异步有界队列" --> AlertEngine["AlertDispatcher"]

    LogWriter --> LogTable[("schedule_admin_execution_log")]
    AlertEngine --> AlertChannelTable[("schedule_admin_alert_channel")]
    AlertEngine --> DingTalk["钉钉机器人 / Webhook / SPI"]
```

---

## 3. 核心业务功能规划

### 3.1 任务蓝图自动扫描（Task Blueprints）

业务代码定义 `db-scheduler` 的 `Task<?>` Bean，无需手工在数据库中注册任务代码表，系统启动时自动扫描并分类识别：

| 蓝图类型枚举 | 识别规则 | 典型场景 | 管理界面支持的操作 |
| :--- | :--- | :--- | :--- |
| `DYNAMIC_RECURRING` | `RecurringTaskWithPersistentSchedule<DynamicTaskData>`（或使用 `ScheduleAdminTasks.dynamicTask(...)` 定义） | 需在页面上动态配置多个不同 Cron、不同参数的定时作业（如多数据源 ETL、分租户同步） | 新建实例、修改 Cron/参数、启用/停用、删除实例、立即触发、查看日志 |
| `PERSISTENT_CUSTOM` | 用户自定义的 `RecurringTaskWithPersistentSchedule<?>`（非 `DynamicTaskData`） | 业务已自建自定义 `ScheduleAndData` 类型 | 查看运行实例、立即触发、取消、查看日志（参数只读展示） |
| `STATIC_RECURRING` | `RecurringTask<?>` | 代码固定频率的系统巡检、缓存刷新 | 查看状态、立即触发一次、查看日志（不可在线改 Cron） |
| `ONE_TIME` | `OneTimeTask<?>` | 延迟任务、补偿任务、一次性异步作业 | 查看待执行实例、立即触发/取消、查看日志（可选支持手动提交实例） |
| `CUSTOM` | `CustomTask<?>` | 自定义完成策略的复杂状态机任务 | 查看状态、立即触发、取消、查看日志 |

**可选元数据增强注解 `@TaskMeta`**：

```java
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface TaskMeta {
    String displayName() default "";     // 中文显示名称
    String group() default "default";    // 任务分组
    String description() default "";     // 业务说明
    String paramExample() default "";    // 参数 JSON 模板示例，便于 UI 填充
}
```

> 即使业务方完全不加 `@TaskMeta`，仅声明标准的 `db-scheduler` Bean，也会被完整扫描并展示（默认以 `task.getName()` 作为名称）。

### 3.2 动态任务实例管理（Job Instances）

针对 `DYNAMIC_RECURRING` 蓝图，支持“一蓝图多实例”全生命周期管理：

1. **创建与编辑实例**：
   - 填写实例 ID（`taskInstance`，如 `sync-tenant-001`）、实例中文名、Cron 表达式、时区（默认 `Asia/Shanghai`）、任务参数（JSON 文本，UI 带格式校验）、备注。
   - **Cron 表达式实时校验与预览**：调用后端 `/api/cron/preview` 接口，严格采用 `db-scheduler` 内置的 `CronSchedule` 解析器计算并展示**未来 5 次预计触发时间**，杜绝“前端校验通过但后端解析语法不一致”的问题（注意：`db-scheduler` 默认使用 Spring Cron 6 位表达式 `秒 分 时 日 月 周`）。
2. **启用与停用（暂停/恢复）**：
   - **启用**：将配置写入/更新至 `schedule_admin_job_config (enabled = true)`，构造 `DynamicTaskData`，调用 `scheduler.scheduleIfNotExists` 或 `scheduler.reschedule` 写入 `scheduled_tasks` 进入调度。
   - **停用**：更新 `schedule_admin_job_config (enabled = false)`，并调用 `scheduler.cancel(TaskInstanceId)` 从 `scheduled_tasks` 中移除执行计划。配置完整保留，随时可一键恢复。
   - **删除**：同时取消 `scheduled_tasks` 中的调度（若存在）并删除 `schedule_admin_job_config` 记录（历史执行日志保留供审计）。
3. **立即触发（Run Now）**：
   - **运行中实例（`enabled = true`）**：校验当前未被抢占执行（`!picked`），调用 `scheduler.reschedule(taskInstanceId, Instant.now())` 立即拉起，本次执行完成后依然按原 Cron 节奏调度下一次。若正在运行中（`picked = true`），返回明确提示防止并发重入。
   - **已停用实例试跑（可选增强）**：对于 `enabled = false` 的动态实例，提供“临时试跑一次”能力，通过内置一次性代理任务调用目标蓝图逻辑，试跑结束后实例仍保持停用状态，不会误开启周期调度。
4. **集群状态实时展示**：
   - 聚合展示每个实例的：状态（待调度 `SCHEDULED` / 执行中 `RUNNING` / 连续失败 `FAILING` / 已停用 `DISABLED`）、下次执行时间、上次成功/失败时间、连续失败次数、当前抢占执行节点（`picked_by`）、最后心跳时间。

### 3.3 调度执行日志（Execution Logs）

- **全量生命周期采集**：通过 `SchedulerListener` 监听每次任务执行，记录：
  - 任务名称、实例 ID、实例显示名、执行节点（`picked_by`）、触发方式（定时/手动）；
  - 任务入参快照（脱敏/截断保护，默认最大 16KB）；
  - 计划执行时间、实际开始时间、实际结束时间、执行耗时（ms）；
  - 执行结果状态（`SUCCESS` / `FAILED` / `DEAD`）；
  - 异常类名、异常简讯、完整异常堆栈（截断保护，默认最大 64KB）。
- **检索与统计**：
  - 支持按任务蓝图、实例 ID、状态、时间范围、耗时阈值分页检索，支持展开/弹窗查看异常堆栈与入参 JSON。
  - 提供仪表盘统计接口：今日执行总数、成功率、失败数、平均耗时、近 7 天/24 小时执行趋势及失败 Top 任务。
- **自动日志清理**：
  - Starter 可选自动注册一个低频内置 `RecurringTask`（默认每天凌晨 03:00 执行），按 `schedule-admin.log.retention-days`（默认 30 天）分批（如每次 `DELETE ... LIMIT 1000`）清理过期日志，防止大表锁表。

### 3.4 状态预警通知（Alerting）

1. **触发事件类型**：
   - **执行失败告警**：默认开启，支持配置“连续失败达到 N 次触发”（默认 1 次）。
   - **死任务告警（`onExecutionDead`）**：节点宕机导致任务心跳超时被框架回收时立即触发，默认开启。
   - **执行超时告警**：实际执行耗时超过配置的 `timeoutThresholdMs` 时触发。
   - **失败恢复通知**：连续失败后首次恢复成功时发送恢复通知，形成运维闭环。
   - **执行成功通知**：默认关闭，支持按需对核心关键任务开启（延续原项目 `success-enable` 需求）。
2. **告警收敛与防风暴**：
   - 针对 `(taskName, taskInstance, alertType)` 维护冷却窗口（默认 `cooldownMinutes = 10` 分钟），窗口期内抑制重复轰炸，防止触发钉钉机器人 20 条/分钟限流。
3. **多通道 SPI 与内置钉钉实现**：
   - 抽象 `AlertNotifier` 接口，默认内置：
     - **钉钉群机器人（`DingTalkAlertNotifier`）**：使用 Spring 7 `RestClient` 发送 Markdown 消息，支持 **加签（`secret` -> HmacSHA256 + Base64 + URL Encode）**、自定义关键词、`@指定手机号`、`@所有人`。
     - **通用 Webhook（`WebhookAlertNotifier`）**：发送标准 JSON 事件载荷，便于对接飞书、企微、自研告警平台。
   - 支持配置继承优先级：**实例级覆盖配置 > 全局默认配置（数据库通道表 / `application.yml`）**。
   - 提供 UI 上“发送测试消息”按钮，方便验证 Webhook 与加签是否正确。

### 3.5 访问控制与鉴权（AK / SK）

满足“后端配置 `accessKey` 和 `secretKey` 保护页面与后端 API”的轻量安全需求：

- **可开关**：通过 `schedule-admin.auth.enabled=true|false` 控制（建议默认 `true`，若未显式配置 AK/SK 且启用鉴权时，启动打印明确警告或生成一次性随机密钥并在控制台输出，避免空密码裸奔）。
- **页面交互流（无状态 Token，天然支持集群多实例）**：
  1. 浏览器访问 `/schedule-admin/`，静态资源直接返回以渲染 Vben 登录页；同时前端请求 `GET /schedule-admin/api/public/config` 得知 `authEnabled: true`。
  2. 用户在登录页输入 `AccessKey` 与 `SecretKey`，调用 `POST /schedule-admin/api/auth/login`。
  3. 后端采用常量时间比对（`MessageDigest.isEqual`）验证 AK/SK；校验通过后使用 `secretKey` 派生的密钥签发 **HMAC-SHA256 紧凑无状态 Token**（格式 `base64url(payload).base64url(signature)`，内含 `ak`、`iat`、`exp`，默认有效期 12 小时）。
  4. 前端缓存 Token 并在后续请求头携带专属头 `X-Schedule-Token: <token>`（服务端同时向后兼容 `Authorization: Bearer <token>`），避免与宿主 Spring Security OAuth2 Resource Server 或 API 网关的 `Bearer` JWT 校验冲突。集群任意节点因共享同一 `secretKey` 均可无状态验签，**无需 Redis/Session 共享**。
- **脚本 / 外部系统直调 API**：
  - 支持直接携带签名头：`X-Schedule-Access-Key`、`X-Schedule-Timestamp`（防重放，默认允许 ±5 分钟偏差）、`X-Schedule-Signature`（`HMAC_SHA256(secretKey, method + "\n" + path + "\n" + timestamp)`）。
- **与宿主 Spring Security 兼容**：
  - 鉴权通过独立 `OncePerRequestFilter` 实现，**不引入 `spring-boot-starter-security` 依赖**。
  - 若宿主启用了 Spring Security，宿主仅需放行 `/schedule-admin/**` 交由本组件内置鉴权，或设置 `schedule-admin.auth.enabled=false` 交由宿主统一鉴权。

---

## 4. 数据库表结构设计

所有数据库访问使用 Spring `JdbcClient`，遵循标准 SQL，首批提供 **MySQL 8.x**、**PostgreSQL 15+**、**H2** 三套 DDL 脚本（置于 `schedule-admin-core/src/main/resources/db/schedule-admin/{vendor}.sql`），并支持通过表前缀配置适配企业命名规范。

```mermaid
erDiagram
    scheduled_tasks {
        varchar task_name PK
        varchar task_instance PK
        blob task_data
        datetime execution_time
        tinyint picked
        varchar picked_by
        datetime last_success
        datetime last_failure
        int consecutive_failures
        datetime last_heartbeat
        bigint version
        smallint priority
    }

    schedule_admin_job_config {
        varchar task_name PK
        varchar task_instance PK
        varchar display_name
        varchar cron_expression
        varchar time_zone
        text task_params
        tinyint enabled
        tinyint alert_enabled
        int alert_fail_threshold
        bigint timeout_threshold_ms
        varchar alert_channel_ids
        varchar remark
        varchar updated_by
        datetime created_time
        datetime updated_time
    }

    schedule_admin_execution_log {
        bigint id PK
        varchar task_name
        varchar task_instance
        varchar display_name
        varchar trigger_type
        varchar picked_by
        text task_params
        datetime execution_time
        datetime start_time
        datetime end_time
        bigint duration_ms
        varchar status
        varchar exception_class
        text exception_message
        mediumtext exception_stacktrace
        datetime created_time
    }

    schedule_admin_alert_channel {
        varchar channel_id PK
        varchar channel_name
        varchar channel_type
        varchar webhook_url
        varchar secret
        varchar at_mobiles
        tinyint at_all
        tinyint enabled
        tinyint is_default
        int cooldown_minutes
        tinyint notify_on_failure
        tinyint notify_on_dead
        tinyint notify_on_recovery
        tinyint notify_on_success
        datetime created_time
        datetime updated_time
    }

    schedule_admin_job_config ||--o| scheduled_tasks : "同步驱动运行态"
    schedule_admin_job_config ||--o{ schedule_admin_execution_log : "产生执行日志"
```

### MySQL 8.x 核心建表语句（参考）

#### 1. `scheduled_tasks`（db-scheduler 原生表，保持原样）
```sql
CREATE TABLE IF NOT EXISTS scheduled_tasks (
    task_name            VARCHAR(100) NOT NULL,
    task_instance        VARCHAR(100) NOT NULL,
    task_data            BLOB,
    execution_time       TIMESTAMP(6) NOT NULL,
    picked               BIT NOT NULL,
    picked_by            VARCHAR(50),
    last_success         TIMESTAMP(6) NULL,
    last_failure         TIMESTAMP(6) NULL,
    consecutive_failures INT,
    last_heartbeat       TIMESTAMP(6) NULL,
    version              BIGINT NOT NULL,
    priority             SMALLINT,
    PRIMARY KEY (task_name, task_instance),
    INDEX execution_time_idx (execution_time),
    INDEX last_heartbeat_idx (last_heartbeat),
    INDEX priority_execution_time_idx (priority DESC, execution_time ASC)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;
```

#### 2. `schedule_admin_job_config`（动态任务配置与元数据表）
```sql
CREATE TABLE IF NOT EXISTS schedule_admin_job_config (
    task_name            VARCHAR(100) NOT NULL COMMENT '蓝图任务名',
    task_instance        VARCHAR(100) NOT NULL COMMENT '任务实例ID',
    display_name         VARCHAR(200) NULL COMMENT '实例显示名称',
    cron_expression      VARCHAR(120) NOT NULL COMMENT 'Cron表达式(6位)',
    time_zone            VARCHAR(64)  NOT NULL DEFAULT 'Asia/Shanghai' COMMENT '时区',
    task_params          TEXT         NULL COMMENT '任务入参(JSON)',
    enabled              TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '是否启用: 1启用 0停用',
    alert_enabled        TINYINT(1)   NULL COMMENT '是否开启告警(NULL表示继承全局)',
    alert_fail_threshold INT          NULL COMMENT '连续失败告警阈值(NULL表示继承全局)',
    timeout_threshold_ms BIGINT       NULL COMMENT '超时告警阈值毫秒(NULL表示不校验)',
    alert_channel_ids    VARCHAR(500) NULL COMMENT '指定告警通道ID列表(逗号分隔,空则用默认通道)',
    remark               VARCHAR(500) NULL COMMENT '备注说明',
    updated_by           VARCHAR(64)  NULL COMMENT '最后操作人',
    created_time         DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_time         DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (task_name, task_instance),
    INDEX idx_sajc_enabled (enabled)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '调度任务实例配置表';
```

#### 3. `schedule_admin_execution_log`（任务执行日志表）
```sql
CREATE TABLE IF NOT EXISTS schedule_admin_execution_log (
    id                   BIGINT       NOT NULL COMMENT '分布式雪花ID',
    task_name            VARCHAR(100) NOT NULL COMMENT '任务名称',
    task_instance        VARCHAR(100) NOT NULL COMMENT '任务实例ID',
    display_name         VARCHAR(200) NULL COMMENT '实例显示名称',
    trigger_type         VARCHAR(20)  NOT NULL DEFAULT 'SCHEDULED' COMMENT '触发方式: SCHEDULED/MANUAL',
    picked_by            VARCHAR(64)  NULL COMMENT '执行节点标识',
    task_params          TEXT         NULL COMMENT '本次执行参数快照',
    execution_time       DATETIME(3)  NOT NULL COMMENT '计划触发时间',
    start_time           DATETIME(3)  NOT NULL COMMENT '实际开始时间',
    end_time             DATETIME(3)  NOT NULL COMMENT '实际结束时间',
    duration_ms          BIGINT       NOT NULL COMMENT '执行耗时(毫秒)',
    status               VARCHAR(20)  NOT NULL COMMENT '执行状态: SUCCESS/FAILED/DEAD',
    exception_class      VARCHAR(255) NULL COMMENT '异常类名',
    exception_message    TEXT         NULL COMMENT '异常摘要',
    exception_stacktrace MEDIUMTEXT   NULL COMMENT '异常堆栈',
    created_time         DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    INDEX idx_sael_task_start (task_name, task_instance, start_time DESC),
    INDEX idx_sael_status_start (status, start_time DESC),
    INDEX idx_sael_created (created_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '定时任务执行日志表';
```

#### 4. `schedule_admin_alert_channel`（告警通道配置表）
```sql
CREATE TABLE IF NOT EXISTS schedule_admin_alert_channel (
    channel_id          VARCHAR(64)  NOT NULL COMMENT '通道唯一ID',
    channel_name        VARCHAR(128) NOT NULL COMMENT '通道名称',
    channel_type        VARCHAR(32)  NOT NULL COMMENT '通道类型: DINGTALK/WEBHOOK',
    webhook_url         VARCHAR(512) NOT NULL COMMENT 'Webhook地址',
    secret              VARCHAR(255) NULL COMMENT '加签密钥(可选)',
    at_mobiles          VARCHAR(500) NULL COMMENT '@手机号列表(逗号分隔)',
    at_all              TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '是否@所有人',
    enabled             TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '是否启用',
    is_default          TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '是否默认通道',
    cooldown_minutes    INT          NOT NULL DEFAULT 10 COMMENT '告警冷却静默时间(分钟)',
    notify_on_failure   TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '失败时告警',
    notify_on_dead      TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '死任务时告警',
    notify_on_recovery  TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '失败恢复时通知',
    notify_on_success   TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '每次成功通知',
    created_time        DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_time        DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (channel_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '调度告警通道配置表';
```

---

## 5. 核心关键技术实现设计

### 5.1 动态任务蓝图与 Jackson 3 序列化

`db-scheduler 17.x` 已原生提供 `Jackson3Serializer`，彻底避免 JDK 原生序列化脆弱且不可读的问题。

```java
// 通用动态调度载荷，兼容 Jackson 3 序列化
public class DynamicTaskData implements ScheduleAndData, Serializable {
    private String cron;              // 6位 Spring Cron 表达式，如 "0 */5 * * * *"
    private String zoneId;            // 时区 ID，默认 "Asia/Shanghai"
    private String params;            // 业务 JSON 参数字符串
    private String displayName;       // 实例中文名称（方便日志与告警直接获取）

    @Override
    @JsonIgnore
    public Schedule getSchedule() {
        ZoneId zone = (zoneId == null || zoneId.isBlank())
                ? ZoneId.systemDefault()
                : ZoneId.of(zoneId);
        return new CronSchedule(cron, zone);
    }

    @Override
    @JsonIgnore
    public Object getData() {
        return params;
    }
}
```

**业务侧极简定义方式（示例）**：

```java
@Configuration
public class DemoTasksConfig {

    @Bean
    @TaskMeta(
        displayName = "数据同步任务",
        group = "etl",
        description = "按参数同步指定业务表数据",
        paramExample = "{\"table\":\"orders\",\"batchSize\":500}"
    )
    public RecurringTaskWithPersistentSchedule<DynamicTaskData> dataSyncTask() {
        return ScheduleAdminTasks.dynamicTask("data-sync-task")
            .execute((taskInstance, ctx) -> {
                String params = taskInstance.getData().getParams();
                // 执行具体业务逻辑...
            });
    }
}
```

**自动配置默认序列化器与虚拟线程（采用 `DbSchedulerOverrides`）**：

```java
@Bean
@ConditionalOnMissingBean(DbSchedulerOverrides.class)
public DbSchedulerOverrides scheduleAdminDbSchedulerOverrides(
        ObjectProvider<JsonMapper> jsonMapperProvider,
        @Value("${spring.threads.virtual.enabled:false}") boolean virtualThreadsEnabled) {

    return new DbSchedulerOverrides() {
        @Override
        public Optional<Serializer> serializer() {
            JsonMapper mapper = jsonMapperProvider.getIfAvailable(JsonMapper::new);
            return Optional.of(new Jackson3Serializer(mapper));
        }

        @Override
        public Optional<ExecutorService> executorService() {
            return virtualThreadsEnabled
                    ? Optional.of(Executors.newVirtualThreadPerTaskExecutor())
                    : Optional.empty();
        }
    };
}
```

> 注意：`@ConditionalOnMissingBean(DbSchedulerOverrides.class)` 保证宿主项目如果有自定义的 `DbSchedulerOverrides` 时拥有最高优先级，不会被覆盖；同时注意在 `db-scheduler` 的 `SchedulerBuilder` 中，动态 `Jackson3Serializer` 需要正确反序列化 `DynamicTaskData` 与业务方的自定义 POJO。

### 5.2 日志监听与告警异步流水线

```mermaid
sequenceDiagram
    participant Engine as db-scheduler 执行线程
    participant Listener as ScheduleAdminSchedulerListener
    participant LogPool as 异步日志池 (有界队列+CallerRuns)
    participant AlertPool as 异步告警池 (有界队列+丢弃并打ERROR日志)
    participant DB as 数据库 (JdbcClient)
    participant Ding as 钉钉机器人 API

    Engine->>Listener: onExecutionComplete(ExecutionComplete)
    Note over Listener: 轻量提取耗时、状态、异常栈、入参快照
    Listener--)LogPool: submit(saveLog)
    Listener--)AlertPool: submit(evaluateAndNotify)
    Listener-->>Engine: 立即返回（零阻塞）

    LogPool->>DB: INSERT INTO schedule_admin_execution_log
    AlertPool->>AlertPool: 检查告警规则 + 连续失败阈值 + 冷却窗口
    alt 满足告警条件
        AlertPool->>Ding: POST Webhook (含 HmacSHA256 加签)
    end
```

**关键防坑点**：
- **死任务监听**：重写 `onExecutionDead(Execution execution)`，不仅写入一条 `status = DEAD` 的日志，还立即触发死任务预警。
- **并发与关闭优雅性**：Listener 实现 `AutoCloseable` 或注册 `DisposableBean`，Spring 容器关闭时等待异步队列在 5 秒内刷盘完成，避免停机丢日志。
- **日志表异常兜底**：所有日志写库与 HTTP 告警调用必须用 `try-catch(Throwable)` 兜底，仅输出 SLF4J 错误日志，绝不向 `db-scheduler` 抛出异常。

### 5.3 内嵌前端与动态 `context-path` 挂载机制

为了像 `swagger-ui` 一样支持任意宿主 `server.servlet.context-path`（例如 `http://127.0.0.1:8080/project-name/schedule-admin`）以及反向代理前缀（如 Nginx `X-Forwarded-Prefix`），采用 **相对路径构建 + Hash 路由 + 动态运行时配置脚本** 方案：

1. **后端挂载逻辑**（假设默认 `schedule-admin.ui.path=/schedule-admin`）：
   - **`GET /schedule-admin`**（无尾斜杠）：返回 `302 Found` 重定向至 `./schedule-admin/`（带尾斜杠），确保浏览器对 `./assets/*` 与 `./runtime-config.js` 的相对路径解析永远正确。
   - **`GET /schedule-admin/`** 与 **`GET /schedule-admin/index.html`**：从 `classpath:/META-INF/resources/schedule-admin/index.html` 返回首页 HTML。
   - **`GET /schedule-admin/runtime-config.js`**：动态根据当前请求拼接 `contextPath`（优先感知 `X-Forwarded-Prefix` + `request.getContextPath()`）与 `ui.path`，下发配置脚本：
     ```javascript
     window.__SCHEDULE_ADMIN_CONFIG__ = {
       apiBaseUrl: "/project-name/schedule-admin/api",
       uiBasePath: "/project-name/schedule-admin",
       authEnabled: true,
       title: "Schedule Admin",
       version: "0.0.2"
     };
     ```
   - **静态资源映射**：在 `WebMvcConfigurer#addResourceHandlers` 中将 `{ui.path}/**` 映射到 `classpath:/META-INF/resources/schedule-admin/`（对带 hash 的 `/assets/**` 设置长期强缓存，对 `index.html` 设置 `no-cache`）。
   - **接口路由统一前缀**：所有后台管理 Controller 统一配置在 `{ui.path}/api/**` 下（通过属性占位符 `@RequestMapping("${schedule-admin.ui.path:/schedule-admin}/api/...")` 实现，简洁直观，无需重写 `RequestMappingHandlerMapping`！）。

2. **前端 Vben 适配要点**：
   - **彻底精简 Monorepo**：仅保留 `apps/web-tdesign`（TDesign Vue Next），删除 `web-antd`、`web-antdv-next`、`web-ele`、`web-naive`、`backend-mock`、`docs`、`playground` 目录及所有无关 demo 页面与百度统计脚本，使最终 `dist` 体积控制在 **2MB ~ 4MB**。
   - **构建配置**：
     - `.env.production` 设置 `VITE_BASE=./`、`VITE_ROUTER_HISTORY=hash`、`VITE_ARCHIVER=false`、`VITE_PWA=false`。
     - `index.html` 在 `<head>` 中引入 `<script src="./runtime-config.js"></script>`。
     - 请求客户端 `baseURL` 运行时读取 `window.__SCHEDULE_ADMIN_CONFIG__?.apiBaseUrl || '/schedule-admin/api'`。
     - 本地联调时（`pnpm dev`），通过 `vite.config.ts` 的 `server.proxy` 将 `/schedule-admin/api` 代理到 `http://127.0.0.1:8080/example/schedule-admin/api`，开发体验流畅。

---

## 6. REST API 接口契约规划

统一响应包装结构 `ApiResponse<T>`：
```json
{
  "code": 0,
  "message": "ok",
  "data": {}
}
```
统一分页结构 `PageResult<T>`：
```json
{
  "records": [],
  "total": 100,
  "page": 1,
  "size": 20
}
```

所有接口均以 `{contextPath}{ui.path}/api` 为基路径（默认 `/schedule-admin/api`）：

| 模块 | Method | Path | 说明 | 鉴权 |
| :--- | :--- | :--- | :--- | :--- |
| **公共配置** | `GET` | `/public/config` | 获取鉴权开关、系统标题、版本号 | 免鉴权 |
| **鉴权** | `POST` | `/auth/login` | 提交 `{ accessKey, secretKey }` 换取无状态 Token | 免鉴权 |
| **鉴权** | `GET` | `/auth/me` | 校验当前 Token 有效性并返回当前身份信息 | 需鉴权 |
| **概览仪表盘** | `GET` | `/dashboard/summary` | 蓝图数、运行实例数、异常实例数、今日成功/失败统计、执行趋势 | 需鉴权 |
| **蓝图任务** | `GET` | `/blueprints` | 获取自动扫描到的所有任务蓝图列表（供下拉筛选与概览使用） | 需鉴权 |
| **蓝图任务** | `GET` | `/blueprints/page` | 分页检索任务蓝图（支持关键字、分组、蓝图类型、动态可配性、内置任务过滤） | 需鉴权 |
| **任务实例** | `GET` | `/instances` | 分页查询任务实例（支持按蓝图名、实例名、运行状态、启用状态筛选） | 需鉴权 |
| **任务实例** | `GET` | `/instances/{taskName}/{taskInstance}` | 获取单个实例完整详情（含运行态 + 配置态 + 最近执行摘要） | 需鉴权 |
| **任务实例** | `POST` | `/instances` | 为动态蓝图新增任务实例（指定实例 ID、Cron、时区、参数、是否启用） | 需鉴权 |
| **任务实例** | `PUT` | `/instances/{taskName}/{taskInstance}` | 更新动态实例的 Cron、参数、名称、备注与实例级告警策略 | 需鉴权 |
| **任务实例** | `POST` | `/instances/{taskName}/{taskInstance}/enable` | 启用实例（加入 `scheduled_tasks` 调度） | 需鉴权 |
| **任务实例** | `POST` | `/instances/{taskName}/{taskInstance}/disable` | 停用实例（移出调度，保留配置） | 需鉴权 |
| **任务实例** | `POST` | `/instances/{taskName}/{taskInstance}/trigger` | 立即触发一次执行 | 需鉴权 |
| **任务实例** | `DELETE` | `/instances/{taskName}/{taskInstance}` | 取消调度并删除配置 | 需鉴权 |
| **Cron 工具** | `POST` | `/cron/preview` | 校验 Cron 表达式并返回未来 5 次预计触发时间 | 需鉴权 |
| **执行日志** | `GET` | `/logs` | 分页检索执行日志（任务名、实例 ID、状态、时间区间、关键字） | 需鉴权 |
| **执行日志** | `GET` | `/logs/{id}` | 获取单条日志详情（含完整参数与异常堆栈） | 需鉴权 |
| **告警通道** | `GET` | `/alert/channels` | 查询所有告警通道列表（包含 yml 默认通道只读标识与 DB 通道） | 需鉴权 |
| **告警通道** | `POST` | `/alert/channels` | 新增告警通道（钉钉/Webhook） | 需鉴权 |
| **告警通道** | `PUT` | `/alert/channels/{channelId}` | 修改告警通道配置 | 需鉴权 |
| **告警通道** | `DELETE` | `/alert/channels/{channelId}` | 删除告警通道 | 需鉴权 |
| **告警通道** | `POST` | `/alert/channels/{channelId}/test` | 发送一条测试告警消息以验证连通性与加签 | 需鉴权 |

---

## 7. 前端页面功能规划（基于精简 Vben Admin）

精简保留 6 个核心页面（登录页 + 5 个一级业务菜单），聚焦实用、直观、高效：

1. **登录页（Login）**
   - 当后端开启鉴权时显示，提供简洁的 `AccessKey` / `SecretKey` 输入框；关闭鉴权时自动跳过直接进入首页。
2. **调度概览（Dashboard）**
   - 顶部 4 张核心 KPI 卡片：任务蓝图总数、运行中实例数、失败异常实例数、今日执行总数与成功率。
   - 最近异常任务告警列表（支持一键跳转日志详情）与近 7 日执行趋势图、任务蓝图分布概览。
3. **任务管理（任务蓝图列表 `/tasks`）**
   - 采用标准表格 + 服务端检索分页，适配几十至上百个蓝图任务的生产场景。
   - 支持按关键字（蓝图名称 / `taskName` / 描述）、任务分组、蓝图类型、是否支持动态 Cron 与是否显示系统内置任务筛选。
   - 行内展示关联实例状态统计，并支持一键**查看实例**（跳转实例管理并自动过滤）、**新增实例**（动态蓝图直接拉起新建抽屉并预选蓝图）及**蓝图详情抽屉**（查看 `dataClass`、业务描述与参数 JSON 模板）。
4. **实例管理（调度实例列表 `/instances`）**
   - 专注运行中与已配置的调度实例管理，首屏直接展示实例主表格，蓝图筛选下拉支持关键字搜索（`filterable`）。
   - 展示实例名、所属蓝图与类型、Cron 表达式与时区、启用开关、当前状态标签、下次触发时间、上次执行时间、连续失败数、操作列（立即触发、编辑、日志、删除）。
   - **新增/编辑抽屉（Drawer）**：包含可搜索蓝图下拉选择、Cron 表达式输入 + 常用模板快选 + 实时未来 5 次触发时间预览、JSON 参数编辑器（带模板一键填充与格式化校验）、实例级告警覆盖折叠面板。
5. **调度日志（Execution Logs `/logs`）**
   - 组合筛选栏（可搜索蓝图下拉、实例、状态、触发方式、起止时间、关键字）。
   - 日志表格展示耗时、触发类型、执行节点、状态徽标；点击“详情”弹出 Drawer 高亮展示完整入参 JSON 与异常堆栈（支持一键复制）。
6. **告警通道（Alert Channels `/alerts`）**
   - 管理钉钉机器人 / Webhook 通道（URL、加签 Secret 脱敏展示、通知事件勾选、冷却静默时长、是否默认），支持“一键测试推送”。

---

## 8. 宿主接入配置项规范（`application.yml`）

宿主项目引入 `schedule-admin-starter` 后，全部配置统一归口在 `schedule-admin.*` 前缀下（与 `db-scheduler.*` 引擎配置互补）：

```yaml
server:
  port: 8080
  servlet:
    context-path: /my-service

# db-scheduler 引擎自身配置（由 db-scheduler-spring-boot-4-starter 读取）
db-scheduler:
  enabled: true
  threads: 20
  polling-interval: 5s

# schedule-admin 管理增强配置
schedule-admin:
  enabled: true
  ui:
    enabled: true
    path: /schedule-admin          # 管理页面及 API 挂载路径，访问路径为 /{context-path}/schedule-admin
    title: "Schedule Admin"
  auth:
    enabled: true                  # 是否启用权限控制
    access-key: "admin-ak"         # 访问密钥 ID
    secret-key: "change-me-secret" # 访问密钥 Secret（生产建议通过环境变量注入）
    token-ttl: 12h                 # 登录后无状态 Token 有效期
    allow-header-signature: true   # 是否允许外部系统通过 AK/Timestamp/Signature 请求头直调 API
  schema:
    auto-init: false               # 是否在启动时自动执行建表脚本（开发/演示环境可设为 true，生产建议手动执行 SQL）
    table-prefix: ""               # 可选表前缀
  log:
    enabled: true                  # 是否开启执行日志记录
    retention-days: 30             # 日志保留天数
    auto-cleanup: true             # 是否自动注册每日日志清理任务
    cleanup-cron: "0 0 3 * * *"    # 每日凌晨 3 点清理过期日志
    async-threads: 4               # 异步写日志线程数
    queue-capacity: 5000           # 异步日志队列容量
  alert:
    enabled: true                  # 是否开启状态预警
    default-cooldown-minutes: 10   # 默认同类告警静默冷却时间
    default-fail-threshold: 1      # 默认连续失败几次触发告警
    dingtalk:                      # 可选的默认钉钉通道（也可在 UI 动态维护）
      enabled: false
      webhook-url: ""
      secret: ""
      at-mobiles: []
      at-all: false
      notify-on-failure: true
      notify-on-dead: true
      notify-on-recovery: true
      notify-on-success: false
```

---

## 9. Gradle 工程与依赖重构方案

### 9.1 推荐的目录与依赖树

```text
schedule-admin/
├── settings.gradle
├── build.gradle
├── dependencies.gradle                 # 后续可平滑升级为 gradle/libs.versions.toml
├── gradle.properties
├── docs/
│   └── DESIGN.md                       # 本文档
├── schedule-admin-core/
│   ├── build.gradle                    # java-library（不应用 Spring Boot 插件）
│   └── src/main/
│       ├── java/io/github/ryuunami/schedule/core/
│       │   ├── annotation/             # @TaskMeta
│       │   ├── blueprint/              # 蓝图扫描与注册中心
│       │   ├── task/                   # DynamicTaskData, ScheduleAdminTasks
│       │   ├── service/                # 调度管理、Cron 预测、日志查询、告警服务
│       │   ├── repository/             # JdbcClient 数据访问层
│       │   ├── listener/               # 日志与告警 SchedulerListener
│       │   ├── alert/                  # AlertNotifier SPI, DingTalk, Webhook, 冷却收敛
│       │   ├── security/               # TokenService, SignatureVerifier, AuthFilter
│       │   ├── web/                    # REST Controllers, 全局异常处理, ApiResponse
│       │   └── model/                  # DTO / VO / 枚举
│       └── resources/db/schedule-admin/ # mysql.sql / postgresql.sql / h2.sql
├── schedule-admin-starter/
│   ├── build.gradle                    # java-library + 前端构建复制任务
│   └── src/main/
│       ├── java/io/github/ryuunami/schedule/starter/
│       │   ├── ScheduleAdminProperties.java
│       │   ├── ScheduleAdminAutoConfiguration.java
│       │   ├── ScheduleAdminWebAutoConfiguration.java
│       │   ├── ScheduleAdminLogAutoConfiguration.java
│       │   ├── ScheduleAdminAlertAutoConfiguration.java
│       │   └── web/                    # UiEntryController, RuntimeConfigController, ResourceConfigurer
│       └── resources/
│           └── META-INF/spring/
│               └── org.springframework.boot.autoconfigure.AutoConfiguration.imports
├── schedule-admin-frontend/            # 精简后的 Vben Admin 单应用工程
└── schedule-admin-example/
    ├── build.gradle                    # 唯一应用 org.springframework.boot 插件
    └── src/main/                       # 示例启动类 + 动态/静态/一次性示例任务 + H2/MySQL 配置
```

### 9.2 各模块精确依赖矩阵

| 模块 | 插件 | 依赖项 | 说明 |
| :--- | :--- | :--- | :--- |
| **Root `build.gradle`** | `io.spring.dependency-management`（导入 Boot 4.2.0 BOM） | 子模块公共仅保留 `lombok`、`junit/test` | **移除** `subprojects` 中的 `org.springframework.boot` 和 `spring-boot-devtools` |
| **`schedule-admin-core`** | `java-library` | `api`: `db-scheduler:17.2.0`<br>`implementation`: `spring-jdbc`（或 `spring-boot-jdbc`）、`spring-webmvc`（或 `compileOnly` + `spring-web`）、`tools.jackson.core:jackson-databind`<br>`testImplementation`: `spring-boot-starter-test`、`com.h2database:h2` | **移除** `spring-boot-starter-web`（避免强拉 Tomcat）、`mysql-connector-j`、`commons-pool2` |
| **`schedule-admin-starter`** | `java-library` | `api`: `project(':schedule-admin-core')`<br>`api`: `db-scheduler-spring-boot-4-starter:17.2.0`<br>`implementation`: `spring-boot-autoconfigure`、`spring-boot-starter-jdbc`<br>`compileOnly`: `spring-boot-starter-webmvc`<br>`annotationProcessor`: `spring-boot-configuration-processor` | **移除** `mysql-connector-j`、`commons-pool2`；宿主只需引此 Starter 即可 |
| **`schedule-admin-example`** | `java` + `org.springframework.boot` | `implementation`: `project(':schedule-admin-starter')`、`spring-boot-starter-web`<br>`developmentOnly`: `spring-boot-devtools`<br>`runtimeOnly`: `mysql-connector-j`、`com.h2database:h2` | 完整模拟真实宿主工程引入效果 |

### 9.3 Gradle 集成前端构建任务策略

在 `schedule-admin-starter/build.gradle` 中挂载前端打包任务，构建产物写入 `build/generated-resources/frontend/META-INF/resources/schedule-admin` 并注册到 `sourceSets.main.resources.srcDir`：

- **日常纯后端开发**：执行 `./gradlew build -PskipFrontend=true`，跳过 `pnpm build`，秒级编译与跑单测。
- **完整打包 / 发布 JAR**：执行 `./gradlew :schedule-admin-starter:jar`（默认 `skipFrontend=false`），自动执行 `pnpm --filter @vben/web-tdesign run build` 并将 `dist` 打入 Starter JAR 包内。
- **不将构建产物提交至 Git**：`dist` 与 `build/generated-resources` 均加入 `.gitignore`，避免仓库污染。

---

## 10. 分阶段实施路线（Milestone Plan）

| 阶段 | 目标与核心交付物 | 验收标准 |
| :--- | :--- | :--- |
| **Phase 1：工程基座修正** | 修正根及子模块 `build.gradle`、清理 `Main.java` 与错误描述、建立 `core/starter/example` 依赖关系与标准 SQL DDL | `./gradlew build` 顺利通过，`core` 与 `starter` 产出标准普通 JAR 且无依赖污染 |
| **Phase 2：调度核心与蓝图引擎** | 实现 `@TaskMeta`、`DynamicTaskData`、`ScheduleAdminTasks`、蓝图扫描器、动态实例 CRUD/启停/Cron 预览/立即触发、`DbSchedulerOverrides`（Jackson 3 + 虚拟线程） | `example` 启动自动发现 3 类蓝图，通过接口可动态创建 Cron 实例、修改、停用、恢复与立即执行 |
| **Phase 3：日志、告警与鉴权** | 实现异步 `SchedulerListener` 写日志、日志分页检索与自动清理任务；实现钉钉（含加签）与 Webhook 告警及冷却防风暴；实现 AK/SK 无状态鉴权 Filter | 模拟任务失败与超时可稳定入库并推送钉钉消息，冷却期内不重复轰炸；未携带 Token 访问 API 返回 401 |
| **Phase 4：前端 Vben 裁剪与联调** | 基于保留的 `web-tdesign`（TDesign Vue Next）精简菜单与路由，完成登录、概览、任务管理、日志查询、告警配置 5 个页面，实现 `runtime-config.js` 动态上下文适配 | 前端独立 `pnpm dev` 与 `example` 联调全部功能打通 |
| **Phase 5：内嵌打包与集成验证** | 打通 Gradle 自动打包前端进 `schedule-admin-starter`，在 `example` 中分别测试无 `context-path` 与自定义 `server.servlet.context-path=/demo` 两种场景 | 浏览器访问 `http://127.0.0.1:8080/demo/schedule-admin` 完整加载页面、正常登录并操作全部调度能力 |
