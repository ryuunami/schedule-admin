package io.github.ryuunami.schedule.core.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 执行日志分页检索条件。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LogQuery {

    private String taskName;
    private String taskInstance;
    private ExecutionStatus status;
    private TriggerType triggerType;
    private Instant startFrom;
    private Instant startTo;
    private String keyword;

    @Builder.Default
    private int page = 1;

    @Builder.Default
    private int size = 20;
}
