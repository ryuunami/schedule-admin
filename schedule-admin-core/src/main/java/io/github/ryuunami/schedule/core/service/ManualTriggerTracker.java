package io.github.ryuunami.schedule.core.service;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 记录通过管理控制台发起的“立即触发”标记，用于在执行完成回调中区分 MANUAL 与 SCHEDULED。
 */
public class ManualTriggerTracker {

    private static final Duration MARK_TTL = Duration.ofMinutes(10);

    private final ConcurrentHashMap<String, Instant> marks = new ConcurrentHashMap<>();

    public void markManual(String taskName, String taskInstance) {
        cleanupExpired();
        marks.put(key(taskName, taskInstance), Instant.now());
    }

    public boolean consumeManualMark(String taskName, String taskInstance) {
        Instant markedAt = marks.remove(key(taskName, taskInstance));
        return markedAt != null && Duration.between(markedAt, Instant.now()).compareTo(MARK_TTL) <= 0;
    }

    private void cleanupExpired() {
        if (marks.size() < 256) {
            return;
        }
        Instant threshold = Instant.now().minus(MARK_TTL);
        marks.entrySet().removeIf(entry -> entry.getValue().isBefore(threshold));
    }

    private static String key(String taskName, String taskInstance) {
        return taskName + "::" + taskInstance;
    }
}
