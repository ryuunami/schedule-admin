package io.github.ryuunami.schedule.core.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 管理控制台首页概览统计数据。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DashboardSummary {

    private int totalBlueprints;
    private int totalInstances;
    private int runningInstances;
    private int failingInstances;
    private int scheduledInstances;
    private int disabledInstances;

    private long todayTotalExecutions;
    private long todaySuccessExecutions;
    private long todayFailedExecutions;
    private double todaySuccessRate;
    private long todayAvgDurationMs;

    private List<DailyTrendPoint> dailyTrends;
    private List<ExecutionLog> recentFailures;

    public record DailyTrendPoint(String date, long total, long success, long failed) {
    }
}
