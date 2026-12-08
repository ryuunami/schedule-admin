package io.github.ryuunami.schedule.core.alert;

import io.github.ryuunami.schedule.core.model.AlertChannel;
import io.github.ryuunami.schedule.core.model.AlertChannelType;
import io.github.ryuunami.schedule.core.model.AlertMessage;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 钉钉群自定义机器人告警通知实现，支持 HmacSHA256 加签、Markdown 消息卡片及 @ 提醒。
 */
public class DingTalkAlertNotifier implements AlertNotifier {

    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    private final RestClient restClient;
    private final JsonMapper jsonMapper;

    public DingTalkAlertNotifier(RestClient restClient, JsonMapper jsonMapper) {
        this.restClient = restClient;
        this.jsonMapper = jsonMapper;
    }

    @Override
    public boolean supports(AlertChannelType type) {
        return type == AlertChannelType.DINGTALK;
    }

    @Override
    public void send(AlertChannel channel, AlertMessage message) {
        String targetUrl = buildSignedUrl(channel.getWebhookUrl(), channel.getSecret());
        String title = String.format("[%s] 定时任务%s",
                safe(message.getApplicationName(), "ScheduleAdmin"),
                message.getEventType().getLabel());

        StringBuilder md = new StringBuilder();
        md.append("### ").append(title).append("\n\n");
        md.append("- **任务蓝图**: `").append(safe(message.getTaskName(), "-")).append("`\n");
        md.append("- **任务实例**: `").append(safe(message.getTaskInstance(), "-")).append("`");
        if (message.getDisplayName() != null && !message.getDisplayName().isBlank()) {
            md.append(" (").append(message.getDisplayName()).append(")");
        }
        md.append("\n");
        md.append("- **事件类型**: ").append(message.getEventType().getLabel()).append("\n");
        if (message.getPickedBy() != null && !message.getPickedBy().isBlank()) {
            md.append("- **执行节点**: `").append(message.getPickedBy()).append("`\n");
        }
        if (message.getEndTime() != null) {
            md.append("- **触发/结束时间**: ").append(TIME_FMT.format(message.getEndTime())).append("\n");
        }
        if (message.getDurationMs() > 0) {
            md.append("- **执行耗时**: ").append(message.getDurationMs()).append(" ms\n");
        }
        if (message.getConsecutiveFailures() > 0) {
            md.append("- **连续失败次数**: ").append(message.getConsecutiveFailures()).append("\n");
        }
        if (message.getExceptionClass() != null && !message.getExceptionClass().isBlank()) {
            md.append("- **异常类型**: `").append(message.getExceptionClass()).append("`\n");
        }
        if (message.getExceptionMessage() != null && !message.getExceptionMessage().isBlank()) {
            md.append("- **异常详情**: ").append(truncate(message.getExceptionMessage(), 500)).append("\n");
        }
        if (message.getSummary() != null && !message.getSummary().isBlank()) {
            md.append("- **附加说明**: ").append(message.getSummary()).append("\n");
        }

        List<String> mobiles = parseMobiles(channel.getAtMobiles());
        if (!mobiles.isEmpty()) {
            md.append("\n");
            for (String mobile : mobiles) {
                md.append("@").append(mobile).append(" ");
            }
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("msgtype", "markdown");
        body.put("markdown", Map.of("title", title, "text", md.toString()));
        body.put("at", Map.of("atMobiles", mobiles, "isAtAll", channel.isAtAll()));

        String responseBody = restClient.post()
                .uri(targetUrl)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(String.class);

        if (responseBody != null && !responseBody.isBlank()) {
            JsonNode root = jsonMapper.readTree(responseBody);
            int errCode = root.path("errcode").asInt(0);
            if (errCode != 0) {
                throw new IllegalStateException("钉钉机器人返回错误: errcode=" + errCode
                        + ", errmsg=" + root.path("errmsg").asString("unknown"));
            }
        }
    }

    static String buildSignedUrl(String webhookUrl, String secret) {
        if (secret == null || secret.isBlank()) {
            return webhookUrl;
        }
        try {
            long timestamp = System.currentTimeMillis();
            String stringToSign = timestamp + "\n" + secret;
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] signData = mac.doFinal(stringToSign.getBytes(StandardCharsets.UTF_8));
            String sign = URLEncoder.encode(Base64.getEncoder().encodeToString(signData), StandardCharsets.UTF_8);
            String separator = webhookUrl.contains("?") ? "&" : "?";
            return webhookUrl + separator + "timestamp=" + timestamp + "&sign=" + sign;
        } catch (Exception e) {
            throw new IllegalStateException("计算钉钉加签失败", e);
        }
    }

    private static List<String> parseMobiles(String atMobiles) {
        if (atMobiles == null || atMobiles.isBlank()) {
            return List.of();
        }
        return Arrays.stream(atMobiles.split("[,;\\s]+"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private static String safe(String value, String fallback) {
        return (value == null || value.isBlank()) ? fallback : value;
    }

    private static String truncate(String text, int maxLen) {
        if (text == null || text.length() <= maxLen) {
            return text;
        }
        return text.substring(0, maxLen) + "...";
    }
}
