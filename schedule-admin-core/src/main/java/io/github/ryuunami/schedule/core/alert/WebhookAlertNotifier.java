package io.github.ryuunami.schedule.core.alert;

import io.github.ryuunami.schedule.core.model.AlertChannel;
import io.github.ryuunami.schedule.core.model.AlertChannelType;
import io.github.ryuunami.schedule.core.model.AlertMessage;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

/**
 * 通用 JSON Webhook 告警通知器，便于对接企业微信、飞书或自研监控平台。
 */
public class WebhookAlertNotifier implements AlertNotifier {

    private final RestClient restClient;
    private final JsonMapper jsonMapper;

    public WebhookAlertNotifier(RestClient restClient, JsonMapper jsonMapper) {
        this.restClient = restClient;
        this.jsonMapper = jsonMapper;
    }

    @Override
    public boolean supports(AlertChannelType type) {
        return type == AlertChannelType.WEBHOOK;
    }

    @Override
    public void send(AlertChannel channel, AlertMessage message) {
        String payload = jsonMapper.writeValueAsString(message);
        RestClient.RequestBodySpec spec = restClient.post()
                .uri(channel.getWebhookUrl())
                .contentType(MediaType.APPLICATION_JSON);

        if (channel.getSecret() != null && !channel.getSecret().isBlank()) {
            long ts = System.currentTimeMillis();
            spec = spec
                    .header("X-Schedule-Timestamp", String.valueOf(ts))
                    .header("X-Schedule-Signature", hmacHex(channel.getSecret(), ts + "\n" + payload));
        }

        spec.body(payload).retrieve().toBodilessEntity();
    }

    private static String hmacHex(String secret, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("计算 Webhook 签名失败", e);
        }
    }
}
