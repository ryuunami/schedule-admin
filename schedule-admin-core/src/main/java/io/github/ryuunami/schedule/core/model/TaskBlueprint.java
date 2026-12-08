package io.github.ryuunami.schedule.core.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 任务蓝图描述视图（对应 Spring 容器中扫描出的 db-scheduler Task Bean）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TaskBlueprint {

    private String taskName;
    private String displayName;
    private String group;
    private String description;
    private String paramExample;
    private BlueprintType type;
    private String dataClass;
    private boolean dynamicConfigurable;
    private boolean systemInternal;

    // 实时聚合计数（在查询蓝图列表时动态填充）
    private int totalInstances;
    private int runningCount;
    private int failingCount;
    private int scheduledCount;
    private int disabledCount;
}
