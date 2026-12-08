package io.github.ryuunami.schedule.core.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 新建或更新动态任务实例的请求体。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JobInstanceRequest {

    private String taskName;
    private String taskInstance;
    private String displayName;
    private String cronExpression;
    private String timeZone;
    private String taskParams;
    private Boolean enabled;
    private Boolean alertEnabled;
    private Integer alertFailThreshold;
    private Long timeoutThresholdMs;
    private String alertChannelIds;
    private String remark;
}
