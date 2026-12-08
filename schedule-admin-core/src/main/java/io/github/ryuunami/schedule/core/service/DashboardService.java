package io.github.ryuunami.schedule.core.service;

import io.github.ryuunami.schedule.core.model.DashboardSummary;
import io.github.ryuunami.schedule.core.model.ExecutionLog;
import io.github.ryuunami.schedule.core.model.ExecutionStatus;
import io.github.ryuunami.schedule.core.model.InstanceStatus;
import io.github.ryuunami.schedule.core.model.JobInstanceView;
import io.github.ryuunami.schedule.core.model.TaskBlueprint;
import io.github.ryuunami.schedule.core.repository.ExecutionLogRepository;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 控制台概览仪表盘统计服务。
 */
public class DashboardService {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ISO_LOCAL_DATE;

    private final JobManagementService jobManagementService;
    private final ExecutionLogRepository logRepository;

    public DashboardService(JobManagementService jobManagementService, ExecutionLogRepository logRepository) {
        this.jobManagementService = jobManagementService;
        this.logRepository = logRepository;
    }

    public DashboardSummary getSummary() {
        List<TaskBlueprint> blueprints = jobManagementService.listBlueprints(false);
        List<JobInstanceView> instances = jobManagementService.loadAllInstanceViews(false);

        int running = 0;
        int failing = 0;
        int scheduled = 0;
        int disabled = 0;
        for (JobInstanceView v : instances) {
            if (v.getStatus() == InstanceStatus.RUNNING) running++;
            else if (v.getStatus() == InstanceStatus.FAILING) failing++;
            else if (v.getStatus() == InstanceStatus.SCHEDULED) scheduled++;
            else disabled++;
        }

        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = LocalDate.now(zone);
        LocalDate startDay = today.minusDays(6);
        Instant sevenDaysAgo = startDay.atStartOfDay(zone).toInstant();

        Map<LocalDate, long[]> dayStats = new LinkedHashMap<>();
        for (int i = 0; i < 7; i++) {
            dayStats.put(startDay.plusDays(i), new long[]{0L, 0L, 0L}); // total, success, failed
        }

        long todayTotal = 0;
        long todaySuccess = 0;
        long todayFailed = 0;
        long todayDurationSum = 0;

        List<ExecutionLogRepository.LogMetricSample> samples = logRepository.findMetricSamplesSince(sevenDaysAgo);
        for (ExecutionLogRepository.LogMetricSample sample : samples) {
            LocalDate d = sample.startTime().atZone(zone).toLocalDate();
            long[] bucket = dayStats.get(d);
            boolean ok = sample.status() == ExecutionStatus.SUCCESS;
            if (bucket != null) {
                bucket[0]++;
                if (ok) bucket[1]++;
                else bucket[2]++;
            }
            if (today.equals(d)) {
                todayTotal++;
                todayDurationSum += sample.durationMs();
                if (ok) todaySuccess++;
                else todayFailed++;
            }
        }

        List<DashboardSummary.DailyTrendPoint> trends = new ArrayList<>(7);
        for (Map.Entry<LocalDate, long[]> entry : dayStats.entrySet()) {
            long[] b = entry.getValue();
            trends.add(new DashboardSummary.DailyTrendPoint(DATE_FMT.format(entry.getKey()), b[0], b[1], b[2]));
        }

        double successRate = todayTotal == 0 ? 100.0 : Math.round((todaySuccess * 10000.0) / todayTotal) / 100.0;
        long avgDuration = todayTotal == 0 ? 0L : (todayDurationSum / todayTotal);
        List<ExecutionLog> recentFailures = logRepository.findRecentFailures(10);

        return DashboardSummary.builder()
                .totalBlueprints(blueprints.size())
                .totalInstances(instances.size())
                .runningInstances(running)
                .failingInstances(failing)
                .scheduledInstances(scheduled)
                .disabledInstances(disabled)
                .todayTotalExecutions(todayTotal)
                .todaySuccessExecutions(todaySuccess)
                .todayFailedExecutions(todayFailed)
                .todaySuccessRate(successRate)
                .todayAvgDurationMs(avgDuration)
                .dailyTrends(trends)
                .recentFailures(recentFailures)
                .build();
    }
}
