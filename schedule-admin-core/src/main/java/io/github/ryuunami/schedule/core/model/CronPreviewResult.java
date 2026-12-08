package io.github.ryuunami.schedule.core.model;

import java.time.Instant;
import java.util.List;

/**
 * Cron 表达式校验与未来触发时间预测结果。
 */
public record CronPreviewResult(
        boolean valid,
        String cronExpression,
        String timeZone,
        List<Instant> nextExecutionTimes,
        String errorMessage
) {
}
