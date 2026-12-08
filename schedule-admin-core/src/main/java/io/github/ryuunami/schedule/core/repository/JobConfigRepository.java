package io.github.ryuunami.schedule.core.repository;

import io.github.ryuunami.schedule.core.model.JobConfig;
import org.springframework.jdbc.core.simple.JdbcClient;

import javax.sql.DataSource;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * 任务实例配置表（schedule_admin_job_config）JdbcClient 仓储。
 */
public class JobConfigRepository {

    private final JdbcClient jdbcClient;
    private final String table;

    public JobConfigRepository(DataSource dataSource, TableNameResolver tables) {
        this.jdbcClient = JdbcClient.create(dataSource);
        this.table = tables.jobConfigTable();
    }

    public List<JobConfig> findAll() {
        String sql = "SELECT * FROM " + table + " ORDER BY task_name ASC, task_instance ASC";
        return jdbcClient.sql(sql).query(this::mapRow).list();
    }

    public List<JobConfig> findByTaskName(String taskName) {
        String sql = "SELECT * FROM " + table + " WHERE task_name = :taskName ORDER BY task_instance ASC";
        return jdbcClient.sql(sql)
                .param("taskName", taskName)
                .query(this::mapRow)
                .list();
    }

    public Optional<JobConfig> findById(String taskName, String taskInstance) {
        String sql = "SELECT * FROM " + table + " WHERE task_name = :taskName AND task_instance = :taskInstance";
        return jdbcClient.sql(sql)
                .param("taskName", taskName)
                .param("taskInstance", taskInstance)
                .query(this::mapRow)
                .optional();
    }

    public void insert(JobConfig config) {
        Instant now = Instant.now();
        String sql = "INSERT INTO " + table + " (" +
                "task_name, task_instance, display_name, cron_expression, time_zone, task_params, " +
                "enabled, alert_enabled, alert_fail_threshold, timeout_threshold_ms, alert_channel_ids, " +
                "remark, updated_by, created_time, updated_time" +
                ") VALUES (" +
                ":taskName, :taskInstance, :displayName, :cronExpression, :timeZone, :taskParams, " +
                ":enabled, :alertEnabled, :alertFailThreshold, :timeoutThresholdMs, :alertChannelIds, " +
                ":remark, :updatedBy, :createdTime, :updatedTime)";
        jdbcClient.sql(sql)
                .param("taskName", config.getTaskName())
                .param("taskInstance", config.getTaskInstance())
                .param("displayName", config.getDisplayName())
                .param("cronExpression", config.getCronExpression())
                .param("timeZone", config.getTimeZone())
                .param("taskParams", config.getTaskParams())
                .param("enabled", config.isEnabled())
                .param("alertEnabled", config.getAlertEnabled())
                .param("alertFailThreshold", config.getAlertFailThreshold())
                .param("timeoutThresholdMs", config.getTimeoutThresholdMs())
                .param("alertChannelIds", config.getAlertChannelIds())
                .param("remark", config.getRemark())
                .param("updatedBy", config.getUpdatedBy())
                .param("createdTime", Timestamp.from(config.getCreatedTime() != null ? config.getCreatedTime() : now))
                .param("updatedTime", Timestamp.from(config.getUpdatedTime() != null ? config.getUpdatedTime() : now))
                .update();
    }

    public int update(JobConfig config) {
        String sql = "UPDATE " + table + " SET " +
                "display_name = :displayName, " +
                "cron_expression = :cronExpression, " +
                "time_zone = :timeZone, " +
                "task_params = :taskParams, " +
                "enabled = :enabled, " +
                "alert_enabled = :alertEnabled, " +
                "alert_fail_threshold = :alertFailThreshold, " +
                "timeout_threshold_ms = :timeoutThresholdMs, " +
                "alert_channel_ids = :alertChannelIds, " +
                "remark = :remark, " +
                "updated_by = :updatedBy, " +
                "updated_time = :updatedTime " +
                "WHERE task_name = :taskName AND task_instance = :taskInstance";
        return jdbcClient.sql(sql)
                .param("displayName", config.getDisplayName())
                .param("cronExpression", config.getCronExpression())
                .param("timeZone", config.getTimeZone())
                .param("taskParams", config.getTaskParams())
                .param("enabled", config.isEnabled())
                .param("alertEnabled", config.getAlertEnabled())
                .param("alertFailThreshold", config.getAlertFailThreshold())
                .param("timeoutThresholdMs", config.getTimeoutThresholdMs())
                .param("alertChannelIds", config.getAlertChannelIds())
                .param("remark", config.getRemark())
                .param("updatedBy", config.getUpdatedBy())
                .param("updatedTime", Timestamp.from(Instant.now()))
                .param("taskName", config.getTaskName())
                .param("taskInstance", config.getTaskInstance())
                .update();
    }

    public int updateEnabled(String taskName, String taskInstance, boolean enabled, String updatedBy) {
        String sql = "UPDATE " + table + " SET enabled = :enabled, updated_by = :updatedBy, updated_time = :updatedTime " +
                "WHERE task_name = :taskName AND task_instance = :taskInstance";
        return jdbcClient.sql(sql)
                .param("enabled", enabled)
                .param("updatedBy", updatedBy)
                .param("updatedTime", Timestamp.from(Instant.now()))
                .param("taskName", taskName)
                .param("taskInstance", taskInstance)
                .update();
    }

    public int delete(String taskName, String taskInstance) {
        String sql = "DELETE FROM " + table + " WHERE task_name = :taskName AND task_instance = :taskInstance";
        return jdbcClient.sql(sql)
                .param("taskName", taskName)
                .param("taskInstance", taskInstance)
                .update();
    }

    private JobConfig mapRow(ResultSet rs, int rowNum) throws SQLException {
        return JobConfig.builder()
                .taskName(rs.getString("task_name"))
                .taskInstance(rs.getString("task_instance"))
                .displayName(rs.getString("display_name"))
                .cronExpression(rs.getString("cron_expression"))
                .timeZone(rs.getString("time_zone"))
                .taskParams(rs.getString("task_params"))
                .enabled(rs.getBoolean("enabled"))
                .alertEnabled(getNullableBoolean(rs, "alert_enabled"))
                .alertFailThreshold(getNullableInt(rs, "alert_fail_threshold"))
                .timeoutThresholdMs(getNullableLong(rs, "timeout_threshold_ms"))
                .alertChannelIds(rs.getString("alert_channel_ids"))
                .remark(rs.getString("remark"))
                .updatedBy(rs.getString("updated_by"))
                .createdTime(toInstant(rs.getTimestamp("created_time")))
                .updatedTime(toInstant(rs.getTimestamp("updated_time")))
                .build();
    }

    private static Boolean getNullableBoolean(ResultSet rs, String col) throws SQLException {
        Object val = rs.getObject(col);
        if (val == null) {
            return null;
        }
        if (val instanceof Boolean b) {
            return b;
        }
        if (val instanceof Number n) {
            return n.intValue() != 0;
        }
        return Boolean.parseBoolean(val.toString());
    }

    private static Integer getNullableInt(ResultSet rs, String col) throws SQLException {
        int v = rs.getInt(col);
        return rs.wasNull() ? null : v;
    }

    private static Long getNullableLong(ResultSet rs, String col) throws SQLException {
        long v = rs.getLong(col);
        return rs.wasNull() ? null : v;
    }

    private static Instant toInstant(Timestamp ts) {
        return ts == null ? null : ts.toInstant();
    }
}
