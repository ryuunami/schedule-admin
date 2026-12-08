package io.github.ryuunami.schedule.core.model;

/**
 * 任务实例当前聚合状态。
 */
public enum InstanceStatus {
    SCHEDULED,
    RUNNING,
    FAILING,
    DISABLED
}
