package io.github.ryuunami.schedule.core.listener;

import com.github.kagkarlsson.scheduler.event.AbstractSchedulerListener;
import com.github.kagkarlsson.scheduler.task.Execution;
import com.github.kagkarlsson.scheduler.task.ExecutionComplete;
import io.github.ryuunami.schedule.core.alert.AlertService;
import io.github.ryuunami.schedule.core.model.AlertEventType;
import io.github.ryuunami.schedule.core.model.AlertMessage;
import io.github.ryuunami.schedule.core.model.ExecutionLog;
import io.github.ryuunami.schedule.core.model.ExecutionStatus;
import io.github.ryuunami.schedule.core.model.JobConfig;
import io.github.ryuunami.schedule.core.model.TriggerType;
import io.github.ryuunami.schedule.core.repository.ExecutionLogRepository;
import io.github.ryuunami.schedule.core.repository.JobConfigRepository;
import io.github.ryuunami.schedule.core.service.ManualTriggerTracker;
import io.github.ryuunami.schedule.core.task.DynamicTaskData;
import io.github.ryuunami.schedule.core.task.ManualTriggerPayload;
import io.github.ryuunami.schedule.core.task.ScheduleAdminTasks;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.json.JsonMapper;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * db-scheduler 全局执行监听器：
 * 负责异步落库任务执行日志，并异步驱动状态预警引擎（失败、死任务、超时、故障恢复、成功通知）。
 */
@Slf4j
public class ScheduleAdminSchedulerListener extends AbstractSchedulerListener implements AutoCloseable {

    private static final int MAX_PARAMS_LENGTH = 16_384;
    private static final int MAX_STACKTRACE_LENGTH = 65_535;

    private final ExecutionLogRepository logRepository;
    private final JobConfigRepository jobConfigRepository;
    private final AlertService alertService;
    private final ManualTriggerTracker manualTriggerTracker;
    private final JsonMapper jsonMapper;
    private final boolean logEnabled;
    private final ExecutorService logExecutor;
    private final ExecutorService alertExecutor;

    public ScheduleAdminSchedulerListener(ExecutionLogRepository logRepository,
                                          JobConfigRepository jobConfigRepository,
                                          AlertService alertService,
                                          ManualTriggerTracker manualTriggerTracker,
                                          JsonMapper jsonMapper,
                                          boolean logEnabled,
                                          int logThreads,
                                          int logQueueCapacity) {
        this.logRepository = logRepository;
        this.jobConfigRepository = jobConfigRepository;
        this.alertService = alertService;
        this.manualTriggerTracker = manualTriggerTracker;
        this.jsonMapper = jsonMapper;
        this.logEnabled = logEnabled;

        int threads = Math.max(1, logThreads);
        int capacity = Math.max(100, logQueueCapacity);
        this.logExecutor = new ThreadPoolExecutor(
                threads, threads, 0L, TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>(capacity),
                r -> {
                    Thread t = new Thread(r, "schedule-admin-log-writer");
                    t.setDaemon(true);
                    return t;
                },
                new ThreadPoolExecutor.CallerRunsPolicy());

        this.alertExecutor = new ThreadPoolExecutor(
                2, 4, 30L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(1000),
                r -> {
                    Thread t = new Thread(r, "schedule-admin-alert-dispatcher");
                    t.setDaemon(true);
                    return t;
                },
                (r, executor) -> log.error("Alert dispatch queue full, dropping alert task"));
    }

