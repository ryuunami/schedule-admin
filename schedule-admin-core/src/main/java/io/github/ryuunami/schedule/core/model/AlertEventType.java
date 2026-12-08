package io.github.ryuunami.schedule.core.model;

/**
 * 告警事件类型。
 */
public enum AlertEventType {
    FAILURE("执行失败"),
    DEAD("心跳超时/死任务"),
    TIMEOUT("执行超时"),
    RECOVERY("故障恢复"),
    SUCCESS("执行成功"),
    TEST("测试通知");

    private final String label;

    AlertEventType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
