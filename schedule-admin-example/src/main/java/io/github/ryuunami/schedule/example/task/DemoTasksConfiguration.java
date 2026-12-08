package io.github.ryuunami.schedule.example.task;

import com.github.kagkarlsson.scheduler.task.helper.OneTimeTask;
import com.github.kagkarlsson.scheduler.task.helper.RecurringTask;
import com.github.kagkarlsson.scheduler.task.helper.RecurringTaskWithPersistentSchedule;
import com.github.kagkarlsson.scheduler.task.helper.Tasks;
import com.github.kagkarlsson.scheduler.task.schedule.FixedDelay;
import io.github.ryuunami.schedule.core.annotation.TaskMeta;
import io.github.ryuunami.schedule.core.task.DynamicTaskData;
import io.github.ryuunami.schedule.core.task.ScheduleAdminTasks;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.Instant;

/**
 * 示例任务蓝图配置：演示动态 Cron 蓝图、原生静态周期任务与一次性任务的零侵入自动发现。
 */
@Slf4j
@Configuration
public class DemoTasksConfiguration {

    private static final JsonMapper JSON_MAPPER = new JsonMapper();

    @Bean
    @TaskMeta(
            displayName = "订单数据同步",
            group = "etl",
            description = "按批次拉取增量订单并同步至分析库，支持在页面动态创建多个分片/租户实例",
            paramExample = "{\"tenantId\":\"t-001\",\"batchSize\":500}"
    )
    public RecurringTaskWithPersistentSchedule<DynamicTaskData> orderSyncTask() {
        return ScheduleAdminTasks.dynamicTask("order-sync-task")
                .execute((taskInstance, executionContext) -> {
                    DynamicTaskData data = taskInstance.getData();
                    log.info("[order-sync-task] 执行实例 [{}]，参数: {}",
                            taskInstance.getId(), data != null ? data.getParams() : "{}");
                });
    }

    @Bean
    @TaskMeta(
            displayName = "每日报表汇总",
            group = "report",
            description = "生成业务日报；参数中包含 \"simulateFail\":true 时将主动抛出异常以演示日志与告警",
            paramExample = "{\"reportType\":\"daily\",\"simulateFail\":false}"
    )
    public RecurringTaskWithPersistentSchedule<DynamicTaskData> reportGenerateTask() {
        return ScheduleAdminTasks.dynamicTask("report-generate-task")
                .execute((taskInstance, executionContext) -> {
                    DynamicTaskData data = taskInstance.getData();
                    String params = data != null ? data.getParams() : "";
                    log.info("[report-generate-task] 开始执行实例 [{}]，参数: {}", taskInstance.getId(), params);
                    if (params != null && params.contains("\"simulateFail\":true")) {
                        throw new IllegalStateException("模拟报表生成失败：下游数据源超时");
                    }
                });
    }

    @Bean
    @TaskMeta(
            displayName = "长耗时任务模拟（2分钟）",
            group = "demo",
            description = "模拟耗时较长的任务（默认耗时 120 秒返回），用于测试 db-scheduler 周期重叠跳过、并发槽位占用与超时告警行为；可通过参数自定义 durationSeconds 与 progressIntervalSeconds",
            paramExample = "{\"durationSeconds\":120,\"progressIntervalSeconds\":30}"
    )
    public RecurringTaskWithPersistentSchedule<DynamicTaskData> longRunningDemoTask() {
        return ScheduleAdminTasks.dynamicTask("long-running-demo-task")
                .execute((taskInstance, executionContext) -> {
                    DynamicTaskData data = taskInstance.getData();
                    String params = data != null ? data.getParams() : null;
                    int durationSeconds = parsePositiveInt(params, "durationSeconds", 120);
                    int progressIntervalSeconds = parsePositiveInt(params, "progressIntervalSeconds", 30);

                    Instant scheduledTime = executionContext.getExecution().executionTime;
                    Instant start = Instant.now();
                    log.info("[long-running-demo-task] 开始执行实例 [{}]，线程 [{}]，计划触发时间: {}，预计耗时: {}s，参数: {}",
                            taskInstance.getId(), Thread.currentThread().getName(),
                            scheduledTime, durationSeconds, params != null ? params : "{}");

                    int elapsed = 0;
                    try {
                        while (elapsed < durationSeconds) {
                            int sleepStep = Math.min(progressIntervalSeconds, durationSeconds - elapsed);
                            Thread.sleep(sleepStep * 1000L);
                            elapsed += sleepStep;
                            if (elapsed < durationSeconds) {
                                log.info("[long-running-demo-task] 实例 [{}] 执行中... 已耗时 {}s / {}s",
                                        taskInstance.getId(), elapsed, durationSeconds);
                            }
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        long actualMs = Duration.between(start, Instant.now()).toMillis();
                        log.warn("[long-running-demo-task] 实例 [{}] 执行被中断，已耗时 {}ms", taskInstance.getId(), actualMs);
                        throw new IllegalStateException("长耗时模拟任务被中断，已耗时 " + actualMs + "ms", e);
                    }

                    long totalMs = Duration.between(start, Instant.now()).toMillis();
                    log.info("[long-running-demo-task] 实例 [{}] 执行完成，实际耗时 {}ms", taskInstance.getId(), totalMs);
                });
    }

    @Bean
    @TaskMeta(
            displayName = "系统健康巡检",
            group = "ops",
            description = "db-scheduler 原生固定周期任务（每 5 分钟执行一次）"
    )
    public RecurringTask<Void> systemHealthCheckTask() {
        return Tasks.recurring("system-health-check", FixedDelay.of(Duration.ofMinutes(5)))
                .execute((taskInstance, executionContext) ->
                        log.info("[system-health-check] 执行系统健康巡检完成"));
    }

    @Bean
    @TaskMeta(
            displayName = "异步延迟通知",
            group = "notify",
            description = "db-scheduler 原生一次性延迟任务示例"
    )
    public OneTimeTask<String> asyncNotifyTask() {
        return Tasks.oneTime("async-notify-task", String.class)
                .execute((taskInstance, executionContext) ->
                        log.info("[async-notify-task] 发送一次性通知 [{}]: {}",
                                taskInstance.getId(), taskInstance.getData()));
    }

    private static int parsePositiveInt(String json, String fieldName, int defaultValue) {
        if (json == null || json.isBlank()) {
            return defaultValue;
        }
        try {
            JsonNode node = JSON_MAPPER.readTree(json).path(fieldName);
            if (node.isNumber()) {
                int val = node.asInt();
                return val > 0 ? val : defaultValue;
            }
        } catch (Exception ignored) {
            // 参数非 JSON 或字段缺失时回退默认值
        }
        return defaultValue;
    }
}
