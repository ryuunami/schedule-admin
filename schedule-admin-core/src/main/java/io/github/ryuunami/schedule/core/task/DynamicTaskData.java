package io.github.ryuunami.schedule.core.task;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.github.kagkarlsson.scheduler.task.helper.ScheduleAndData;
import com.github.kagkarlsson.scheduler.task.schedule.CronSchedule;
import com.github.kagkarlsson.scheduler.task.schedule.Schedule;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.time.ZoneId;

/**
 * 动态持久化周期任务的标准数据载荷，支持通过管理端动态修改 Cron 表达式、时区与 JSON 业务参数。
 * 兼容 db-scheduler 17.x 的 Jackson3Serializer 序列化。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DynamicTaskData implements ScheduleAndData {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String DEFAULT_ZONE_ID = "Asia/Shanghai";

    /**
     * 6 位 Spring Cron 表达式，例如 "0 *&#47;5 * * * *"。
     */
    private String cron;

    /**
     * IANA 时区标识，默认 Asia/Shanghai。
     */
    private String zoneId;

    /**
     * 业务入参（通常为 JSON 字符串）。
     */
    private String params;

    /**
     * 任务实例展示名称（便于在日志和告警中直观显示）。
     */
    private String displayName;

    @Override
    @JsonIgnore
    public Schedule getSchedule() {
        ZoneId zone = (zoneId == null || zoneId.isBlank())
                ? ZoneId.of(DEFAULT_ZONE_ID)
                : ZoneId.of(zoneId.trim());
        return new CronSchedule(cron, zone);
    }

    @Override
    @JsonIgnore
    public Object getData() {
        return params;
    }
}
