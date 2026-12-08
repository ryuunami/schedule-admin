package io.github.ryuunami.schedule.core.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 新增或修改告警通道的请求体（全部采用包装类型，兼容 Jackson 3 默认严格原始类型反序列化策略）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AlertChannelRequest {

    private String channelId;
    private String channelName;
    private AlertChannelType channelType;
    private String webhookUrl;
    private String secret;
    private String atMobiles;
    private Boolean atAll;
    private Boolean enabled;
    private Boolean defaultChannel;
    private Integer cooldownMinutes;
    private Boolean notifyOnFailure;
    private Boolean notifyOnDead;
    private Boolean notifyOnRecovery;
    private Boolean notifyOnSuccess;

    public AlertChannel toAlertChannel() {
        return AlertChannel.builder()
                .channelId(channelId)
                .channelName(channelName)
                .channelType(channelType)
                .webhookUrl(webhookUrl)
                .secret(secret)
                .atMobiles(atMobiles)
                .atAll(Boolean.TRUE.equals(atAll))
                .enabled(enabled == null || enabled)
                .defaultChannel(Boolean.TRUE.equals(defaultChannel))
                .cooldownMinutes(cooldownMinutes != null ? cooldownMinutes : -1)
                .notifyOnFailure(notifyOnFailure == null || notifyOnFailure)
                .notifyOnDead(notifyOnDead == null || notifyOnDead)
                .notifyOnRecovery(notifyOnRecovery == null || notifyOnRecovery)
                .notifyOnSuccess(Boolean.TRUE.equals(notifyOnSuccess))
                .build();
    }
}
