-- ============================================================================
-- Schedule Admin 数据库初始化脚本 (MySQL 8.x)
-- 包含 db-scheduler 原生调度表及 schedule-admin 管理扩展表
-- ============================================================================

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
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = 'db-scheduler 原生运行态任务表';

CREATE TABLE IF NOT EXISTS schedule_admin_job_config (
    task_name            VARCHAR(100) NOT NULL COMMENT '蓝图任务名称',
    task_instance        VARCHAR(100) NOT NULL COMMENT '任务实例ID',
    display_name         VARCHAR(200) NULL COMMENT '实例显示名称',
    cron_expression      VARCHAR(120) NOT NULL COMMENT 'Cron表达式(6位)',
    time_zone            VARCHAR(64)  NOT NULL DEFAULT 'Asia/Shanghai' COMMENT '时区ID',
    task_params          TEXT         NULL COMMENT '任务入参(JSON)',
    enabled              TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '是否启用: 1启用 0停用',
    alert_enabled        TINYINT(1)   NULL COMMENT '是否开启告警(NULL继承全局)',
    alert_fail_threshold INT          NULL COMMENT '连续失败告警阈值(NULL继承全局)',
    timeout_threshold_ms BIGINT       NULL COMMENT '超时告警阈值毫秒(NULL不校验)',
    alert_channel_ids    VARCHAR(500) NULL COMMENT '指定告警通道ID列表(逗号分隔,空则使用默认通道)',
    remark               VARCHAR(500) NULL COMMENT '备注说明',
    updated_by           VARCHAR(64)  NULL COMMENT '最后操作人',
    created_time         DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_time         DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (task_name, task_instance),
    INDEX idx_sajc_enabled (enabled)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '调度任务实例配置表';

CREATE TABLE IF NOT EXISTS schedule_admin_execution_log (
    id                   BIGINT       NOT NULL COMMENT '分布式雪花ID',
    task_name            VARCHAR(100) NOT NULL COMMENT '蓝图任务名称',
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
    created_time         DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    PRIMARY KEY (id),
    INDEX idx_sael_task_start (task_name, task_instance, start_time DESC),
    INDEX idx_sael_status_start (status, start_time DESC),
    INDEX idx_sael_created (created_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '定时任务执行日志表';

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
    created_time        DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_time        DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (channel_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '调度告警通道配置表';
