package io.github.ryuunami.schedule.core.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 持久化在 schedule_admin_job_config 表中的任务实例配置实体。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JobConfig {

    private String taskName;
    private String taskInstance;
    private String displayName;
    private String cronExpression;
    private String timeZone;
    private String taskParams;
    private boolean enabled;
    private Boolean alertEnabled;
    private Integer alertFailThreshold;
    private Long timeoutThresholdMs;
    private String alertChannelIds;
    private String remark;
    private String updatedBy;
    private Instant createdTime;
    private Instant updatedTime;
}
