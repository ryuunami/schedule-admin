package io.github.ryuunami.schedule.core.service;

import com.github.kagkarlsson.scheduler.task.ExecutionComplete;
import com.github.kagkarlsson.scheduler.task.schedule.CronSchedule;
import io.github.ryuunami.schedule.core.model.CronPreviewResult;
import io.github.ryuunami.schedule.core.model.ScheduleAdminException;
import io.github.ryuunami.schedule.core.task.DynamicTaskData;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * 基于 db-scheduler 原生 {@link CronSchedule} 的 Cron 表达式校验与未来触发时间预测服务。
 */
public class CronScheduleService {

    public CronPreviewResult preview(String cronExpression, String timeZone, int count) {
        String zoneStr = (timeZone == null || timeZone.isBlank())
                ? DynamicTaskData.DEFAULT_ZONE_ID
                : timeZone.trim();
        int safeCount = Math.min(20, Math.max(1, count));

        if (cronExpression == null || cronExpression.isBlank()) {
            return new CronPreviewResult(false, cronExpression, zoneStr, List.of(), "Cron 表达式不能为空");
        }

        try {
            ZoneId zone = ZoneId.of(zoneStr);
            CronSchedule schedule = new CronSchedule(cronExpression.trim(), zone);
            List<Instant> times = new ArrayList<>(safeCount);
            Instant cursor = Instant.now();
            for (int i = 0; i < safeCount; i++) {
                Instant next = schedule.getNextExecutionTime(ExecutionComplete.simulatedSuccess(cursor));
                if (next == null) {
                    break;
                }
                times.add(next);
                cursor = next;
            }
            return new CronPreviewResult(true, cronExpression.trim(), zone.getId(), times, null);
        } catch (Exception e) {
            return new CronPreviewResult(false, cronExpression, zoneStr, List.of(), e.getMessage());
        }
    }

    public CronSchedule parseOrThrow(String cronExpression, String timeZone) {
        if (cronExpression == null || cronExpression.isBlank()) {
            throw ScheduleAdminException.badRequest("Cron 表达式不能为空");
        }
        String zoneStr = (timeZone == null || timeZone.isBlank())
                ? DynamicTaskData.DEFAULT_ZONE_ID
                : timeZone.trim();
        try {
            ZoneId zone = ZoneId.of(zoneStr);
            return new CronSchedule(cronExpression.trim(), zone);
        } catch (Exception e) {
            throw ScheduleAdminException.badRequest("无效的 Cron 表达式或时区: " + e.getMessage());
        }
    }
}
