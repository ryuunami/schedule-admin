package io.github.ryuunami.schedule.starter;

import com.github.kagkarlsson.scheduler.Scheduler;
import com.github.kagkarlsson.scheduler.boot.autoconfigure.DbSchedulerAutoConfiguration;
import com.github.kagkarlsson.scheduler.serializer.Jackson3Serializer;
import com.github.kagkarlsson.scheduler.task.helper.OneTimeTask;
import io.github.ryuunami.schedule.core.blueprint.TaskBlueprintRegistry;
import io.github.ryuunami.schedule.core.repository.ExecutionLogRepository;
import io.github.ryuunami.schedule.core.repository.JobConfigRepository;
import io.github.ryuunami.schedule.core.service.CronScheduleService;
import io.github.ryuunami.schedule.core.service.DashboardService;
import io.github.ryuunami.schedule.core.service.ExecutionLogService;
import io.github.ryuunami.schedule.core.service.JobManagementService;
import io.github.ryuunami.schedule.core.service.ManualTriggerTracker;
import io.github.ryuunami.schedule.core.task.ManualTriggerPayload;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import tools.jackson.databind.json.JsonMapper;

/**
 * 调度业务服务自动装配（在 {@link DbSchedulerAutoConfiguration} 创建 Scheduler 后装配）。
 */
@AutoConfiguration(after = DbSchedulerAutoConfiguration.class)
@ConditionalOnBean(Scheduler.class)
@ConditionalOnProperty(prefix = "schedule-admin", name = "enabled", havingValue = "true", matchIfMissing = true)
public class ScheduleAdminCoreAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public TaskBlueprintRegistry scheduleAdminTaskBlueprintRegistry(ApplicationContext applicationContext) {
        return new TaskBlueprintRegistry(applicationContext);
    }

    @Bean
    @ConditionalOnMissingBean
    public CronScheduleService scheduleAdminCronScheduleService() {
        return new CronScheduleService();
    }

    @Bean
    @ConditionalOnMissingBean
    public JobManagementService scheduleAdminJobManagementService(
            Scheduler scheduler,
            TaskBlueprintRegistry blueprintRegistry,
            JobConfigRepository jobConfigRepository,
            CronScheduleService cronScheduleService,
            ManualTriggerTracker manualTriggerTracker,
            @Qualifier("scheduleAdminManualTriggerTask") ObjectProvider<OneTimeTask<ManualTriggerPayload>> manualTaskProvider,
            ObjectProvider<JsonMapper> jsonMapperProvider) {
        return new JobManagementService(
                scheduler,
                blueprintRegistry,
                jobConfigRepository,
                cronScheduleService,
                manualTriggerTracker,
                manualTaskProvider.getIfAvailable(),
                jsonMapperProvider.getIfAvailable(Jackson3Serializer::getDefaultJsonMapper));
    }

    @Bean
    @ConditionalOnMissingBean
    public ExecutionLogService scheduleAdminExecutionLogService(ExecutionLogRepository logRepository) {
        return new ExecutionLogService(logRepository);
    }

    @Bean
    @ConditionalOnMissingBean
    public DashboardService scheduleAdminDashboardService(JobManagementService jobManagementService,
                                                          ExecutionLogRepository logRepository) {
        return new DashboardService(jobManagementService, logRepository);
    }

    @Bean
    @ConditionalOnProperty(prefix = "schedule-admin", name = "reconcile-on-startup", havingValue = "true", matchIfMissing = true)
    public ApplicationRunner scheduleAdminReconcileRunner(JobManagementService jobManagementService) {
        return args -> jobManagementService.reconcileEnabledJobs();
    }
}
