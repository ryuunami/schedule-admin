package io.github.ryuunami.schedule.core.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 任务实例聚合视图（融合 db-scheduler 运行态 + schedule_admin_job_config 配置态 + 蓝图元信息）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JobInstanceView {

    private String taskName;
    private String taskInstance;
    private String displayName;
    private String blueprintDisplayName;
    private String group;
    private BlueprintType blueprintType;
    private boolean dynamicConfigurable;

    // 调度配置信息
    private String cronExpression;
    private String timeZone;
    private String taskParams;
    private boolean enabled;
    private String remark;

    // 告警覆盖配置
    private Boolean alertEnabled;
    private Integer alertFailThreshold;
    private Long timeoutThresholdMs;
    private String alertChannelIds;

    // db-scheduler 实时运行状态
    private InstanceStatus status;
    private Instant nextExecutionTime;
    private boolean picked;
    private String pickedBy;
    private Instant lastSuccess;
    private Instant lastFailure;
    private int consecutiveFailures;

    private String updatedBy;
    private Instant updatedTime;
}
