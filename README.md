# Schedule Admin

**面向 Spring Boot 4.x 项目的嵌入式分布式定时任务调度与可视化管理组件**

![Java](https://img.shields.io/badge/Java-21%2B-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2.0-6DB33F?logo=springboot&logoColor=white)
![db-scheduler](https://img.shields.io/badge/db--scheduler-17.2.0-0969DA)
![Vue](https://img.shields.io/badge/Vue-3.x%20(Vben%20Admin%20%2B%20TDesign)-4FC08D?logo=vuedotjs&logoColor=white)
![Gradle](https://img.shields.io/badge/Gradle-9.5-02303A?logo=gradle&logoColor=white)
[![Maven Central](https://img.shields.io/maven-central/v/io.github.ryuunami.schedule/schedule-admin-starter?color=blue)](https://central.sonatype.com/artifact/io.github.ryuunami.schedule/schedule-admin-starter)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

`Schedule Admin` 基于轻量级高可靠数据库调度引擎 [db-scheduler](https://github.com/kagkarlsson/db-scheduler) 构建。业务系统无需独立部署庞重的外部调度中心，仅需引入 `schedule-admin-starter` 一个依赖，即可获得**任务蓝图自动发现、动态多实例 Cron 编排、在线启停与手动触发、全链路执行日志审计、多渠道状态告警（钉钉 / Webhook）以及开箱即用的内嵌 Web 管理控制台**。

---

## 目录

- [核心特性](#核心特性)
- [界面预览](#界面预览)
- [工程模块结构](#工程模块结构)
- [环境要求](#环境要求)
- [快速开始（接入业务项目）](#快速开始接入业务项目)
  - [1. 引入 Starter 依赖](#1-引入-starter-依赖)
  - [2. 初始化数据库表](#2-初始化数据库表)
  - [3. 配置 application.yml](#3-配置-applicationyml)
  - [4. 编写定时任务](#4-编写定时任务)
  - [5. 访问管理控制台](#5-访问管理控制台)
- [任务蓝图与实例管理说明](#任务蓝图与实例管理说明)
- [配置参数完整参考](#配置参数完整参考)
- [访问鉴权与开放 API 调用](#访问鉴权与开放-api-调用)
  - [外部脚本签名直调示例](#外部脚本签名直调示例)
  - [核心 REST API 速览](#核心-rest-api-速览)
- [状态告警与自定义扩展](#状态告警与自定义扩展)
- [本地源码构建与二次开发](#本地源码构建与二次开发)
- [架构设计文档](#架构设计文档)
- [开源协议](#开源协议)

---

## 核心特性

- **单依赖零侵入接入**：仅需引入 `schedule-admin-starter`，底层采用 Spring `JdbcClient` 访问数据库，不引入任何 ORM（零 JPA / MyBatis 实体扫描冲突），不绑定具体 Servlet 容器，不强依赖 Spring Security。
- **原生分布式高可用**：100% 复用 `db-scheduler` 的数据库乐观锁抢占、节点心跳检测、宕机死任务自动回收（Dead Execution）、Jackson 3 JSON 序列化及 Java 21+ 虚拟线程（Virtual Threads）调度支持。
- **动态蓝图与原生任务共存**：
  - **动态 Cron 蓝图（一蓝图多实例）**：通过 `ScheduleAdminTasks.dynamicTask(...)` 定义任务模板，即可在控制台动态创建多个不同 Cron 表达式、不同时区、不同 JSON 入参的调度实例（如分租户同步、多表 ETL）。
  - **原生任务无感纳管**：业务代码中已有的 `RecurringTask`、`OneTimeTask`、`CustomTask` 等标准 Bean 自动扫描识别并纳入监控、手动触发与日志审计。
- **精准 Cron 校验与单次试跑**：严格复用服务端 `db-scheduler` 解析器实时预览未来 5 次触发时间；支持运行中实例立即触发，也支持对**已停用（Paused）实例临时单次试跑**而不误开启周期调度。
- **异步无阻塞可观测性**：基于 `SchedulerListener` + 有界异步线程池采集任务耗时、节点、参数快照与异常堆栈，支持按保留天数自动分批清理历史日志，绝不阻塞核心调度线程。
- **多维告警与防风暴**：内置钉钉群机器人（支持 HmacSHA256 Secret 加签、`@手机号`、`@所有人`）与通用 Webhook 通知；覆盖**连续失败阈值、死任务回收、执行超时、故障恢复、执行成功**五类事件，具备冷却窗口静默抑制与 `AlertNotifier` SPI 扩展机制。
- **内嵌控制台与自适应挂载**：内嵌基于 Vue 3 + Vben Admin 5 + TDesign Vue Next 构建的现代化管理界面，自动适配任意 `server.servlet.context-path` 及 Nginx 反向代理前缀，内置无状态 AK/SK 登录鉴权（集群多节点无需共享 Session 或 Redis）。

---

## 界面预览

### 1. 任务管理（自动发现蓝图与多类型纳管）
自动扫描 Spring 容器中的动态周期任务、静态周期任务与一次性延迟任务，按分组、类型检索并一键创建调度实例：

![任务管理](docs/images/task.jpg)

### 2. 实例管理（在线动态编排与实时启停触发）
支持一蓝图多实例调度编排，在线修改 6 位 Cron 表达式、时区与 JSON 入参，支持启停切换、立即触发与失败次数观测：

![实例管理](docs/images/instance.jpg)

> 更多界面截图（[调度概览](docs/images/dashboard.jpg)、[调度日志](docs/images/log.jpg)、[告警通道](docs/images/alarm.jpg)）均已收录在 [docs/images/](docs/images/) 目录。

---

## 工程模块结构

```text
schedule-admin
├── docs/
│   ├── DESIGN.md                  # 架构设计与技术实现方案详述
│   └── images/                    # 控制台界面截图
├── schedule-admin-core/           # 核心库：蓝图扫描、动态任务封装、调度编排、异步日志、告警引擎、AK/SK 鉴权、REST API 及多库 DDL
├── schedule-admin-starter/        # Spring Boot 4 自动装配 Starter（聚合 core + db-scheduler-spring-boot-4-starter + 内嵌前端静态资源）
├── schedule-admin-frontend/       # 前端控制台源码（精简版 Vue Vben Admin 5 / apps/web-tdesign）
├── schedule-admin-example/        # 集成示例工程（演示动态任务、静态周期任务、长耗时任务、一次性任务及异常告警）
└── LICENSE                        # MIT 开源协议
```

---

## 环境要求

| 组件 | 版本要求 | 说明 |
| :--- | :--- | :--- |
| **JDK** | Java 21+ | 编译目标为 `--release 21`，兼容 JDK 21 / 25 运行（推荐开启虚拟线程） |
| **Spring Boot** | 4.2.x | 基于 Spring Framework 7.x 与 Jackson 3 (`tools.jackson`) |
| **数据库** | MySQL 8.x / PostgreSQL 15+ / H2 | 与宿主业务共用 `DataSource` 即可 |
| **Node.js & pnpm** | Node `^22.18.0 \|\| ^24.12.0`，pnpm `>=11.0.0` | *仅修改或重新打包前端源码时需要*，普通后端接入无需安装 |

---

## 快速开始（接入业务项目）

### 1. 引入 Starter 依赖

在你的 Spring Boot 4 Web 项目中引入 `schedule-admin-starter`（已自动传递依赖 `schedule-admin-core` 与 `db-scheduler-spring-boot-4-starter`）：

**Gradle (`build.gradle`)**：
```groovy
dependencies {
    implementation 'io.github.ryuunami.schedule:schedule-admin-starter:0.0.3'
    implementation 'org.springframework.boot:spring-boot-starter-web'
    // 按需引入你的数据库驱动，例如 MySQL / PostgreSQL
    runtimeOnly 'com.mysql:mysql-connector-j'
}
```

**Maven (`pom.xml`)**：
```xml
<dependency>
    <groupId>io.github.ryuunami.schedule</groupId>
    <artifactId>schedule-admin-starter</artifactId>
    <version>0.0.3</version>
</dependency>
```

### 2. 初始化数据库表

组件共使用 **4 张数据表**（1 张 `db-scheduler` 原生运行表 + 3 张 `Schedule Admin` 扩展表）：

- `scheduled_tasks`：`db-scheduler` 原生运行态任务与分布式锁心跳表
- `schedule_admin_job_config`：动态任务实例配置与实例级告警策略表
- `schedule_admin_execution_log`：任务执行历史日志与异常堆栈表
- `schedule_admin_alert_channel`：告警通知通道配置表

**初始化方式（二选一）**：
- **生产环境（推荐）**：手动在目标数据库执行对应方言的建表脚本，脚本位于 `schedule-admin-core/src/main/resources/db/schedule-admin/` 目录下，提供 `mysql.sql`、`postgresql.sql`、`h2.sql`。
- **开发/测试环境**：在配置文件中设置 `schedule-admin.schema.auto-init: true`，应用启动时将自动识别数据源方言并执行 `CREATE TABLE IF NOT EXISTS` 初始化。

### 3. 配置 `application.yml`

```yaml
spring:
  threads:
    virtual:
      enabled: true # 可选：开启后调度器将自动使用虚拟线程执行器
  datasource:
    url: jdbc:mysql://127.0.0.1:3306/your_db?useUnicode=true&characterEncoding=utf-8&serverTimezone=Asia/Shanghai
    username: root
    password: your_password

# db-scheduler 原生引擎参数
db-scheduler:
  enabled: true
  threads: 20
  polling-interval: 5s

# Schedule Admin 管理配置
schedule-admin:
  enabled: true
  ui:
    enabled: true
    path: /schedule-admin          # 控制台与 API 挂载路径
    title: "定时任务调度中心"
  auth:
    enabled: true
    access-key: "admin"            # 生产环境请通过环境变量注入强密钥
    secret-key: "change-me-please"
    token-ttl: 12h
  schema:
    auto-init: false               # 开发环境可设为 true 自动建表
```

> **提示**：若开启了 `schedule-admin.auth.enabled=true` 但未配置 `access-key` / `secret-key`，组件启动时会自动生成一组随机一次性密钥并打印在启动日志中，避免空密码裸奔。

### 4. 编写定时任务

在任意 Spring `@Configuration` 类中注册任务 Bean，启动后系统会自动扫描并注册为**任务蓝图**。可选配合 `@TaskMeta` 注解补充中文名称、分组、说明及 JSON 参数模板：

```java
package com.example.job;

import com.github.kagkarlsson.scheduler.task.helper.OneTimeTask;
import com.github.kagkarlsson.scheduler.task.helper.RecurringTask;
import com.github.kagkarlsson.scheduler.task.helper.RecurringTaskWithPersistentSchedule;
import com.github.kagkarlsson.scheduler.task.helper.Tasks;
import com.github.kagkarlsson.scheduler.task.schedule.FixedDelay;
import io.github.ryuunami.schedule.core.annotation.TaskMeta;
import io.github.ryuunami.schedule.core.task.DynamicTaskData;
import io.github.ryuunami.schedule.core.task.ScheduleAdminTasks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration
public class BusinessTasksConfig {

    private static final Logger log = LoggerFactory.getLogger(BusinessTasksConfig.class);

    /**
     * 1. 动态 Cron 蓝图任务（推荐）：
     * 支持在 Web 控制台在线新建多个实例、动态修改 6 位 Cron 表达式、JSON 参数、启停及单次试跑。
     */
    @Bean
    @TaskMeta(
        displayName = "订单增量同步",
        group = "etl",
        description = "按租户分批拉取增量订单数据",
        paramExample = "{\"tenantId\":\"t-001\",\"batchSize\":500}"
    )
    public RecurringTaskWithPersistentSchedule<DynamicTaskData> orderSyncTask() {
        return ScheduleAdminTasks.dynamicTask("order-sync-task")
                .execute((taskInstance, executionContext) -> {
                    DynamicTaskData data = taskInstance.getData();
                    String jsonParams = data != null ? data.getParams() : "{}";
                    log.info("执行实例 [{}], 参数: {}", taskInstance.getId(), jsonParams);
                    // 执行你的业务逻辑...
                });
    }

    /**
     * 2. 原生固定周期任务：
     * 代码固定执行频率，自动纳管至控制台，支持查看运行状态、立即触发一次与审计执行日志。
     */
    @Bean
    @TaskMeta(displayName = "缓存健康巡检", group = "ops", description = "每 5 分钟巡检一次本地与远程缓存")
    public RecurringTask<Void> cacheCheckTask() {
        return Tasks.recurring("cache-check-task", FixedDelay.of(Duration.ofMinutes(5)))
                .execute((taskInstance, ctx) -> log.info("缓存巡检完成"));
    }

    /**
     * 3. 原生一次性延迟任务：
     * 业务代码通过 schedulerClient.schedule(...) 提交后，可在控制台查看待执行计划、提前触发或取消。
     */
    @Bean
    @TaskMeta(displayName = "异步延迟通知", group = "notify")
    public OneTimeTask<String> asyncNotifyTask() {
        return Tasks.oneTime("async-notify-task", String.class)
                .execute((taskInstance, ctx) -> log.info("发送通知: {}", taskInstance.getData()));
    }
}
```

### 5. 访问管理控制台

启动 Spring Boot 应用后，浏览器访问：

```text
http://<host>:<port>/<context-path>/schedule-admin/
```
*(例如未设置 `context-path` 时访问 `http://127.0.0.1:8080/schedule-admin/`；若 `context-path: /demo`，则访问 `http://127.0.0.1:8080/demo/schedule-admin/`)*

输入配置的 `AccessKey` 与 `SecretKey` 登录即可使用：
- **调度概览**：查看任务蓝图总数、运行中/异常实例数、今日成功率、近 7 日执行趋势及最近异常告警。
- **任务管理**：检索已发现的任务蓝图、查看元数据与参数模板、一键为动态蓝图创建调度实例。
- **实例管理**：在线新建/编辑动态实例、6 位 Spring Cron 实时校验与未来 5 次执行时间预览、启用/停用、立即触发、查看集群抢占节点（`picked_by`）。
- **调度日志**：按任务、实例、状态、触发方式（定时 `SCHEDULED` / 手动 `MANUAL`）、时间区间检索日志，抽屉高亮查看入参快照与完整异常堆栈。
- **告警通道**：在线维护钉钉机器人或 Webhook 通道，支持一键发送测试告警验证连通性与加签配置。

---

## 任务蓝图与实例管理说明

系统启动时会自动扫描容器中所有 `Task<?>` Bean，并按类型映射管理权限：

| 蓝图类型 (`BlueprintType`) | 识别条件 | 控制台可执行操作 |
| :--- | :--- | :--- |
| `DYNAMIC_RECURRING` | 使用 `ScheduleAdminTasks.dynamicTask(...)` 或 `RecurringTaskWithPersistentSchedule<DynamicTaskData>` | **全生命周期管理**：新建多实例、在线改 Cron/时区/JSON 参数、启用/停用、停用态单次试跑、立即触发、删除实例、实例级告警覆盖、查看日志 |
| `PERSISTENT_CUSTOM` | 自定义 `ScheduleAndData` 的 `RecurringTaskWithPersistentSchedule<?>` | 查看运行实例、立即触发、取消实例、查看日志 |
| `STATIC_RECURRING` | `db-scheduler` 原生 `RecurringTask<?>` | 查看调度状态、立即触发一次、查看日志（周期由代码固定，不可在线改 Cron） |
| `ONE_TIME` | `db-scheduler` 原生 `OneTimeTask<?>` | 查看待执行队列、立即触发、取消/删除待执行实例、查看日志 |
| `CUSTOM` | `db-scheduler` 原生 `CustomTask<?>` | 查看运行状态、立即触发、取消实例、查看日志 |

> **Cron 表达式格式提示**：`db-scheduler` 采用标准 Spring **6 位 Cron 表达式**（`秒 分 时 日 月 周`，例如 `0 */5 * * * *` 表示每 5 分钟执行一次，`0 0 2 * * *` 表示每天凌晨 02:00 执行）。建议在控制台新建/编辑抽屉中使用“触发时间预览”确认无误后再保存。

---

## 配置参数完整参考

所有组件配置均归口在 `schedule-admin` 前缀下：

| 配置项 | 默认值 | 说明 |
| :--- | :--- | :--- |
| `schedule-admin.enabled` | `true` | 是否启用 Schedule Admin 组件总开关 |
| `schedule-admin.reconcile-on-startup` | `true` | 启动时是否自动将 `schedule_admin_job_config` 中已启用的动态实例对齐同步至 `scheduled_tasks` 表 |
| `schedule-admin.ui.enabled` | `true` | Web 管理模块总开关（控制后端管理 REST API 与内嵌独立前端） |
| `schedule-admin.ui.static-enabled` | `true` | 是否启用内嵌独立前端静态页面与 `runtime-config.js`（设为 `false` 时关闭独立控制台页面，仅保留 `/api/**` 接口，适用于统一中台原生集成） |
| `schedule-admin.ui.path` | `/schedule-admin` | 管理控制台及 API 挂载路径（相对于 `server.servlet.context-path`） |
| `schedule-admin.ui.title` | `Schedule Admin` | 管理控制台页面标题 |
| `schedule-admin.auth.enabled` | `true` | 是否开启内置 AK/SK 访问鉴权（设为 `false` 时跳过 AK/SK 拦截，但仍会通过 SPI 解析外部操作人用于审计） |
| `schedule-admin.auth.mode` | `AK_SK` | 鉴权模式：`AK_SK`（默认内置 AK/SK）、`HYBRID`（外部鉴权优先，未认证时回退 AK/SK）、`EXTERNAL`（纯外部委托鉴权，交由宿主安全框架/网关拦截并解析操作人） |
| `schedule-admin.auth.access-key` | `""` | 登录与 API 访问 AccessKey（留空且处于 `AK_SK` / `HYBRID` 模式时启动自动生成随机值并打印日志） |
| `schedule-admin.auth.secret-key` | `""` | 登录与 API 访问 SecretKey（留空且处于 `AK_SK` / `HYBRID` 模式时启动自动生成随机值并打印日志） |
| `schedule-admin.auth.token-ttl` | `12h` | 控制台登录后签发的无状态 HMAC-SHA256 Token 有效期 |
| `schedule-admin.auth.allow-header-signature` | `true` | 是否允许外部系统通过 `X-Schedule-*` 签名请求头免登录直调 API |
| `schedule-admin.auth.filter-order` | `0` | 鉴权过滤器执行顺序（默认 `0`，排在 Spring Security 默认顺序 `-100` 之后，以便在 `HYBRID` / `EXTERNAL` 模式下读取已认证的 `Principal`） |
| `schedule-admin.schema.auto-init` | `false` | 启动时是否自动执行内置建表脚本（开发/演示可开启，生产建议关闭并手动执行 SQL） |
| `schedule-admin.schema.table-prefix` | `""` | 自定义扩展表前缀（仅作用于 3 张 `schedule_admin_*` 表，不影响原生 `scheduled_tasks` 表） |
| `schedule-admin.log.enabled` | `true` | 是否开启任务执行日志监听与持久化 |
| `schedule-admin.log.retention-days` | `30` | 执行日志保留天数 |
| `schedule-admin.log.auto-cleanup` | `true` | 是否自动注册每日定时清理过期日志的内置任务 |
| `schedule-admin.log.cleanup-cron` | `0 0 3 * * *` | 过期日志清理任务 Cron 表达式（默认每天凌晨 3 点分批清理） |
| `schedule-admin.log.async-threads` | `4` | 异步写入日志的线程池核心数 |
| `schedule-admin.log.queue-capacity` | `5000` | 异步日志有界队列容量 |
| `schedule-admin.alert.enabled` | `true` | 是否开启任务状态预警引擎 |
| `schedule-admin.alert.default-fail-threshold` | `1` | 全局默认连续失败达到多少次触发失败告警 |
| `schedule-admin.alert.default-cooldown-minutes` | `10` | 全局默认同类告警静默冷却时间（分钟），防止告警风暴 |
| `schedule-admin.alert.dingtalk.enabled` | `false` | 是否启用配置文件内置的默认钉钉告警通道（也可在 UI 动态增删多个通道） |
| `schedule-admin.alert.dingtalk.channel-name` | `默认钉钉告警` | 默认钉钉通道显示名称 |
| `schedule-admin.alert.dingtalk.webhook-url` | `""` | 钉钉自定义机器人 Webhook 地址 |
| `schedule-admin.alert.dingtalk.secret` | `""` | 钉钉机器人加签密钥（`SEC...`，未开启加签可留空） |
| `schedule-admin.alert.dingtalk.at-mobiles` | `[]` | 需要 `@` 提醒的手机号列表 |
| `schedule-admin.alert.dingtalk.at-all` | `false` | 是否 `@所有人` |
| `schedule-admin.alert.dingtalk.notify-on-failure` | `true` | 执行失败达到阈值时是否告警 |
| `schedule-admin.alert.dingtalk.notify-on-dead` | `true` | 检测到节点宕机死任务（Dead Execution）时是否告警 |
| `schedule-admin.alert.dingtalk.notify-on-recovery` | `true` | 连续失败后首次恢复成功时是否发送恢复通知 |
| `schedule-admin.alert.dingtalk.notify-on-success` | `false` | 每次执行成功时是否发送通知 |

---

## 访问鉴权与开放 API 调用

- **与宿主统一认证体系融合（推荐 `0.0.3+`）**：
  - `ScheduleAdminAuthFilter` 默认执行顺序为 `0`（位于 Spring Security FilterChain `-100` 之后），仅拦截 `{ui.path}/api/**`，不强依赖 Spring Security。
  - **场景 A：完全融入统一管理后台（关闭独立页，纯走宿主 OAuth2 / 网关鉴权）**：
    - 配置 `schedule-admin.ui.static-enabled: false` 与 `schedule-admin.auth.mode: external`；
    - 宿主 Spring Security / 网关对 `{ui.path}/api/**` 启用鉴权（不再 `permitAll()`）；
    - 组件自动从 `HttpServletRequest#getUserPrincipal()` 读取真实登录用户名写入 `updated_by` 审计字段。
  - **场景 B：统一后台免登 + 保留独立运维页面（双轨兼容）**：
    - 配置 `schedule-admin.auth.mode: hybrid`；
    - 宿主 Spring Security 放行 `{ui.path}/**`（携带有效 `Authorization: Bearer <JWT>` 时自动通过并解析真实用户名；未携带宿主 JWT 时自动回退校验 `X-Schedule-Token` 或 AK/SK 签名）。
  - **自定义外部鉴权 SPI（`ScheduleAdminExternalAuthenticator`）**：
    - 若宿主使用 Sa-Token、Shiro 或网关透传请求头（如 `X-User-Name`），只需注册一个 `ScheduleAdminExternalAuthenticator` Bean 即可无缝接管外部身份识别与操作人审计：
      ```java
      @Bean
      public ScheduleAdminExternalAuthenticator scheduleAdminExternalAuthenticator() {
          return request -> Optional.ofNullable(request.getHeader("X-User-Name"))
                  .filter(name -> !name.isBlank());
      }
      ```
- **内置 AK/SK 的两种 API 认证方式**：
  1. **Token 请求头（推荐 `X-Schedule-Token`，兼容 `Authorization: Bearer`）**：调用 `POST {ui.path}/api/auth/login` 传入 `{ "accessKey": "...", "secretKey": "..." }` 获取 `token`，后续请求携带 `X-Schedule-Token: <token>`（服务端同时向后兼容 `Authorization: Bearer <token>`；若宿主启用了 `oauth2ResourceServer().jwt(...)` 且仍使用旧版 `Bearer` 头，需单独配置一条不启用 `oauth2ResourceServer` 的 `SecurityFilterChain` 放行 `/schedule-admin/**`）。
  2. **请求头 HMAC 签名直调**（适合运维脚本 / CI / 外部系统集成，需 `allow-header-signature: true`）：

### 外部脚本签名直调示例

签名原文格式为（使用 `\n` 换行拼接，注意 `pathWithinApp` **不含** `server.servlet.context-path`）：

```text
canonical = UPPERCASE(HTTP_METHOD) + "\n" + pathWithinApp + "\n" + timestamp
signature = HexLower(HMAC_SHA256(secretKey, canonical))
```

请求时携带以下三个 Header（时间戳支持秒级或毫秒级，允许 ±5 分钟时钟偏差）：
- `X-Schedule-Access-Key: <accessKey>`
- `X-Schedule-Timestamp: <epochSeconds>`
- `X-Schedule-Signature: <hexSignature>`

**Bash (`curl` + `openssl`) 触发任务示例**：
```bash
AK="admin"
SK="admin123456"
CTX="/demo" # 若无 context-path 则置空 ""
API_PATH="/schedule-admin/api/instances/order-sync-task/tenant-001/trigger"
TS=$(date +%s)

SIG=$(printf "POST\n%s\n%s" "$API_PATH" "$TS" | openssl dgst -sha256 -hmac "$SK" -hex | awk '{print $2}')

curl -X POST "http://127.0.0.1:8080${CTX}${API_PATH}" \
  -H "X-Schedule-Access-Key: ${AK}" \
  -H "X-Schedule-Timestamp: ${TS}" \
  -H "X-Schedule-Signature: ${SIG}"
```

### 核心 REST API 速览

基路径：`{contextPath}{schedule-admin.ui.path}/api`（默认 `/schedule-admin/api`）

| 模块 | 方法 | 路径 | 说明 |
| :--- | :--- | :--- | :--- |
| 公共/鉴权 | `GET` | `/public/config` | 查询前端初始化公共配置（免鉴权） |
| 公共/鉴权 | `POST` | `/auth/login` | AK/SK 登录换取无状态 Token（免鉴权） |
| 公共/鉴权 | `GET` | `/auth/me` | 校验当前登录凭证状态 |
| 概览仪表盘 | `GET` | `/dashboard/summary` | 获取蓝图统计、实例状态分布、今日指标与近 7 日趋势 |
| 任务蓝图 | `GET` | `/blueprints` | 获取全部已发现的任务蓝图列表 |
| 任务蓝图 | `GET` | `/blueprints/page` | 多条件分页检索任务蓝图 |
| 任务实例 | `GET` | `/instances` | 分页查询调度实例（合并运行态与配置态） |
| 任务实例 | `GET` | `/instances/{taskName}/{taskInstance}` | 获取单个实例详情 |
| 任务实例 | `POST` | `/instances` | 为动态蓝图创建调度实例 |
| 任务实例 | `PUT` | `/instances/{taskName}/{taskInstance}` | 修改动态实例 Cron、参数、备注及实例级告警配置 |
| 任务实例 | `POST` | `/instances/{taskName}/{taskInstance}/enable` | 启用动态实例（写入调度计划） |
| 任务实例 | `POST` | `/instances/{taskName}/{taskInstance}/disable` | 停用动态实例（移除运行计划，保留配置） |
| 任务实例 | `POST` | `/instances/{taskName}/{taskInstance}/trigger` | 立即触发一次任务执行（支持运行中实例及已停用实例单次试跑） |
| 任务实例 | `DELETE` | `/instances/{taskName}/{taskInstance}` | 取消调度并删除实例 |
| Cron 工具 | `POST` | `/cron/preview` | 校验 6 位 Cron 表达式并计算未来 N 次触发时间 |
| 执行日志 | `GET` | `/logs` | 多条件分页查询任务执行日志 |
| 执行日志 | `GET` | `/logs/{id}` | 查询单条日志详情（含入参快照与完整异常堆栈） |
| 告警通道 | `GET` | `/alert/channels` | 查询所有告警通道（含配置文件默认通道与数据库动态通道） |
| 告警通道 | `POST` | `/alert/channels` | 新增告警通道（`DINGTALK` / `WEBHOOK`） |
| 告警通道 | `PUT` | `/alert/channels/{channelId}` | 更新告警通道 |
| 告警通道 | `DELETE` | `/alert/channels/{channelId}` | 删除告警通道 |
| 告警通道 | `POST` | `/alert/channels/{channelId}/test` | 发送测试告警消息验证配置 |

---

## 状态告警与自定义扩展

1. **策略优先级**：**实例级告警策略**（新建/编辑动态实例时配置的是否告警、连续失败阈值、执行超时毫秒阈值、指定通道列表） **>** **全局默认告警策略**。
2. **自定义通知渠道（SPI）**：除了内置的 `DingTalkAlertNotifier` 与 `WebhookAlertNotifier`，业务方可以实现 `io.github.ryuunami.schedule.core.alert.AlertNotifier` 接口并注册为 Spring `@Bean`，即可无缝接管或扩展企业微信、飞书、邮件、短信等自定义通知逻辑。

---

## 本地源码构建与二次开发

### 1. 运行后端测试与打包（使用已有的前端产物）

```bash
# 运行全部单元测试与集成测试
./gradlew test

# 构建全部模块 JAR（若 schedule-admin-frontend/apps/web-tdesign/dist 已存在会自动打包进 starter）
./gradlew build
```
*(Windows PowerShell 请使用 `.\gradlew.bat test` / `.\gradlew.bat build`)*

### 2. 前后端全量联动构建

当你修改了 `schedule-admin-frontend` 前端代码，希望重新编译前端并自动同步打包进 `schedule-admin-starter` 时，添加 `-PbuildFrontend=true` 参数：

```bash
# 首次构建前先安装前端依赖
cd schedule-admin-frontend
pnpm install
cd ..

# 触发前端 pnpm build 并将 dist 同步封装进 schedule-admin-starter JAR
./gradlew build -PbuildFrontend=true
```

### 3. 本地启动示例工程 (`schedule-admin-example`)

示例工程默认使用 H2 内存库（`jdbc:h2:mem:schedule_admin;MODE=MySQL;DB_CLOSE_DELAY=-1`）零外部依赖运行，也可在 `schedule-admin-example/src/main/resources/application.yml` 中按需切换为 MySQL 或 PostgreSQL，然后执行：

```bash
./gradlew :schedule-admin-example:bootRun
```

启动后访问：`http://127.0.0.1:8080/demo/schedule-admin/`
- 示例默认账号（`AccessKey`）：`admin`
- 示例默认密钥（`SecretKey`）：`admin123456`

### 4. 前端独立热更新联调

```bash
cd schedule-admin-frontend
pnpm install
pnpm dev
```
> 前端开发服务器（`apps/web-tdesign/vite.config.ts`）默认将 `/schedule-admin/api` 代理至 `http://127.0.0.1:8080`；若后端示例设置了 `server.servlet.context-path: /demo`，联调时可将示例的 `context-path` 临时改为空，或将 `vite.config.ts` 中的 `proxy.target` 调整为 `http://127.0.0.1:8080/demo`。

---

## 架构设计文档

更多关于模块边界、表结构 ER 图、异步日志与告警流水线、动态 `runtime-config.js` 挂载原理等深入设计细节，请参阅 [docs/DESIGN.md](docs/DESIGN.md)。

---

## 开源协议

本项目基于 [MIT License](LICENSE) 开源。
