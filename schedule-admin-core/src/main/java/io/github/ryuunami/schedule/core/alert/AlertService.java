package io.github.ryuunami.schedule.core.alert;

import io.github.ryuunami.schedule.core.model.AlertChannel;
import io.github.ryuunami.schedule.core.model.AlertEventType;
import io.github.ryuunami.schedule.core.model.AlertMessage;
import io.github.ryuunami.schedule.core.model.JobConfig;
import io.github.ryuunami.schedule.core.model.ScheduleAdminException;
import io.github.ryuunami.schedule.core.repository.AlertChannelRepository;
import lombok.extern.slf4j.Slf4j;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * 告警管理与分发核心服务：
 * - 统一管理数据库告警通道与 application.yml 默认通道
 * - 实现连续失败阈值、超时校验、故障恢复判定以及基于时间窗的防风暴冷却收敛
 */
@Slf4j
public class AlertService {

    public static final String DEFAULT_YML_CHANNEL_ID = "default-yml-dingtalk";

    private final AlertChannelRepository channelRepository;
    private final List<AlertNotifier> notifiers;
    private final AlertChannel defaultYmlChannel;
    private final boolean globalEnabled;
    private final int defaultFailThreshold;
    private final int defaultCooldownMinutes;
    private final String applicationName;

    /**
     * 冷却收敛记录：key = channelId::taskName::taskInstance::eventType -> 上次发送时间
     */
    private final Map<String, Instant> cooldownMap = new ConcurrentHashMap<>();

    public AlertService(AlertChannelRepository channelRepository,
                        List<AlertNotifier> notifiers,
                        AlertChannel defaultYmlChannel,
                        boolean globalEnabled,
                        int defaultFailThreshold,
                        int defaultCooldownMinutes,
                        String applicationName) {
        this.channelRepository = channelRepository;
        this.notifiers = notifiers != null ? List.copyOf(notifiers) : List.of();
        this.defaultYmlChannel = defaultYmlChannel;
        this.globalEnabled = globalEnabled;
        this.defaultFailThreshold = Math.max(1, defaultFailThreshold);
        this.defaultCooldownMinutes = Math.max(0, defaultCooldownMinutes);
        this.applicationName = (applicationName == null || applicationName.isBlank()) ? "schedule-admin" : applicationName;
    }

    public List<AlertChannel> listChannelsMasked() {
        List<AlertChannel> result = new ArrayList<>();
        if (defaultYmlChannel != null) {
            result.add(maskSecret(defaultYmlChannel));
        }
        channelRepository.findAll().stream()
                .map(this::maskSecret)
                .forEach(result::add);
        return result;
    }

    public AlertChannel createChannel(AlertChannel req) {
        validateChannel(req);
        String id = (req.getChannelId() != null && !req.getChannelId().isBlank())
                ? req.getChannelId().trim()
                : "ch-" + UUID.randomUUID().toString().substring(0, 8);
        if (DEFAULT_YML_CHANNEL_ID.equals(id)) {
            throw ScheduleAdminException.badRequest("保留通道 ID 不允许占用");
        }
        if (channelRepository.findById(id).isPresent()) {
            throw ScheduleAdminException.conflict("告警通道 ID 已存在: " + id);
        }
        AlertChannel toSave = AlertChannel.builder()
                .channelId(id)
                .channelName(req.getChannelName().trim())
                .channelType(req.getChannelType())
                .webhookUrl(req.getWebhookUrl().trim())
                .secret(blankToNull(req.getSecret()))
                .atMobiles(blankToNull(req.getAtMobiles()))
                .atAll(req.isAtAll())
                .enabled(req.isEnabled())
                .defaultChannel(req.isDefaultChannel())
                .cooldownMinutes(req.getCooldownMinutes() >= 0 ? req.getCooldownMinutes() : defaultCooldownMinutes)
                .notifyOnFailure(req.isNotifyOnFailure())
                .notifyOnDead(req.isNotifyOnDead())
                .notifyOnRecovery(req.isNotifyOnRecovery())
                .notifyOnSuccess(req.isNotifyOnSuccess())
                .readOnly(false)
                .build();
        channelRepository.insert(toSave);
        return maskSecret(channelRepository.findById(id).orElse(toSave));
    }

