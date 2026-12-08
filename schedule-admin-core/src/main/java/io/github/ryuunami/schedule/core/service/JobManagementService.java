package io.github.ryuunami.schedule.core.service;

import com.github.kagkarlsson.scheduler.ScheduledExecution;
import com.github.kagkarlsson.scheduler.Scheduler;
import com.github.kagkarlsson.scheduler.TaskSummary;
import com.github.kagkarlsson.scheduler.task.SchedulableInstance;
import com.github.kagkarlsson.scheduler.task.TaskInstanceId;
import com.github.kagkarlsson.scheduler.task.helper.OneTimeTask;
import com.github.kagkarlsson.scheduler.task.helper.RecurringTaskWithPersistentSchedule;
import io.github.ryuunami.schedule.core.blueprint.TaskBlueprintRegistry;
import io.github.ryuunami.schedule.core.model.BlueprintType;
import io.github.ryuunami.schedule.core.model.InstanceStatus;
import io.github.ryuunami.schedule.core.model.JobConfig;
import io.github.ryuunami.schedule.core.model.JobInstanceRequest;
import io.github.ryuunami.schedule.core.model.JobInstanceView;
import io.github.ryuunami.schedule.core.model.PageResult;
import io.github.ryuunami.schedule.core.model.ScheduleAdminException;
import io.github.ryuunami.schedule.core.model.TaskBlueprint;
import io.github.ryuunami.schedule.core.repository.JobConfigRepository;
import io.github.ryuunami.schedule.core.task.DynamicTaskData;
import io.github.ryuunami.schedule.core.task.ManualTriggerPayload;
import io.github.ryuunami.schedule.core.task.ScheduleAdminTasks;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 蓝图聚合与动态任务实例全生命周期编排服务。
 * 协同 db-scheduler 原生调度引擎与 schedule_admin_job_config 配置表，实现增删改查、启停与立即触发。
 */
@Slf4j
public class JobManagementService {

    private final Scheduler scheduler;
    private final TaskBlueprintRegistry blueprintRegistry;
    private final JobConfigRepository jobConfigRepository;
    private final CronScheduleService cronScheduleService;
    private final ManualTriggerTracker manualTriggerTracker;
    private final OneTimeTask<ManualTriggerPayload> manualTriggerTask;
    private final JsonMapper jsonMapper;

    public JobManagementService(Scheduler scheduler,
                                TaskBlueprintRegistry blueprintRegistry,
                                JobConfigRepository jobConfigRepository,
                                CronScheduleService cronScheduleService,
                                ManualTriggerTracker manualTriggerTracker,
                                OneTimeTask<ManualTriggerPayload> manualTriggerTask,
                                JsonMapper jsonMapper) {
        this.scheduler = scheduler;
        this.blueprintRegistry = blueprintRegistry;
        this.jobConfigRepository = jobConfigRepository;
        this.cronScheduleService = cronScheduleService;
        this.manualTriggerTracker = manualTriggerTracker;
        this.manualTriggerTask = manualTriggerTask;
        this.jsonMapper = jsonMapper;
    }

    /**
     * 启动时幂等对齐：确保配置表中 enabled=true 的动态任务实例均已注册到 db-scheduler 中。
     */
    public void reconcileEnabledJobs() {
        List<JobConfig> configs = jobConfigRepository.findAll();
        for (JobConfig cfg : configs) {
            if (!cfg.isEnabled()) {
                continue;
            }
            Optional<RecurringTaskWithPersistentSchedule<DynamicTaskData>> taskOpt =
                    blueprintRegistry.findDynamicTask(cfg.getTaskName());
            if (taskOpt.isEmpty()) {
                log.warn("Dynamic job config [{}/{}] references unknown blueprint [{}], skipping reconcile",
                        cfg.getTaskName(), cfg.getTaskInstance(), cfg.getTaskName());
                continue;
            }
            try {
                DynamicTaskData data = toDynamicTaskData(cfg);
                SchedulableInstance<DynamicTaskData> schedulable =
                        taskOpt.get().schedulableInstance(cfg.getTaskInstance(), data);
                boolean scheduled = scheduler.scheduleIfNotExists(schedulable);
                if (scheduled) {
                    log.info("Reconciled missing scheduled execution for dynamic job [{}/{}]",
                            cfg.getTaskName(), cfg.getTaskInstance());
                }
            } catch (Exception e) {
                log.error("Failed to reconcile dynamic job [{}/{}]: {}",
                        cfg.getTaskName(), cfg.getTaskInstance(), e.getMessage(), e);
            }
        }
    }

