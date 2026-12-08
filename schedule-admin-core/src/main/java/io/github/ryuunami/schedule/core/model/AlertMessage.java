package io.github.ryuunami.schedule.core.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 告警派发事件消息载体。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AlertMessage {

    private AlertEventType eventType;
    private String applicationName;
    private String taskName;
    private String taskInstance;
    private String displayName;
    private String pickedBy;
    private Instant executionTime;
    private Instant startTime;
    private Instant endTime;
    private long durationMs;
    private int consecutiveFailures;
    private String exceptionClass;
    private String exceptionMessage;
    private String summary;
}