    public AlertChannel updateChannel(String channelId, AlertChannel req) {
        if (DEFAULT_YML_CHANNEL_ID.equals(channelId)) {
            throw ScheduleAdminException.badRequest("配置文件默认通道为只读，请在 application.yml 中修改");
        }
        AlertChannel existing = channelRepository.findById(channelId)
                .orElseThrow(() -> ScheduleAdminException.notFound("告警通道不存在: " + channelId));
        validateChannel(req);

        // 前端传回脱敏占位或空值时保留原密钥
        String nextSecret = isMaskedPlaceholder(req.getSecret())
                ? existing.getSecret()
                : blankToNull(req.getSecret());

        AlertChannel updated = AlertChannel.builder()
                .channelId(channelId)
                .channelName(req.getChannelName().trim())
                .channelType(req.getChannelType())
                .webhookUrl(req.getWebhookUrl().trim())
                .secret(nextSecret)
                .atMobiles(blankToNull(req.getAtMobiles()))
                .atAll(req.isAtAll())
                .enabled(req.isEnabled())
                .defaultChannel(req.isDefaultChannel())
                .cooldownMinutes(req.getCooldownMinutes() >= 0 ? req.getCooldownMinutes() : defaultCooldownMinutes)
                .notifyOnFailure(req.isNotifyOnFailure())
                .notifyOnDead(req.isNotifyOnDead())
                .notifyOnRecovery(req.isNotifyOnRecovery())
                .notifyOnSuccess(req.isNotifyOnSuccess())
                .readOnly(false)
                .build();
        channelRepository.update(updated);
        return maskSecret(channelRepository.findById(channelId).orElse(updated));
    }

    public void deleteChannel(String channelId) {
        if (DEFAULT_YML_CHANNEL_ID.equals(channelId)) {
            throw ScheduleAdminException.badRequest("配置文件默认通道不可删除");
        }
        int deleted = channelRepository.delete(channelId);
        if (deleted == 0) {
            throw ScheduleAdminException.notFound("告警通道不存在: " + channelId);
        }
    }

    public void sendTestNotification(String channelId) {
        AlertChannel channel = resolveChannelById(channelId);
        AlertMessage testMsg = AlertMessage.builder()
                .eventType(AlertEventType.TEST)
                .applicationName(applicationName)
                .taskName("schedule-admin-test")
                .taskInstance("connectivity-check")
                .displayName("告警通道连通性测试")
                .endTime(Instant.now())
                .summary("如果您收到此消息，说明 Schedule Admin 告警通道配置正确。")
                .build();
        dispatchToChannel(channel, testMsg);
    }

    /**
     * 在任务执行完成后评估并派发告警（由异步线程调用）。
     */
    public void evaluateAndNotify(AlertMessage message, JobConfig jobConfig) {
        if (!globalEnabled) {
            return;
        }
        if (jobConfig != null && Boolean.FALSE.equals(jobConfig.getAlertEnabled())) {
            return;
        }

        if (message.getApplicationName() == null || message.getApplicationName().isBlank()) {
            message.setApplicationName(applicationName);
        }

        // 校验连续失败阈值
        if (message.getEventType() == AlertEventType.FAILURE) {
            int threshold = (jobConfig != null && jobConfig.getAlertFailThreshold() != null && jobConfig.getAlertFailThreshold() > 0)
                    ? jobConfig.getAlertFailThreshold()
                    : defaultFailThreshold;
            if (message.getConsecutiveFailures() < threshold) {
                return;
            }
        }

        List<AlertChannel> targetChannels = selectChannels(jobConfig);
        for (AlertChannel channel : targetChannels) {
            if (!channel.isEnabled() || !shouldNotifyEvent(channel, message.getEventType())) {
                continue;
            }
            if (isInCooldown(channel, message)) {
                log.debug("Alert suppressed by cooldown: channel={}, task={}/{}, event={}",
                        channel.getChannelId(), message.getTaskName(), message.getTaskInstance(), message.getEventType());
                continue;
            }
            try {
                dispatchToChannel(channel, message);
                recordSent(channel, message);
            } catch (Exception e) {
                log.error("Failed to send alert via channel [{}] for task [{}/{}]: {}",
                        channel.getChannelId(), message.getTaskName(), message.getTaskInstance(), e.getMessage(), e);
            }
        }
    }

    private List<AlertChannel> selectChannels(JobConfig jobConfig) {
        List<AlertChannel> all = new ArrayList<>();
        if (defaultYmlChannel != null) {
            all.add(defaultYmlChannel);
        }
        all.addAll(channelRepository.findAll());

        if (jobConfig != null && jobConfig.getAlertChannelIds() != null && !jobConfig.getAlertChannelIds().isBlank()) {
            Set<String> specified = Arrays.stream(jobConfig.getAlertChannelIds().split("[,;\\s]+"))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .collect(Collectors.toSet());
            return all.stream().filter(c -> specified.contains(c.getChannelId())).toList();
        }
        return all.stream().filter(AlertChannel::isDefaultChannel).toList();
    }