    @Override
    public void onExecutionComplete(ExecutionComplete executionComplete) {
        Execution execution = executionComplete.getExecution();
        String rawTaskName = execution.getTaskName();
        String rawInstanceId = execution.getId();
        Object rawData = execution.taskInstance.getData();

        // 跳过日志清理等内部维护任务的成功记录，仅在失败时留痕
        if (ScheduleAdminTasks.LOG_CLEANUP_TASK_NAME.equals(rawTaskName)
                && executionComplete.getResult() == ExecutionComplete.Result.OK) {
            return;
        }

        // 若是已停用实例的临时试跑代理任务，还原原始蓝图名、实例名与参数
        String taskName = rawTaskName;
        String taskInstance = rawInstanceId;
        Object effectiveData = rawData;
        TriggerType triggerType;

        if (ScheduleAdminTasks.MANUAL_TRIGGER_TASK_NAME.equals(rawTaskName)
                && rawData instanceof ManualTriggerPayload payload) {
            taskName = payload.getTargetTaskName();
            taskInstance = payload.getTargetTaskInstance();
            effectiveData = payload.getTaskData();
            triggerType = TriggerType.MANUAL;
        } else {
            boolean marked = manualTriggerTracker.consumeManualMark(taskName, taskInstance);
            triggerType = marked ? TriggerType.MANUAL : TriggerType.SCHEDULED;
        }

        Instant endTime = executionComplete.getTimeDone();
        Duration duration = executionComplete.getDuration();
        long durationMs = duration != null ? duration.toMillis() : 0L;
        Instant startTime = (endTime != null && duration != null) ? endTime.minus(duration) : Instant.now();

        boolean succeeded = executionComplete.getResult() == ExecutionComplete.Result.OK;
        Throwable cause = executionComplete.getCause().orElse(null);

        String displayName = (effectiveData instanceof DynamicTaskData d) ? d.getDisplayName() : null;
        String paramsText = formatParams(effectiveData);

        final String finalTaskName = taskName;
        final String finalTaskInstance = taskInstance;
        final int previousConsecutiveFailures = execution.consecutiveFailures;
        final int currentConsecutiveFailures = succeeded ? 0 : (previousConsecutiveFailures + 1);

        ExecutionLog record = ExecutionLog.builder()
                .taskName(finalTaskName)
                .taskInstance(finalTaskInstance)
                .displayName(displayName)
                .triggerType(triggerType)
                .pickedBy(execution.pickedBy)
                .taskParams(paramsText)
                .executionTime(execution.executionTime)
                .startTime(startTime)
                .endTime(endTime != null ? endTime : Instant.now())
                .durationMs(durationMs)
                .status(succeeded ? ExecutionStatus.SUCCESS : ExecutionStatus.FAILED)
                .exceptionClass(cause != null ? cause.getClass().getName() : null)
                .exceptionMessage(cause != null ? truncate(cause.getMessage(), 4000) : null)
                .exceptionStacktrace(cause != null ? truncate(stackTraceToString(cause), MAX_STACKTRACE_LENGTH) : null)
                .createdTime(Instant.now())
                .build();

        if (logEnabled && logRepository != null) {
            logExecutor.submit(() -> {
                try {
                    if (record.getDisplayName() == null) {
                        jobConfigRepository.findById(finalTaskName, finalTaskInstance)
                                .ifPresent(cfg -> record.setDisplayName(cfg.getDisplayName()));
                    }
                    logRepository.insert(record);
                } catch (Throwable t) {
                    log.error("Failed to persist execution log for [{}/{}]: {}",
                            finalTaskName, finalTaskInstance, t.getMessage(), t);
                }
            });
        }

        if (alertService != null) {
            alertExecutor.submit(() -> {
                try {
                    Optional<JobConfig> cfgOpt = jobConfigRepository.findById(finalTaskName, finalTaskInstance);
                    JobConfig cfg = cfgOpt.orElse(null);
                    String resolvedDisplay = record.getDisplayName() != null
                            ? record.getDisplayName()
                            : (cfg != null ? cfg.getDisplayName() : null);

                    if (!succeeded) {
                        alertService.evaluateAndNotify(AlertMessage.builder()
                                .eventType(AlertEventType.FAILURE)
                                .taskName(finalTaskName)
                                .taskInstance(finalTaskInstance)
                                .displayName(resolvedDisplay)
                                .pickedBy(execution.pickedBy)
                                .executionTime(execution.executionTime)
                                .startTime(startTime)
                                .endTime(record.getEndTime())
                                .durationMs(durationMs)
                                .consecutiveFailures(currentConsecutiveFailures)
                                .exceptionClass(record.getExceptionClass())
                                .exceptionMessage(record.getExceptionMessage())
                                .build(), cfg);
                    } else {
                        // 超时告警判定
                        if (cfg != null && cfg.getTimeoutThresholdMs() != null
                                && cfg.getTimeoutThresholdMs() > 0
                                && durationMs > cfg.getTimeoutThresholdMs()) {
                            alertService.evaluateAndNotify(AlertMessage.builder()
                                    .eventType(AlertEventType.TIMEOUT)
                                    .taskName(finalTaskName)
                                    .taskInstance(finalTaskInstance)
                                    .displayName(resolvedDisplay)
                                    .pickedBy(execution.pickedBy)
                                    .executionTime(execution.executionTime)
                                    .startTime(startTime)
                                    .endTime(record.getEndTime())
                                    .durationMs(durationMs)
                                    .summary("实际耗时 " + durationMs + "ms 超过阈值 " + cfg.getTimeoutThresholdMs() + "ms")
                                    .build(), cfg);
                        }
                        // 连续失败后的恢复通知
                        if (previousConsecutiveFailures > 0) {
                            alertService.evaluateAndNotify(AlertMessage.builder()
                                    .eventType(AlertEventType.RECOVERY)
                                    .taskName(finalTaskName)
                                    .taskInstance(finalTaskInstance)
                                    .displayName(resolvedDisplay)
                                    .pickedBy(execution.pickedBy)
                                    .executionTime(execution.executionTime)
                                    .startTime(startTime)
                                    .endTime(record.getEndTime())
                                    .durationMs(durationMs)
                                    .summary("此前连续失败 " + previousConsecutiveFailures + " 次，本次已恢复执行成功")
                                    .build(), cfg);
                        } else {
                            // 成功通知（通道默认关闭，按需开启）
                            alertService.evaluateAndNotify(AlertMessage.builder()
                                    .eventType(AlertEventType.SUCCESS)
                                    .taskName(finalTaskName)
                                    .taskInstance(finalTaskInstance)
                                    .displayName(resolvedDisplay)
                                    .pickedBy(execution.pickedBy)
                                    .executionTime(execution.executionTime)
                                    .startTime(startTime)
                                    .endTime(record.getEndTime())
                                    .durationMs(durationMs)
                                    .build(), cfg);
                        }
                    }
                } catch (Throwable t) {
                    log.error("Failed to evaluate/dispatch alert for [{}/{}]: {}",
                            finalTaskName, finalTaskInstance, t.getMessage(), t);
                }
            });
        }
    }

