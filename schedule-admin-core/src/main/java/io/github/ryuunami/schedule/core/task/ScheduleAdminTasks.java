package io.github.ryuunami.schedule.core.task;

import com.github.kagkarlsson.scheduler.task.helper.Tasks;

/**
 * 定时任务蓝图快捷构造工厂。
 */
public final class ScheduleAdminTasks {

    /**
     * 内部系统任务名前缀，用于标识组件内置的日志清理与临时试跑任务。
     */
    public static final String INTERNAL_TASK_PREFIX = "schedule-admin__";

    /**
     * 内置：已停用动态任务的临时单次试跑代理任务名称。
     */
    public static final String MANUAL_TRIGGER_TASK_NAME = INTERNAL_TASK_PREFIX + "manual-trigger";

    /**
     * 内置：过期执行日志清理任务名称。
     */
    public static final String LOG_CLEANUP_TASK_NAME = INTERNAL_TASK_PREFIX + "log-cleanup";

    private ScheduleAdminTasks() {
    }

    /**
     * 创建一个支持后台管理页面动态配置 Cron 表达式和业务参数的蓝图任务构造器。
     */
    public static Tasks.RecurringTaskWithPersistentScheduleBuilder<DynamicTaskData> dynamicTask(String taskName) {
        return Tasks.recurringWithPersistentSchedule(taskName, DynamicTaskData.class);
    }

    /**
     * 判断给定任务名是否为框架内部保留任务。
     */
    public static boolean isInternalTask(String taskName) {
        return taskName != null && taskName.startsWith(INTERNAL_TASK_PREFIX);
    }
}