    /**
     * 查询所有已扫描的任务蓝图，并实时聚合各状态实例数量。
     */
    public List<TaskBlueprint> listBlueprints(boolean includeInternal) {
        List<TaskBlueprint> blueprints = blueprintRegistry.listBlueprints(includeInternal);
        Map<String, TaskSummary> summaryMap = new HashMap<>();
        for (TaskSummary summary : scheduler.getScheduledExecutionsSummaryByTask()) {
            summaryMap.put(summary.taskName(), summary);
        }

        Map<String, Integer> disabledCountMap = new HashMap<>();
        for (JobConfig cfg : jobConfigRepository.findAll()) {
            if (!cfg.isEnabled()) {
                disabledCountMap.merge(cfg.getTaskName(), 1, Integer::sum);
            }
        }

        for (TaskBlueprint bp : blueprints) {
            TaskSummary summary = summaryMap.get(bp.getTaskName());
            int disabled = disabledCountMap.getOrDefault(bp.getTaskName(), 0);
            if (summary != null) {
                bp.setRunningCount(summary.runningCount());
                bp.setFailingCount(summary.failingCount());
                bp.setScheduledCount(summary.scheduledCount());
                bp.setDisabledCount(disabled);
                bp.setTotalInstances(summary.instanceCount() + disabled);
            } else {
                bp.setDisabledCount(disabled);
                bp.setTotalInstances(disabled);
            }
        }
        return blueprints;
    }

    /**
     * 按关键字、分组、类型等条件分页查询已扫描的任务蓝图（适用于蓝图数量较多时的表格检索场景）。
     */
    public PageResult<TaskBlueprint> queryBlueprintsPage(String keyword,
                                                         String group,
                                                         BlueprintType type,
                                                         Boolean dynamicConfigurable,
                                                         boolean includeInternal,
                                                         int page,
                                                         int size) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(200, Math.max(1, size));

        String kw = (keyword == null || keyword.isBlank()) ? null : keyword.trim().toLowerCase(Locale.ROOT);
        String grp = (group == null || group.isBlank()) ? null : group.trim();

        List<TaskBlueprint> filtered = listBlueprints(includeInternal).stream()
                .filter(bp -> grp == null || grp.equals(bp.getGroup()))
                .filter(bp -> type == null || type == bp.getType())
                .filter(bp -> dynamicConfigurable == null || dynamicConfigurable == bp.isDynamicConfigurable())
                .filter(bp -> kw == null || matchesBlueprintKeyword(bp, kw))
                .sorted(Comparator.comparing(TaskBlueprint::isSystemInternal)
                        .thenComparing(TaskBlueprint::getGroup)
                        .thenComparing(TaskBlueprint::getTaskName))
                .toList();

