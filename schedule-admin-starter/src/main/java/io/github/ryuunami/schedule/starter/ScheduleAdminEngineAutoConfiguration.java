package io.github.ryuunami.schedule.starter;

import com.github.kagkarlsson.scheduler.boot.autoconfigure.DbSchedulerAutoConfiguration;
import com.github.kagkarlsson.scheduler.boot.config.DbSchedulerOverrides;
import com.github.kagkarlsson.scheduler.serializer.Jackson3Serializer;
import com.github.kagkarlsson.scheduler.task.TaskInstance;
import com.github.kagkarlsson.scheduler.task.helper.OneTimeTask;
import com.github.kagkarlsson.scheduler.task.helper.RecurringTask;
import com.github.kagkarlsson.scheduler.task.helper.RecurringTaskWithPersistentSchedule;
import com.github.kagkarlsson.scheduler.task.helper.Tasks;
import com.github.kagkarlsson.scheduler.task.schedule.CronSchedule;
import io.github.ryuunami.schedule.core.alert.AlertNotifier;
import io.github.ryuunami.schedule.core.alert.AlertService;
import io.github.ryuunami.schedule.core.alert.DingTalkAlertNotifier;
import io.github.ryuunami.schedule.core.alert.WebhookAlertNotifier;
import io.github.ryuunami.schedule.core.blueprint.TaskBlueprintRegistry;
import io.github.ryuunami.schedule.core.listener.ScheduleAdminSchedulerListener;
import io.github.ryuunami.schedule.core.model.AlertChannel;
import io.github.ryuunami.schedule.core.model.AlertChannelType;
import io.github.ryuunami.schedule.core.repository.AlertChannelRepository;
import io.github.ryuunami.schedule.core.repository.ExecutionLogRepository;
import io.github.ryuunami.schedule.core.repository.JobConfigRepository;
import io.github.ryuunami.schedule.core.repository.SnowflakeIdGenerator;
import io.github.ryuunami.schedule.core.repository.TableNameResolver;
import io.github.ryuunami.schedule.core.service.ManualTriggerTracker;
import io.github.ryuunami.schedule.core.task.DynamicTaskData;
import io.github.ryuunami.schedule.core.task.ManualTriggerPayload;
import io.github.ryuunami.schedule.core.task.ScheduleAdminTasks;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import javax.sql.DataSource;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.Executors;

/**
 * 调度引擎增强配置（在 {@link DbSchedulerAutoConfiguration} 之前装配）：
 * - 提供默认 {@link DbSchedulerOverrides}（Jackson3Serializer + 按需适配虚拟线程）
 * - 注册 JDBC 仓储、告警分发器与 {@link ScheduleAdminSchedulerListener}
 * - 注册内置一次性临时试跑任务与日志清理任务
 */
@Slf4j
@AutoConfiguration(
        after = {DataSourceAutoConfiguration.class, ScheduleAdminSchemaAutoConfiguration.class},
        before = DbSchedulerAutoConfiguration.class
)
@ConditionalOnBean(DataSource.class)
@ConditionalOnProperty(prefix = "schedule-admin", name = "enabled", havingValue = "true", matchIfMissing = true)
public class ScheduleAdminEngineAutoConfiguration {

    private static final JsonMapper INTERNAL_JSON_MAPPER = Jackson3Serializer.getDefaultJsonMapper();

    @Bean
    @ConditionalOnMissingBean(DbSchedulerOverrides.class)
    public DbSchedulerOverrides scheduleAdminDbSchedulerOverrides(
            @Value("${spring.threads.virtual.enabled:false}") boolean virtualThreadsEnabled) {
        DbSchedulerOverrides.Builder builder = DbSchedulerOverrides.builder()
                .serializer(new Jackson3Serializer());
        if (virtualThreadsEnabled) {
            builder.executorService(Executors.newVirtualThreadPerTaskExecutor());
            log.info("Schedule Admin enabled virtual-thread executor for db-scheduler");
        }
        return builder.build();
    }

    @Bean
    @ConditionalOnMissingBean
    public SnowflakeIdGenerator scheduleAdminIdGenerator() {
        return new SnowflakeIdGenerator();
    }

    @Bean
    @ConditionalOnMissingBean
    public ManualTriggerTracker scheduleAdminManualTriggerTracker() {
        return new ManualTriggerTracker();
    }

    @Bean
    @ConditionalOnMissingBean
    public JobConfigRepository scheduleAdminJobConfigRepository(DataSource dataSource, TableNameResolver tables) {
        return new JobConfigRepository(dataSource, tables);
    }

    @Bean
    @ConditionalOnMissingBean
    public ExecutionLogRepository scheduleAdminExecutionLogRepository(DataSource dataSource,
                                                                      TableNameResolver tables,
                                                                      SnowflakeIdGenerator idGenerator) {
        return new ExecutionLogRepository(dataSource, tables, idGenerator);
    }

    @Bean
    @ConditionalOnMissingBean
    public AlertChannelRepository scheduleAdminAlertChannelRepository(DataSource dataSource, TableNameResolver tables) {
        return new AlertChannelRepository(dataSource, tables);
    }

    @Bean(name = "scheduleAdminRestClient")
    @ConditionalOnMissingBean(name = "scheduleAdminRestClient")
    public RestClient scheduleAdminRestClient() {
        return RestClient.builder().build();
    }

    @Bean
    @ConditionalOnMissingBean(DingTalkAlertNotifier.class)
    public DingTalkAlertNotifier dingTalkAlertNotifier(
            @Qualifier("scheduleAdminRestClient") RestClient restClient) {
        return new DingTalkAlertNotifier(restClient, INTERNAL_JSON_MAPPER);
    }