    private boolean shouldNotifyEvent(AlertChannel channel, AlertEventType eventType) {
        return switch (eventType) {
            case FAILURE, TIMEOUT -> channel.isNotifyOnFailure();
            case DEAD -> channel.isNotifyOnDead();
            case RECOVERY -> channel.isNotifyOnRecovery();
            case SUCCESS -> channel.isNotifyOnSuccess();
            case TEST -> true;
        };
    }

    private boolean isInCooldown(AlertChannel channel, AlertMessage message) {
        // 恢复通知和测试通知不做冷却抑制
        if (message.getEventType() == AlertEventType.RECOVERY || message.getEventType() == AlertEventType.TEST) {
            return false;
        }
        int minutes = channel.getCooldownMinutes();
        if (minutes <= 0) {
            return false;
        }
        String key = cooldownKey(channel, message);
        Instant lastSent = cooldownMap.get(key);
        return lastSent != null && Duration.between(lastSent, Instant.now()).compareTo(Duration.ofMinutes(minutes)) < 0;
    }

    private void recordSent(AlertChannel channel, AlertMessage message) {
        if (message.getEventType() == AlertEventType.RECOVERY) {
            // 故障恢复后重置失败告警的冷却窗口，保证下次再次失败能立刻预警
            cooldownMap.remove(channel.getChannelId() + "::" + message.getTaskName() + "::" + message.getTaskInstance() + "::FAILURE");
            return;
        }
        cooldownMap.put(cooldownKey(channel, message), Instant.now());
    }

    private static String cooldownKey(AlertChannel channel, AlertMessage message) {
        return channel.getChannelId() + "::" + message.getTaskName() + "::" + message.getTaskInstance() + "::" + message.getEventType();
    }

    private AlertChannel resolveChannelById(String channelId) {
        if (DEFAULT_YML_CHANNEL_ID.equals(channelId) && defaultYmlChannel != null) {
            return defaultYmlChannel;
        }
        return channelRepository.findById(channelId)
                .orElseThrow(() -> ScheduleAdminException.notFound("告警通道不存在: " + channelId));
    }

    private void dispatchToChannel(AlertChannel channel, AlertMessage message) {
        AlertNotifier notifier = notifiers.stream()
                .filter(n -> n.supports(channel.getChannelType()))
                .findFirst()
                .orElseThrow(() -> ScheduleAdminException.badRequest("不支持的告警通道类型: " + channel.getChannelType()));
        notifier.send(channel, message);
    }

    private void validateChannel(AlertChannel req) {
        if (req == null) {
            throw ScheduleAdminException.badRequest("请求体不能为空");
        }
        if (req.getChannelName() == null || req.getChannelName().isBlank()) {
            throw ScheduleAdminException.badRequest("通道名称不能为空");
        }
        if (req.getChannelType() == null) {
            throw ScheduleAdminException.badRequest("通道类型不能为空");
        }
        if (req.getWebhookUrl() == null || req.getWebhookUrl().isBlank()) {
            throw ScheduleAdminException.badRequest("Webhook 地址不能为空");
        }
    }

    private AlertChannel maskSecret(AlertChannel src) {
        String masked = (src.getSecret() != null && !src.getSecret().isBlank()) ? "******" : null;
        return AlertChannel.builder()
                .channelId(src.getChannelId())
                .channelName(src.getChannelName())
                .channelType(src.getChannelType())
                .webhookUrl(src.getWebhookUrl())
                .secret(masked)
                .atMobiles(src.getAtMobiles())
                .atAll(src.isAtAll())
                .enabled(src.isEnabled())
                .defaultChannel(src.isDefaultChannel())
                .cooldownMinutes(src.getCooldownMinutes())
                .notifyOnFailure(src.isNotifyOnFailure())
                .notifyOnDead(src.isNotifyOnDead())
                .notifyOnRecovery(src.isNotifyOnRecovery())
                .notifyOnSuccess(src.isNotifyOnSuccess())
                .readOnly(src.isReadOnly())
                .createdTime(src.getCreatedTime())
                .updatedTime(src.getUpdatedTime())
                .build();
    }

    private static boolean isMaskedPlaceholder(String secret) {
        return "******".equals(secret);
    }

    private static String blankToNull(String val) {
        return (val == null || val.isBlank()) ? null : val.trim();
    }
}