        int fromIndex = (safePage - 1) * safeSize;
        if (fromIndex >= filtered.size()) {
            return new PageResult<>(List.of(), filtered.size(), safePage, safeSize);
        }
        int toIndex = Math.min(fromIndex + safeSize, filtered.size());
        return new PageResult<>(filtered.subList(fromIndex, toIndex), filtered.size(), safePage, safeSize);
    }

    /**
     * 分页查询所有任务实例（融合运行态与配置态）。
     */
    public PageResult<JobInstanceView> queryInstances(String taskName,
                                                      InstanceStatus status,
                                                      Boolean enabled,
                                                      String keyword,
                                                      boolean includeInternal,
                                                      int page,
                                                      int size) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(200, Math.max(1, size));

        List<JobInstanceView> all = loadAllInstanceViews(includeInternal);

        String kw = (keyword == null || keyword.isBlank()) ? null : keyword.trim().toLowerCase(Locale.ROOT);
        List<JobInstanceView> filtered = all.stream()
                .filter(v -> taskName == null || taskName.isBlank() || taskName.trim().equals(v.getTaskName()))
                .filter(v -> status == null || status == v.getStatus())
                .filter(v -> enabled == null || enabled == v.isEnabled())
                .filter(v -> kw == null || matchesKeyword(v, kw))
                .sorted(Comparator.comparing(JobInstanceView::getTaskName)
                        .thenComparing(JobInstanceView::getTaskInstance))
                .toList();

        int fromIndex = (safePage - 1) * safeSize;
        if (fromIndex >= filtered.size()) {
            return new PageResult<>(List.of(), filtered.size(), safePage, safeSize);
        }
        int toIndex = Math.min(fromIndex + safeSize, filtered.size());
        return new PageResult<>(filtered.subList(fromIndex, toIndex), filtered.size(), safePage, safeSize);
    }

    public List<JobInstanceView> loadAllInstanceViews(boolean includeInternal) {
        Map<String, JobConfig> configMap = new LinkedHashMap<>();
        for (JobConfig cfg : jobConfigRepository.findAll()) {
            configMap.put(instanceKey(cfg.getTaskName(), cfg.getTaskInstance()), cfg);
        }

        Map<String, ScheduledExecution<Object>> executionMap = new LinkedHashMap<>();
        for (ScheduledExecution<Object> exec : scheduler.getScheduledExecutions()) {
            TaskInstanceId id = exec.getTaskInstance();
            executionMap.put(instanceKey(id.getTaskName(), id.getId()), exec);
        }

        Map<String, JobInstanceView> merged = new LinkedHashMap<>();
        for (Map.Entry<String, JobConfig> entry : configMap.entrySet()) {
            JobConfig cfg = entry.getValue();
            if (!includeInternal && ScheduleAdminTasks.isInternalTask(cfg.getTaskName())) {
                continue;
            }
            merged.put(entry.getKey(), buildView(cfg.getTaskName(), cfg.getTaskInstance(), cfg, executionMap.get(entry.getKey())));
        }
        for (Map.Entry<String, ScheduledExecution<Object>> entry : executionMap.entrySet()) {
            if (merged.containsKey(entry.getKey())) {
                continue;
            }
            TaskInstanceId id = entry.getValue().getTaskInstance();
            if (!includeInternal && ScheduleAdminTasks.isInternalTask(id.getTaskName())) {
                continue;
            }
            merged.put(entry.getKey(), buildView(id.getTaskName(), id.getId(), null, entry.getValue()));
        }
        return new ArrayList<>(merged.values());
    }

    public JobInstanceView getInstanceDetail(String taskName, String taskInstance) {
        Optional<JobConfig> cfgOpt = jobConfigRepository.findById(taskName, taskInstance);
        Optional<ScheduledExecution<Object>> execOpt =
                scheduler.getScheduledExecution(TaskInstanceId.of(taskName, taskInstance));
        if (cfgOpt.isEmpty() && execOpt.isEmpty()) {
            throw ScheduleAdminException.notFound("任务实例不存在: " + taskName + "/" + taskInstance);
        }
        return buildView(taskName, taskInstance, cfgOpt.orElse(null), execOpt.orElse(null));
    }

    /**
     * 为动态周期蓝图创建新的任务实例。
     */
    public JobInstanceView createInstance(JobInstanceRequest req, String operator) {
        if (req == null) {
            throw ScheduleAdminException.badRequest("请求体不能为空");
        }
        String taskName = requireText(req.getTaskName(), "任务蓝图名称不能为空");
        String taskInstance = requireText(req.getTaskInstance(), "任务实例 ID 不能为空");
        if (taskInstance.length() > 100) {
            throw ScheduleAdminException.badRequest("任务实例 ID 长度不能超过 100");
        }

        RecurringTaskWithPersistentSchedule<DynamicTaskData> dynamicTask = blueprintRegistry.findDynamicTask(taskName)
                .orElseThrow(() -> ScheduleAdminException.badRequest(
                        "任务蓝图 [" + taskName + "] 不存在或不支持动态 Cron 配置（需使用 ScheduleAdminTasks.dynamicTask 定义）"));

        String cron = requireText(req.getCronExpression(), "Cron 表达式不能为空");
        String zoneId = (req.getTimeZone() == null || req.getTimeZone().isBlank())
                ? DynamicTaskData.DEFAULT_ZONE_ID
                : req.getTimeZone().trim();
        cronScheduleService.parseOrThrow(cron, zoneId);
        validateJsonIfPresent(req.getTaskParams());

        if (jobConfigRepository.findById(taskName, taskInstance).isPresent()
                || scheduler.getScheduledExecution(TaskInstanceId.of(taskName, taskInstance)).isPresent()) {
            throw ScheduleAdminException.conflict("任务实例已存在: " + taskName + "/" + taskInstance);
        }

        boolean enabled = req.getEnabled() == null || req.getEnabled();
        JobConfig config = JobConfig.builder()
                .taskName(taskName)
                .taskInstance(taskInstance)
                .displayName(blankToNull(req.getDisplayName()))
                .cronExpression(cron)
                .timeZone(zoneId)
                .taskParams(blankToNull(req.getTaskParams()))
                .enabled(enabled)
                .alertEnabled(req.getAlertEnabled())
                .alertFailThreshold(req.getAlertFailThreshold())
                .timeoutThresholdMs(req.getTimeoutThresholdMs())
                .alertChannelIds(blankToNull(req.getAlertChannelIds()))
                .remark(blankToNull(req.getRemark()))
                .updatedBy(operator)
                .build();

        jobConfigRepository.insert(config);

        if (enabled) {
            SchedulableInstance<DynamicTaskData> schedulable =
                    dynamicTask.schedulableInstance(taskInstance, toDynamicTaskData(config));
            scheduler.scheduleIfNotExists(schedulable);
        }
        return getInstanceDetail(taskName, taskInstance);
    }

    /**
     * 更新动态任务实例的 Cron、业务参数、显示名与告警策略。
     */
    public JobInstanceView updateInstance(String taskName, String taskInstance, JobInstanceRequest req, String operator) {
        if (req == null) {
            throw ScheduleAdminException.badRequest("请求体不能为空");
        }
        RecurringTaskWithPersistentSchedule<DynamicTaskData> dynamicTask = blueprintRegistry.findDynamicTask(taskName)
                .orElseThrow(() -> ScheduleAdminException.badRequest(
                        "任务蓝图 [" + taskName + "] 不支持在线修改 Cron 配置"));

        JobConfig existing = jobConfigRepository.findById(taskName, taskInstance)
                .orElseThrow(() -> ScheduleAdminException.notFound("动态任务配置不存在: " + taskName + "/" + taskInstance));

        String cron = requireText(req.getCronExpression(), "Cron 表达式不能为空");
        String zoneId = (req.getTimeZone() == null || req.getTimeZone().isBlank())
                ? existing.getTimeZone()
                : req.getTimeZone().trim();
        cronScheduleService.parseOrThrow(cron, zoneId);
        validateJsonIfPresent(req.getTaskParams());

        boolean enabled = req.getEnabled() != null ? req.getEnabled() : existing.isEnabled();
        JobConfig updated = JobConfig.builder()
                .taskName(taskName)
                .taskInstance(taskInstance)
                .displayName(blankToNull(req.getDisplayName()))
                .cronExpression(cron)
                .timeZone(zoneId)
                .taskParams(blankToNull(req.getTaskParams()))
                .enabled(enabled)
                .alertEnabled(req.getAlertEnabled())
                .alertFailThreshold(req.getAlertFailThreshold())
                .timeoutThresholdMs(req.getTimeoutThresholdMs())
                .alertChannelIds(blankToNull(req.getAlertChannelIds()))
                .remark(blankToNull(req.getRemark()))
                .updatedBy(operator)
                .build();

        TaskInstanceId instanceId = TaskInstanceId.of(taskName, taskInstance);
        Optional<ScheduledExecution<Object>> execOpt = scheduler.getScheduledExecution(instanceId);

        if (enabled) {
            DynamicTaskData data = toDynamicTaskData(updated);
            SchedulableInstance<DynamicTaskData> schedulable = dynamicTask.schedulableInstance(taskInstance, data);
            if (execOpt.isPresent()) {
                if (execOpt.get().isPicked()) {
                    throw ScheduleAdminException.conflict("任务实例正在执行中，请待本次执行结束后再修改配置");
                }
                scheduler.reschedule(schedulable);
            } else {
                scheduler.scheduleIfNotExists(schedulable);
            }
        } else if (execOpt.isPresent()) {
            if (execOpt.get().isPicked()) {
                throw ScheduleAdminException.conflict("任务实例正在执行中，请待本次执行结束后再停用");
            }
            scheduler.cancel(instanceId);
        }

        jobConfigRepository.update(updated);
        return getInstanceDetail(taskName, taskInstance);
    }

    /**
     * 启用任务实例。
     */
    public JobInstanceView enableInstance(String taskName, String taskInstance, String operator) {
        RecurringTaskWithPersistentSchedule<DynamicTaskData> dynamicTask = blueprintRegistry.findDynamicTask(taskName)
                .orElseThrow(() -> ScheduleAdminException.badRequest("仅动态周期任务支持启停控制"));

        JobConfig cfg = jobConfigRepository.findById(taskName, taskInstance)
                .orElseThrow(() -> ScheduleAdminException.notFound("动态任务配置不存在: " + taskName + "/" + taskInstance));

        TaskInstanceId instanceId = TaskInstanceId.of(taskName, taskInstance);
        Optional<ScheduledExecution<Object>> execOpt = scheduler.getScheduledExecution(instanceId);
        SchedulableInstance<DynamicTaskData> schedulable =
                dynamicTask.schedulableInstance(taskInstance, toDynamicTaskData(cfg));
        if (execOpt.isPresent()) {
            if (execOpt.get().isPicked()) {
                throw ScheduleAdminException.conflict("任务实例正在执行中，请待本次执行结束后再启用");
            }
            scheduler.reschedule(schedulable);
        } else {
            scheduler.scheduleIfNotExists(schedulable);
        }
        jobConfigRepository.updateEnabled(taskName, taskInstance, true, operator);
        return getInstanceDetail(taskName, taskInstance);
    }

    /**
     * 停用任务实例（移出运行态调度，完整保留配置）。
     */
    public JobInstanceView disableInstance(String taskName, String taskInstance, String operator) {
        blueprintRegistry.findDynamicTask(taskName)
                .orElseThrow(() -> ScheduleAdminException.badRequest("仅动态周期任务支持启停控制"));

        jobConfigRepository.findById(taskName, taskInstance)
                .orElseThrow(() -> ScheduleAdminException.notFound("动态任务配置不存在: " + taskName + "/" + taskInstance));

        TaskInstanceId instanceId = TaskInstanceId.of(taskName, taskInstance);
        Optional<ScheduledExecution<Object>> execOpt = scheduler.getScheduledExecution(instanceId);
        if (execOpt.isPresent()) {
            if (execOpt.get().isPicked()) {
                throw ScheduleAdminException.conflict("任务实例正在执行中，无法停用，请待本次执行结束后重试");
            }
            scheduler.cancel(instanceId);
        }
        jobConfigRepository.updateEnabled(taskName, taskInstance, false, operator);
        return getInstanceDetail(taskName, taskInstance);
    }

    /**
     * 立即触发一次任务执行。
     * - 运行中/待调度实例：将 execution_time 重排为当前时刻（若正在执行中则拒绝重复触发）
     * - 已停用动态实例：通过内置一次性代理任务发起临时单次试跑，不改变其停用状态
     */
    public void triggerNow(String taskName, String taskInstance) {
        TaskInstanceId instanceId = TaskInstanceId.of(taskName, taskInstance);
        Optional<ScheduledExecution<Object>> execOpt = scheduler.getScheduledExecution(instanceId);

        if (execOpt.isPresent()) {
            if (execOpt.get().isPicked()) {
                throw ScheduleAdminException.conflict("任务实例正在执行中，请勿重复触发");
            }
            manualTriggerTracker.markManual(taskName, taskInstance);
            scheduler.reschedule(instanceId, Instant.now());
            return;
        }

        Optional<JobConfig> cfgOpt = jobConfigRepository.findById(taskName, taskInstance);
        if (cfgOpt.isPresent() && manualTriggerTask != null && blueprintRegistry.findDynamicTask(taskName).isPresent()) {
            JobConfig cfg = cfgOpt.get();
            ManualTriggerPayload payload = ManualTriggerPayload.builder()
                    .targetTaskName(taskName)
                    .targetTaskInstance(taskInstance)
                    .taskData(toDynamicTaskData(cfg))
                    .build();
            String runId = taskName + "_" + taskInstance + "_" + UUID.randomUUID().toString().substring(0, 8);
            scheduler.schedule(manualTriggerTask.instance(runId, payload), Instant.now());
            return;
        }

        throw ScheduleAdminException.notFound("未找到可触发的任务实例: " + taskName + "/" + taskInstance);
    }

    /**
     * 删除任务实例（同时取消调度并删除动态配置记录）。
     */
    public void deleteInstance(String taskName, String taskInstance) {
        TaskInstanceId instanceId = TaskInstanceId.of(taskName, taskInstance);
        Optional<ScheduledExecution<Object>> execOpt = scheduler.getScheduledExecution(instanceId);
        Optional<JobConfig> cfgOpt = jobConfigRepository.findById(taskName, taskInstance);

        if (execOpt.isEmpty() && cfgOpt.isEmpty()) {
            throw ScheduleAdminException.notFound("任务实例不存在: " + taskName + "/" + taskInstance);
        }
        if (execOpt.isPresent()) {
            if (execOpt.get().isPicked()) {
                throw ScheduleAdminException.conflict("任务实例正在执行中，无法删除");
            }
            scheduler.cancel(instanceId);
        }
        if (cfgOpt.isPresent()) {
            jobConfigRepository.delete(taskName, taskInstance);
        }
    }

    private JobInstanceView buildView(String taskName,
                                      String taskInstance,
                                      JobConfig cfg,
                                      ScheduledExecution<Object> exec) {
        TaskBlueprint bp = blueprintRegistry.findBlueprint(taskName).orElse(null);

        String cron = cfg != null ? cfg.getCronExpression() : null;
        String zoneId = cfg != null ? cfg.getTimeZone() : null;
        String params = cfg != null ? cfg.getTaskParams() : null;
        String displayName = cfg != null ? cfg.getDisplayName() : null;

        if (exec != null && exec.getData() != null) {
            if (exec.getData() instanceof DynamicTaskData d) {
                if (cron == null) cron = d.getCron();
                if (zoneId == null) zoneId = d.getZoneId();
                if (params == null) params = d.getParams();
                if (displayName == null) displayName = d.getDisplayName();
            } else if (params == null) {
                try {
                    params = jsonMapper.writeValueAsString(exec.getData());
                } catch (Exception ignored) {
                    params = String.valueOf(exec.getData());
                }
            }
        }

        boolean enabled = cfg != null ? cfg.isEnabled() : (exec != null);
        InstanceStatus status = resolveStatus(enabled, exec);

        return JobInstanceView.builder()
                .taskName(taskName)
                .taskInstance(taskInstance)
                .displayName(displayName != null ? displayName : taskInstance)
                .blueprintDisplayName(bp != null ? bp.getDisplayName() : taskName)
                .group(bp != null ? bp.getGroup() : "default")
                .blueprintType(bp != null ? bp.getType() : BlueprintType.CUSTOM)
                .dynamicConfigurable(bp != null && bp.isDynamicConfigurable())
                .cronExpression(cron)
                .timeZone(zoneId)
                .taskParams(params)
                .enabled(enabled)
                .remark(cfg != null ? cfg.getRemark() : null)
                .alertEnabled(cfg != null ? cfg.getAlertEnabled() : null)
                .alertFailThreshold(cfg != null ? cfg.getAlertFailThreshold() : null)
                .timeoutThresholdMs(cfg != null ? cfg.getTimeoutThresholdMs() : null)
                .alertChannelIds(cfg != null ? cfg.getAlertChannelIds() : null)
                .status(status)
                .nextExecutionTime(exec != null ? exec.getExecutionTime() : null)
                .picked(exec != null && exec.isPicked())
                .pickedBy(exec != null ? exec.getPickedBy() : null)
                .lastSuccess(exec != null ? exec.getLastSuccess() : null)
                .lastFailure(exec != null ? exec.getLastFailure() : null)
                .consecutiveFailures(exec != null ? exec.getConsecutiveFailures() : 0)
                .updatedBy(cfg != null ? cfg.getUpdatedBy() : null)
                .updatedTime(cfg != null ? cfg.getUpdatedTime() : null)
                .build();
    }

    private InstanceStatus resolveStatus(boolean enabled, ScheduledExecution<Object> exec) {
        if (!enabled || exec == null) {
            return InstanceStatus.DISABLED;
        }
        if (exec.isPicked()) {
            return InstanceStatus.RUNNING;
        }
        if (exec.getConsecutiveFailures() > 0) {
            return InstanceStatus.FAILING;
        }
        return InstanceStatus.SCHEDULED;
    }

    private DynamicTaskData toDynamicTaskData(JobConfig cfg) {
        return DynamicTaskData.builder()
                .cron(cfg.getCronExpression())
                .zoneId(cfg.getTimeZone())
                .params(cfg.getTaskParams())
                .displayName(cfg.getDisplayName())
                .build();
    }

    private void validateJsonIfPresent(String text) {
        if (text == null || text.isBlank()) {
            return;
        }
        String trimmed = text.trim();
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            try {
                jsonMapper.readTree(trimmed);
            } catch (Exception e) {
                throw ScheduleAdminException.badRequest("任务参数 JSON 格式错误: " + e.getMessage());
            }
        }
    }

    private static boolean matchesKeyword(JobInstanceView v, String kw) {
        return contains(v.getTaskName(), kw)
                || contains(v.getTaskInstance(), kw)
                || contains(v.getDisplayName(), kw)
                || contains(v.getBlueprintDisplayName(), kw)
                || contains(v.getRemark(), kw);
    }

    private static boolean matchesBlueprintKeyword(TaskBlueprint bp, String kw) {
        return contains(bp.getTaskName(), kw)
                || contains(bp.getDisplayName(), kw)
                || contains(bp.getDescription(), kw)
                || contains(bp.getGroup(), kw);
    }

    private static boolean contains(String val, String kw) {
        return val != null && val.toLowerCase(Locale.ROOT).contains(kw);
    }

    private static String requireText(String val, String message) {
        if (val == null || val.isBlank()) {
            throw ScheduleAdminException.badRequest(message);
        }
        return val.trim();
    }

    private static String blankToNull(String val) {
        return (val == null || val.isBlank()) ? null : val.trim();
    }

    private static String instanceKey(String taskName, String taskInstance) {
        return taskName + "::" + taskInstance;
    }
}
