package io.github.ryuunami.schedule.core.task;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

/**
 * 针对已停用动态任务实例执行单次临时试跑时的内部代理载荷。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ManualTriggerPayload implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private String targetTaskName;
    private String targetTaskInstance;
    private DynamicTaskData taskData;
}
