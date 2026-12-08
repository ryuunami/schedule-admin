package io.github.ryuunami.schedule.core.model;

/**
 * 自动扫描出的 db-scheduler 任务蓝图类型。
 */
public enum BlueprintType {
    /**
     * 基于 ScheduleAdminTasks / DynamicTaskData 的动态持久化周期任务，支持页面完整 CRUD 与在线改 Cron。
     */
    DYNAMIC_RECURRING,

    /**
     * 业务方自定义的持久化周期任务（非 DynamicTaskData）。
     */
    PERSISTENT_CUSTOM,

    /**
     * 代码写死调度周期的静态周期任务（RecurringTask）。
     */
    STATIC_RECURRING,

    /**
     * 一次性任务（OneTimeTask）。
     */
    ONE_TIME,

    /**
     * 自定义任务（CustomTask）。
     */
    CUSTOM
}
