package io.github.ryuunami.schedule.core.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 告警通知通道配置（数据库存储或 yml 默认只读通道）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AlertChannel {

    private String channelId;
    private String channelName;
    private AlertChannelType channelType;
    private String webhookUrl;
    private String secret;
    private String atMobiles;
    private boolean atAll;
    private boolean enabled;
    private boolean defaultChannel;
    private int cooldownMinutes;
    private boolean notifyOnFailure;
    private boolean notifyOnDead;
    private boolean notifyOnRecovery;
    private boolean notifyOnSuccess;
    /**
     * 标识该通道是否来自 application.yml 配置（只读，不可通过接口删除）。
     */
    private boolean readOnly;
    private Instant createdTime;
    private Instant updatedTime;
}
