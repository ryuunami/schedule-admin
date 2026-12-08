package io.github.ryuunami.schedule.core.alert;

import io.github.ryuunami.schedule.core.model.AlertChannel;
import io.github.ryuunami.schedule.core.model.AlertChannelType;
import io.github.ryuunami.schedule.core.model.AlertEventType;
import io.github.ryuunami.schedule.core.model.AlertMessage;
import io.github.ryuunami.schedule.core.model.JobConfig;
import io.github.ryuunami.schedule.core.repository.AlertChannelRepository;
import io.github.ryuunami.schedule.core.repository.SchemaInitializer;
import io.github.ryuunami.schedule.core.repository.TableNameResolver;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AlertServiceTest {

    @Test
    void shouldSignDingTalkWebhookUrlWhenSecretProvided() {
        String url = DingTalkAlertNotifier.buildSignedUrl("https://oapi.dingtalk.com/robot/send?access_token=abc", "SEC123456");
        assertThat(url).contains("&timestamp=").contains("&sign=");
    }

    @Test
    void shouldRespectFailThresholdCooldownAndRecoveryReset() {
        DriverManagerDataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:alert_svc_test;DB_CLOSE_DELAY=-1", "sa", "");
        TableNameResolver tables = new TableNameResolver("");
        new SchemaInitializer(ds, tables).initialize();
        AlertChannelRepository repo = new AlertChannelRepository(ds, tables);

        List<AlertMessage> sent = new ArrayList<>();
        AlertNotifier stubNotifier = new AlertNotifier() {
            @Override
            public boolean supports(AlertChannelType type) {
                return type == AlertChannelType.DINGTALK;
            }

            @Override
            public void send(AlertChannel channel, AlertMessage message) {
                sent.add(message);
            }
        };

        AlertChannel defaultChannel = AlertChannel.builder()
                .channelId(AlertService.DEFAULT_YML_CHANNEL_ID)
                .channelName("测试钉钉")
                .channelType(AlertChannelType.DINGTALK)
                .webhookUrl("https://example.invalid/hook")
                .enabled(true)
                .defaultChannel(true)
                .cooldownMinutes(10)
                .notifyOnFailure(true)
                .notifyOnDead(true)
                .notifyOnRecovery(true)
                .notifyOnSuccess(false)
                .readOnly(true)
                .build();

        AlertService alertService = new AlertService(repo, List.of(stubNotifier), defaultChannel, true, 2, 10, "test-app");
        JobConfig cfg = JobConfig.builder().taskName("job-a").taskInstance("inst-1").build();

        // 连续失败 1 次未达阈值 2，不告警
        alertService.evaluateAndNotify(AlertMessage.builder()
                .eventType(AlertEventType.FAILURE).taskName("job-a").taskInstance("inst-1")
                .consecutiveFailures(1).endTime(Instant.now()).build(), cfg);
        assertThat(sent).isEmpty();

        // 连续失败 2 次达阈值，触发告警
        alertService.evaluateAndNotify(AlertMessage.builder()
                .eventType(AlertEventType.FAILURE).taskName("job-a").taskInstance("inst-1")
                .consecutiveFailures(2).endTime(Instant.now()).build(), cfg);
        assertThat(sent).hasSize(1);

        // 冷却窗口内第 3 次失败被抑制
        alertService.evaluateAndNotify(AlertMessage.builder()
                .eventType(AlertEventType.FAILURE).taskName("job-a").taskInstance("inst-1")
                .consecutiveFailures(3).endTime(Instant.now()).build(), cfg);
        assertThat(sent).hasSize(1);

        // 故障恢复通知立即发送，并重置失败冷却窗口
        alertService.evaluateAndNotify(AlertMessage.builder()
                .eventType(AlertEventType.RECOVERY).taskName("job-a").taskInstance("inst-1")
                .endTime(Instant.now()).build(), cfg);
        assertThat(sent).hasSize(2);

        // 恢复后再次达到失败阈值可立即触发新告警
        alertService.evaluateAndNotify(AlertMessage.builder()
                .eventType(AlertEventType.FAILURE).taskName("job-a").taskInstance("inst-1")
                .consecutiveFailures(2).endTime(Instant.now()).build(), cfg);
        assertThat(sent).hasSize(3);
    }
}
