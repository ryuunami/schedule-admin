-- ============================================================================
-- Schedule Admin 数据库初始化脚本 (PostgreSQL 15+)
-- 包含 db-scheduler 原生调度表及 schedule-admin 管理扩展表
-- ============================================================================

CREATE TABLE IF NOT EXISTS scheduled_tasks (
    task_name            TEXT                     NOT NULL,
    task_instance        TEXT                     NOT NULL,
    task_data            BYTEA,
    execution_time       TIMESTAMP WITH TIME ZONE NOT NULL,
    picked               BOOLEAN                  NOT NULL,
    picked_by            TEXT,
    last_success         TIMESTAMP WITH TIME ZONE,
    last_failure         TIMESTAMP WITH TIME ZONE,
    consecutive_failures INT,
    last_heartbeat       TIMESTAMP WITH TIME ZONE,
    version              BIGINT                   NOT NULL,
    priority             SMALLINT,
    PRIMARY KEY (task_name, task_instance)
);

CREATE INDEX IF NOT EXISTS execution_time_idx ON scheduled_tasks (execution_time);
CREATE INDEX IF NOT EXISTS last_heartbeat_idx ON scheduled_tasks (last_heartbeat);
CREATE INDEX IF NOT EXISTS priority_execution_time_idx ON scheduled_tasks (priority DESC, execution_time ASC);

CREATE TABLE IF NOT EXISTS schedule_admin_job_config (
    task_name            VARCHAR(100)             NOT NULL,
    task_instance        VARCHAR(100)             NOT NULL,
    display_name         VARCHAR(200),
    cron_expression      VARCHAR(120)             NOT NULL,
    time_zone            VARCHAR(64)              NOT NULL DEFAULT 'Asia/Shanghai',
    task_params          TEXT,
    enabled              BOOLEAN                  NOT NULL DEFAULT TRUE,
    alert_enabled        BOOLEAN,
    alert_fail_threshold INT,
    timeout_threshold_ms BIGINT,
    alert_channel_ids    VARCHAR(500),
    remark               VARCHAR(500),
    updated_by           VARCHAR(64),
    created_time         TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_time         TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (task_name, task_instance)
);

CREATE INDEX IF NOT EXISTS idx_sajc_enabled ON schedule_admin_job_config (enabled);

CREATE TABLE IF NOT EXISTS schedule_admin_execution_log (
    id                   BIGINT                   NOT NULL,
    task_name            VARCHAR(100)             NOT NULL,
    task_instance        VARCHAR(100)             NOT NULL,
    display_name         VARCHAR(200),
    trigger_type         VARCHAR(20)              NOT NULL DEFAULT 'SCHEDULED',
    picked_by            VARCHAR(64),
    task_params          TEXT,
    execution_time       TIMESTAMP WITH TIME ZONE NOT NULL,
    start_time           TIMESTAMP WITH TIME ZONE NOT NULL,
    end_time             TIMESTAMP WITH TIME ZONE NOT NULL,
    duration_ms          BIGINT                   NOT NULL,
    status               VARCHAR(20)              NOT NULL,
    exception_class      VARCHAR(255),
    exception_message    TEXT,
    exception_stacktrace TEXT,
    created_time         TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

CREATE INDEX IF NOT EXISTS idx_sael_task_start ON schedule_admin_execution_log (task_name, task_instance, start_time DESC);
CREATE INDEX IF NOT EXISTS idx_sael_status_start ON schedule_admin_execution_log (status, start_time DESC);
CREATE INDEX IF NOT EXISTS idx_sael_created ON schedule_admin_execution_log (created_time);

CREATE TABLE IF NOT EXISTS schedule_admin_alert_channel (
    channel_id          VARCHAR(64)              NOT NULL,
    channel_name        VARCHAR(128)             NOT NULL,
    channel_type        VARCHAR(32)              NOT NULL,
    webhook_url         VARCHAR(512)             NOT NULL,
    secret              VARCHAR(255),
    at_mobiles          VARCHAR(500),
    at_all              BOOLEAN                  NOT NULL DEFAULT FALSE,
    enabled             BOOLEAN                  NOT NULL DEFAULT TRUE,
    is_default          BOOLEAN                  NOT NULL DEFAULT FALSE,
    cooldown_minutes    INT                      NOT NULL DEFAULT 10,
    notify_on_failure   BOOLEAN                  NOT NULL DEFAULT TRUE,
    notify_on_dead      BOOLEAN                  NOT NULL DEFAULT TRUE,
    notify_on_recovery  BOOLEAN                  NOT NULL DEFAULT TRUE,
    notify_on_success   BOOLEAN                  NOT NULL DEFAULT FALSE,
    created_time        TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_time        TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (channel_id)
);