    @Override
    public void onExecutionDead(Execution execution) {
        String taskName = execution.getTaskName();
        String taskInstance = execution.getId();
        Instant now = Instant.now();

        if (logEnabled && logRepository != null) {
            logExecutor.submit(() -> {
                try {
                    String displayName = jobConfigRepository.findById(taskName, taskInstance)
                            .map(JobConfig::getDisplayName)
                            .orElse(null);
                    logRepository.insert(ExecutionLog.builder()
                            .taskName(taskName)
                            .taskInstance(taskInstance)
                            .displayName(displayName)
                            .triggerType(TriggerType.SCHEDULED)
                            .pickedBy(execution.pickedBy)
                            .taskParams(formatParams(execution.taskInstance.getData()))
                            .executionTime(execution.executionTime)
                            .startTime(execution.lastHeartbeat != null ? execution.lastHeartbeat : execution.executionTime)
                            .endTime(now)
                            .durationMs(0L)
                            .status(ExecutionStatus.DEAD)
                            .exceptionMessage("任务心跳超时（节点 " + execution.pickedBy + " 可能异常退出），已判定为死任务")
                            .createdTime(now)
                            .build());
                } catch (Throwable t) {
                    log.error("Failed to persist dead execution log for [{}/{}]: {}",
                            taskName, taskInstance, t.getMessage(), t);
                }
            });
        }

        if (alertService != null) {
            alertExecutor.submit(() -> {
                try {
                    JobConfig cfg = jobConfigRepository.findById(taskName, taskInstance).orElse(null);
                    alertService.evaluateAndNotify(AlertMessage.builder()
                            .eventType(AlertEventType.DEAD)
                            .taskName(taskName)
                            .taskInstance(taskInstance)
                            .displayName(cfg != null ? cfg.getDisplayName() : null)
                            .pickedBy(execution.pickedBy)
                            .executionTime(execution.executionTime)
                            .endTime(now)
                            .summary("检测到任务心跳超时（原执行节点: " + execution.pickedBy + "），框架已触发死任务恢复机制")
                            .build(), cfg);
                } catch (Throwable t) {
                    log.error("Failed to dispatch dead execution alert for [{}/{}]: {}",
                            taskName, taskInstance, t.getMessage(), t);
                }
            });
        }
    }

    private String formatParams(Object data) {
        if (data == null) {
            return null;
        }
        if (data instanceof DynamicTaskData dynamicData) {
            return truncate(dynamicData.getParams(), MAX_PARAMS_LENGTH);
        }
        if (data instanceof String s) {
            return truncate(s, MAX_PARAMS_LENGTH);
        }
        try {
            return truncate(jsonMapper.writeValueAsString(data), MAX_PARAMS_LENGTH);
        } catch (Exception e) {
            return truncate(String.valueOf(data), MAX_PARAMS_LENGTH);
        }
    }

    private static String stackTraceToString(Throwable t) {
        StringWriter sw = new StringWriter();
        t.printStackTrace(new PrintWriter(sw));
        return sw.toString();
    }

    private static String truncate(String s, int maxLen) {
        if (s == null || s.length() <= maxLen) {
            return s;
        }
        return s.substring(0, maxLen) + "...(truncated)";
    }

    @Override
    public void close() {
        shutdownExecutor(logExecutor, "logExecutor");
        shutdownExecutor(alertExecutor, "alertExecutor");
    }

    private void shutdownExecutor(ExecutorService executor, String name) {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                log.warn("Force shutting down {} after 5s timeout", name);
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
