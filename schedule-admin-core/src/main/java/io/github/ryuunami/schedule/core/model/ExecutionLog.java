package io.github.ryuunami.schedule.core.model;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 任务执行日志记录实体。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExecutionLog {

    /**
     * 64 位雪花 ID，序列化为字符串以避免前端 JavaScript Number 精度丢失（超过 2^53 - 1）。
     */
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long id;
    private String taskName;
    private String taskInstance;
    private String displayName;
    private TriggerType triggerType;
    private String pickedBy;
    private String taskParams;
    private Instant executionTime;
    private Instant startTime;
    private Instant endTime;
    private long durationMs;
    private ExecutionStatus status;
    private String exceptionClass;
    private String exceptionMessage;
    private String exceptionStacktrace;
    private Instant createdTime;
}
