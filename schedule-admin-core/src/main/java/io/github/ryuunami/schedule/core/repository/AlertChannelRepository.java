package io.github.ryuunami.schedule.core.repository;

import io.github.ryuunami.schedule.core.model.AlertChannel;
import io.github.ryuunami.schedule.core.model.AlertChannelType;
import org.springframework.jdbc.core.simple.JdbcClient;

import javax.sql.DataSource;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * 告警通道配置表（schedule_admin_alert_channel）JdbcClient 仓储。
 */
public class AlertChannelRepository {

    private final JdbcClient jdbcClient;
    private final String table;

    public AlertChannelRepository(DataSource dataSource, TableNameResolver tables) {
        this.jdbcClient = JdbcClient.create(dataSource);
        this.table = tables.alertChannelTable();
    }

    public List<AlertChannel> findAll() {
        String sql = "SELECT * FROM " + table + " ORDER BY is_default DESC, created_time ASC";
        return jdbcClient.sql(sql).query(this::mapRow).list();
    }

    public Optional<AlertChannel> findById(String channelId) {
        String sql = "SELECT * FROM " + table + " WHERE channel_id = :channelId";
        return jdbcClient.sql(sql)
                .param("channelId", channelId)
                .query(this::mapRow)
                .optional();
    }

    public void insert(AlertChannel channel) {
        Instant now = Instant.now();
        String sql = "INSERT INTO " + table + " (" +
                "channel_id, channel_name, channel_type, webhook_url, secret, at_mobiles, at_all, " +
                "enabled, is_default, cooldown_minutes, notify_on_failure, notify_on_dead, " +
                "notify_on_recovery, notify_on_success, created_time, updated_time" +
                ") VALUES (" +
                ":channelId, :channelName, :channelType, :webhookUrl, :secret, :atMobiles, :atAll, " +
                ":enabled, :isDefault, :cooldownMinutes, :notifyOnFailure, :notifyOnDead, " +
                ":notifyOnRecovery, :notifyOnSuccess, :createdTime, :updatedTime)";
        jdbcClient.sql(sql)
                .param("channelId", channel.getChannelId())
                .param("channelName", channel.getChannelName())
                .param("channelType", channel.getChannelType().name())
                .param("webhookUrl", channel.getWebhookUrl())
                .param("secret", channel.getSecret())
                .param("atMobiles", channel.getAtMobiles())
                .param("atAll", channel.isAtAll())
                .param("enabled", channel.isEnabled())
                .param("isDefault", channel.isDefaultChannel())
                .param("cooldownMinutes", channel.getCooldownMinutes())
                .param("notifyOnFailure", channel.isNotifyOnFailure())
                .param("notifyOnDead", channel.isNotifyOnDead())
                .param("notifyOnRecovery", channel.isNotifyOnRecovery())
                .param("notifyOnSuccess", channel.isNotifyOnSuccess())
                .param("createdTime", Timestamp.from(channel.getCreatedTime() != null ? channel.getCreatedTime() : now))
                .param("updatedTime", Timestamp.from(channel.getUpdatedTime() != null ? channel.getUpdatedTime() : now))
                .update();
    }

    public int update(AlertChannel channel) {
        String sql = "UPDATE " + table + " SET " +
                "channel_name = :channelName, " +
                "channel_type = :channelType, " +
                "webhook_url = :webhookUrl, " +
                "secret = :secret, " +
                "at_mobiles = :atMobiles, " +
                "at_all = :atAll, " +
                "enabled = :enabled, " +
                "is_default = :isDefault, " +
                "cooldown_minutes = :cooldownMinutes, " +
                "notify_on_failure = :notifyOnFailure, " +
                "notify_on_dead = :notifyOnDead, " +
                "notify_on_recovery = :notifyOnRecovery, " +
                "notify_on_success = :notifyOnSuccess, " +
                "updated_time = :updatedTime " +
                "WHERE channel_id = :channelId";
        return jdbcClient.sql(sql)
                .param("channelName", channel.getChannelName())
                .param("channelType", channel.getChannelType().name())
                .param("webhookUrl", channel.getWebhookUrl())
                .param("secret", channel.getSecret())
                .param("atMobiles", channel.getAtMobiles())
                .param("atAll", channel.isAtAll())
                .param("enabled", channel.isEnabled())
                .param("isDefault", channel.isDefaultChannel())
                .param("cooldownMinutes", channel.getCooldownMinutes())
                .param("notifyOnFailure", channel.isNotifyOnFailure())
                .param("notifyOnDead", channel.isNotifyOnDead())
                .param("notifyOnRecovery", channel.isNotifyOnRecovery())
                .param("notifyOnSuccess", channel.isNotifyOnSuccess())
                .param("updatedTime", Timestamp.from(Instant.now()))
                .param("channelId", channel.getChannelId())
                .update();
    }

    public int delete(String channelId) {
        String sql = "DELETE FROM " + table + " WHERE channel_id = :channelId";
        return jdbcClient.sql(sql)
                .param("channelId", channelId)
                .update();
    }

    private AlertChannel mapRow(ResultSet rs, int rowNum) throws SQLException {
        return AlertChannel.builder()
                .channelId(rs.getString("channel_id"))
                .channelName(rs.getString("channel_name"))
                .channelType(AlertChannelType.valueOf(rs.getString("channel_type")))
                .webhookUrl(rs.getString("webhook_url"))
                .secret(rs.getString("secret"))
                .atMobiles(rs.getString("at_mobiles"))
                .atAll(rs.getBoolean("at_all"))
                .enabled(rs.getBoolean("enabled"))
                .defaultChannel(rs.getBoolean("is_default"))
                .cooldownMinutes(rs.getInt("cooldown_minutes"))
                .notifyOnFailure(rs.getBoolean("notify_on_failure"))
                .notifyOnDead(rs.getBoolean("notify_on_dead"))
                .notifyOnRecovery(rs.getBoolean("notify_on_recovery"))
                .notifyOnSuccess(rs.getBoolean("notify_on_success"))
                .readOnly(false)
                .createdTime(toInstant(rs.getTimestamp("created_time")))
                .updatedTime(toInstant(rs.getTimestamp("updated_time")))
                .build();
    }

    private static Instant toInstant(Timestamp ts) {
        return ts == null ? null : ts.toInstant();
    }
}
