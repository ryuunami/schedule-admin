package io.github.ryuunami.schedule.core.alert;

import io.github.ryuunami.schedule.core.model.AlertChannel;
import io.github.ryuunami.schedule.core.model.AlertChannelType;
import io.github.ryuunami.schedule.core.model.AlertMessage;

/**
 * 告警通知器 SPI 接口。业务项目可注册自定义 Bean 扩展企业微信、飞书、邮件等渠道。
 */
public interface AlertNotifier {

    boolean supports(AlertChannelType type);

    void send(AlertChannel channel, AlertMessage message);
}