    @Bean
    @ConditionalOnMissingBean(WebhookAlertNotifier.class)
    public WebhookAlertNotifier webhookAlertNotifier(
            @Qualifier("scheduleAdminRestClient") RestClient restClient) {
        return new WebhookAlertNotifier(restClient, INTERNAL_JSON_MAPPER);
    }

    @Bean
    @ConditionalOnMissingBean
    public AlertService scheduleAdminAlertService(
            AlertChannelRepository channelRepository,
            List<AlertNotifier> notifiers,
            ScheduleAdminProperties properties,
            @Value("${spring.application.name:schedule-admin}") String applicationName) {
        ScheduleAdminProperties.AlertProperties alertProps = properties.getAlert();
        ScheduleAdminProperties.DingTalkProperties dt = alertProps.getDingtalk();

        AlertChannel defaultYmlChannel = null;
        if (dt.getWebhookUrl() != null && !dt.getWebhookUrl().isBlank()) {
            defaultYmlChannel = AlertChannel.builder()
                    .channelId(AlertService.DEFAULT_YML_CHANNEL_ID)
                    .channelName(dt.getChannelName())
                    .channelType(AlertChannelType.DINGTALK)
                    .webhookUrl(dt.getWebhookUrl().trim())
                    .secret(dt.getSecret())
                    .atMobiles(String.join(",", dt.getAtMobiles()))
                    .atAll(dt.isAtAll())
                    .enabled(dt.isEnabled())
                    .defaultChannel(true)
                    .cooldownMinutes(alertProps.getDefaultCooldownMinutes())
                    .notifyOnFailure(dt.isNotifyOnFailure())
                    .notifyOnDead(dt.isNotifyOnDead())
                    .notifyOnRecovery(dt.isNotifyOnRecovery())
                    .notifyOnSuccess(dt.isNotifyOnSuccess())
                    .readOnly(true)
                    .build();
        }

        return new AlertService(
                channelRepository,
                notifiers,
                defaultYmlChannel,
                alertProps.isEnabled(),
                alertProps.getDefaultFailThreshold(),
                alertProps.getDefaultCooldownMinutes(),
                applicationName);
    }

    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    public ScheduleAdminSchedulerListener scheduleAdminSchedulerListener(
            ExecutionLogRepository logRepository,
            JobConfigRepository jobConfigRepository,
            AlertService alertService,
            ManualTriggerTracker manualTriggerTracker,
            ScheduleAdminProperties properties) {
        ScheduleAdminProperties.LogProperties logProps = properties.getLog();
        return new ScheduleAdminSchedulerListener(
                logRepository,
                jobConfigRepository,
                alertService,
                manualTriggerTracker,
                INTERNAL_JSON_MAPPER,
                logProps.isEnabled(),
                logProps.getAsyncThreads(),
                logProps.getQueueCapacity());
    }

    /**
     * 内置一次性临时试跑代理任务：支持对已停用的动态周期任务执行一次独立试跑而不开启原周期调度。
     * 通过 ObjectProvider 延迟获取 TaskBlueprintRegistry，避免与 Scheduler 启动产生循环依赖。
     */
    @Bean(name = "scheduleAdminManualTriggerTask")
    @ConditionalOnMissingBean(name = "scheduleAdminManualTriggerTask")
    public OneTimeTask<ManualTriggerPayload> scheduleAdminManualTriggerTask(
            ObjectProvider<TaskBlueprintRegistry> registryProvider) {
        return Tasks.oneTime(ScheduleAdminTasks.MANUAL_TRIGGER_TASK_NAME, ManualTriggerPayload.class)
                .execute((taskInstance, executionContext) -> {
                    ManualTriggerPayload payload = taskInstance.getData();
                    if (payload == null) {
                        return;
                    }
                    TaskBlueprintRegistry registry = registryProvider.getObject();
                    RecurringTaskWithPersistentSchedule<DynamicTaskData> target = registry
                            .findDynamicTask(payload.getTargetTaskName())
                            .orElseThrow(() -> new IllegalStateException(
                                    "Target dynamic task not found: " + payload.getTargetTaskName()));
                    TaskInstance<DynamicTaskData> synthetic = new TaskInstance<>(
                            payload.getTargetTaskName(),
                            payload.getTargetTaskInstance(),
                            payload.getTaskData());
                    target.execute(synthetic, executionContext);
                });
    }

    /**
     * 内置过期执行日志定时清理任务。
     */
    @Bean(name = "scheduleAdminLogCleanupTask")
    @ConditionalOnMissingBean(name = "scheduleAdminLogCleanupTask")
    @ConditionalOnProperty(prefix = "schedule-admin.log", name = "auto-cleanup", havingValue = "true", matchIfMissing = true)
    public RecurringTask<Void> scheduleAdminLogCleanupTask(ExecutionLogRepository logRepository,
                                                           ScheduleAdminProperties properties) {
        CronSchedule schedule = new CronSchedule(properties.getLog().getCleanupCron(), ZoneId.systemDefault());
        int retentionDays = Math.max(1, properties.getLog().getRetentionDays());
        return Tasks.recurring(ScheduleAdminTasks.LOG_CLEANUP_TASK_NAME, schedule)
                .execute((taskInstance, executionContext) -> {
                    Instant cutoff = Instant.now().minus(retentionDays, ChronoUnit.DAYS);
                    int deleted = logRepository.deleteOlderThanInBatches(cutoff, 1000);
                    if (deleted > 0) {
                        log.info("Schedule Admin cleaned up {} expired execution logs older than {} days",
                                deleted, retentionDays);
                    }
                });
    }
}
