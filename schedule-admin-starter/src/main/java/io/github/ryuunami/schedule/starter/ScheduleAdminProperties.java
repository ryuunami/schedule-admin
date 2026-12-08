package io.github.ryuunami.schedule.starter;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Schedule Admin 统一配置属性（前缀：schedule-admin）。
 */
@Data
@ConfigurationProperties(prefix = "schedule-admin")
public class ScheduleAdminProperties {

    /**
     * 是否启用 Schedule Admin 总开关。
     */
    private boolean enabled = true;

    /**
     * 启动时是否自动对齐 schedule_admin_job_config 中已启用的动态任务到 scheduled_tasks 表。
     */
    private boolean reconcileOnStartup = true;

    private UiProperties ui = new UiProperties();
    private AuthProperties auth = new AuthProperties();
    private SchemaProperties schema = new SchemaProperties();
    private LogProperties log = new LogProperties();
    private AlertProperties alert = new AlertProperties();

    @Data
    public static class UiProperties {
        /**
         * 是否启用管理页面与后端管理 API。
         */
        private boolean enabled = true;

        /**
         * 管理页面及接口挂载路径（相对于 server.servlet.context-path），默认 /schedule-admin。
         */
        private String path = "/schedule-admin";

        /**
         * 控制台标题。
         */
        private String title = "Schedule Admin";
    }

    @Data
    public static class AuthProperties {
        /**
         * 是否启用 AK/SK 访问权限校验。
         */
        private boolean enabled = true;

        /**
         * 访问密钥 ID（留空且开启鉴权时将在启动时自动生成并打印至日志）。
         */
        private String accessKey = "";

        /**
         * 访问密钥 Secret（留空且开启鉴权时将在启动时自动生成并打印至日志）。
         */
        private String secretKey = "";

        /**
         * 登录后签发的无状态 Token 有效期。
         */
        private Duration tokenTtl = Duration.ofHours(12);

        /**
         * 是否允许外部系统通过 X-Schedule-Access-Key / Timestamp / Signature 请求头直调 API。
         */
        private boolean allowHeaderSignature = true;
    }

    @Data
    public static class SchemaProperties {
        /**
         * 是否在启动时自动执行内置建表脚本（默认 false，开发/示例环境可设为 true）。
         */
        private boolean autoInit = false;

        /**
         * 可选自建表前缀（仅作用于 schedule_admin_* 三张管理表，不影响 db-scheduler 原生表）。
         */
        private String tablePrefix = "";
    }

    @Data
    public static class LogProperties {
        /**
         * 是否开启任务执行日志采集与持久化。
         */
        private boolean enabled = true;

        /**
         * 执行日志保留天数。
         */
        private int retentionDays = 30;

        /**
         * 是否自动注册定时清理过期日志的内置任务。
         */
        private boolean autoCleanup = true;

        /**
         * 过期日志清理任务 Cron 表达式（默认每天凌晨 3 点）。
         */
        private String cleanupCron = "0 0 3 * * *";

        /**
         * 异步日志写入线程数。
         */
        private int asyncThreads = 4;

        /**
         * 异步日志队列容量。
         */
        private int queueCapacity = 5000;
    }

    @Data
    public static class AlertProperties {
        /**
         * 是否开启任务执行状态预警。
         */
        private boolean enabled = true;

        /**
         * 默认连续失败达到该次数才触发失败告警。
         */
        private int defaultFailThreshold = 1;

        /**
         * 默认告警冷却静默时间（分钟），防止同类故障反复轰炸。
         */
        private int defaultCooldownMinutes = 10;

        /**
         * 可选的配置文件默认钉钉机器人通道。
         */
        private DingTalkProperties dingtalk = new DingTalkProperties();
    }

    @Data
    public static class DingTalkProperties {
        private boolean enabled = false;
        private String channelName = "默认钉钉告警";
        private String webhookUrl = "";
        private String secret = "";
        private List<String> atMobiles = new ArrayList<>();
        private boolean atAll = false;
        private boolean notifyOnFailure = true;
        private boolean notifyOnDead = true;
        private boolean notifyOnRecovery = true;
        private boolean notifyOnSuccess = false;
    }
}
