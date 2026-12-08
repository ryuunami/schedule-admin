package io.github.ryuunami.schedule.core.repository;

import io.github.ryuunami.schedule.core.model.ExecutionLog;
import io.github.ryuunami.schedule.core.model.ExecutionStatus;
import io.github.ryuunami.schedule.core.model.LogQuery;
import io.github.ryuunami.schedule.core.model.PageResult;
import io.github.ryuunami.schedule.core.model.TriggerType;
import org.springframework.jdbc.core.simple.JdbcClient;

import javax.sql.DataSource;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 任务执行日志表（schedule_admin_execution_log）JdbcClient 仓储。
 */
public class ExecutionLogRepository {

    private final JdbcClient jdbcClient;
    private final String table;
    private final SnowflakeIdGenerator idGenerator;

    public ExecutionLogRepository(DataSource dataSource, TableNameResolver tables, SnowflakeIdGenerator idGenerator) {
        this.jdbcClient = JdbcClient.create(dataSource);
        this.table = tables.executionLogTable();
        this.idGenerator = idGenerator;
    }

    public long insert(ExecutionLog log) {
        long id = log.getId() != null ? log.getId() : idGenerator.nextId();
        Instant now = Instant.now();
        String sql = "INSERT INTO " + table + " (" +
                "id, task_name, task_instance, display_name, trigger_type, picked_by, task_params, " +
                "execution_time, start_time, end_time, duration_ms, status, " +
                "exception_class, exception_message, exception_stacktrace, created_time" +
                ") VALUES (" +
                ":id, :taskName, :taskInstance, :displayName, :triggerType, :pickedBy, :taskParams, " +
                ":executionTime, :startTime, :endTime, :durationMs, :status, " +
                ":exceptionClass, :exceptionMessage, :exceptionStacktrace, :createdTime)";
        jdbcClient.sql(sql)
                .param("id", id)
                .param("taskName", log.getTaskName())
                .param("taskInstance", log.getTaskInstance())
                .param("displayName", log.getDisplayName())
                .param("triggerType", (log.getTriggerType() != null ? log.getTriggerType() : TriggerType.SCHEDULED).name())
                .param("pickedBy", log.getPickedBy())
                .param("taskParams", log.getTaskParams())
                .param("executionTime", Timestamp.from(log.getExecutionTime() != null ? log.getExecutionTime() : now))
                .param("startTime", Timestamp.from(log.getStartTime() != null ? log.getStartTime() : now))
                .param("endTime", Timestamp.from(log.getEndTime() != null ? log.getEndTime() : now))
                .param("durationMs", log.getDurationMs())
                .param("status", (log.getStatus() != null ? log.getStatus() : ExecutionStatus.SUCCESS).name())
                .param("exceptionClass", log.getExceptionClass())
                .param("exceptionMessage", log.getExceptionMessage())
                .param("exceptionStacktrace", log.getExceptionStacktrace())
                .param("createdTime", Timestamp.from(log.getCreatedTime() != null ? log.getCreatedTime() : now))
                .update();
        return id;
    }

    public Optional<ExecutionLog> findById(long id) {
        String sql = "SELECT * FROM " + table + " WHERE id = :id";
        return jdbcClient.sql(sql)
                .param("id", id)
                .query(this::mapRow)
                .optional();
    }

    public PageResult<ExecutionLog> queryPage(LogQuery query) {
        int page = Math.max(1, query.getPage());
        int size = Math.min(200, Math.max(1, query.getSize()));
        int offset = (page - 1) * size;

        StringBuilder where = new StringBuilder(" WHERE 1=1");
        Map<String, Object> params = new LinkedHashMap<>();
        buildWhereClause(query, where, params);

        String countSql = "SELECT COUNT(*) FROM " + table + where;
        Long total = bindParams(jdbcClient.sql(countSql), params).query(Long.class).single();
        if (total == null || total == 0L) {
            return PageResult.empty(page, size);
        }

        // 列表查询不加载大字段 exception_stacktrace 以降低 IO 与带宽消耗
        String listSql = "SELECT id, task_name, task_instance, display_name, trigger_type, picked_by, task_params, " +
                "execution_time, start_time, end_time, duration_ms, status, exception_class, exception_message, " +
                "NULL AS exception_stacktrace, created_time FROM " + table + where +
                " ORDER BY start_time DESC, id DESC LIMIT :limit OFFSET :offset";
        params.put("limit", size);
        params.put("offset", offset);

        List<ExecutionLog> records = bindParams(jdbcClient.sql(listSql), params)
                .query(this::mapRow)
                .list();
        return new PageResult<>(records, total, page, size);
    }

    public List<ExecutionLog> findRecentFailures(int limit) {
        String sql = "SELECT id, task_name, task_instance, display_name, trigger_type, picked_by, task_params, " +
                "execution_time, start_time, end_time, duration_ms, status, exception_class, exception_message, " +
                "NULL AS exception_stacktrace, created_time FROM " + table +
                " WHERE status IN ('FAILED', 'DEAD') ORDER BY start_time DESC, id DESC LIMIT :limit";
        return jdbcClient.sql(sql)
                .param("limit", limit)
                .query(this::mapRow)
                .list();
    }

    /**
     * 拉取给定时间区间内的轻量执行样本（用于跨数据库统计今日指标与近 7 日趋势）。
     */
    public List<LogMetricSample> findMetricSamplesSince(Instant since) {
        String sql = "SELECT start_time, duration_ms, status FROM " + table + " WHERE start_time >= :since";
        return jdbcClient.sql(sql)
                .param("since", Timestamp.from(since))
                .query((rs, rowNum) -> new LogMetricSample(
                        rs.getTimestamp("start_time").toInstant(),
                        rs.getLong("duration_ms"),
                        ExecutionStatus.valueOf(rs.getString("status"))))
                .list();
    }

    /**
     * 按批次清理早于 cutoff 的过期日志，兼容 MySQL / PostgreSQL / H2 且避免大事务锁表。
     */
    public int deleteOlderThanInBatches(Instant cutoff, int batchSize) {
        int totalDeleted = 0;
        String selectIdsSql = "SELECT id FROM " + table + " WHERE created_time < :cutoff ORDER BY id ASC LIMIT :limit";
        while (true) {
            List<Long> ids = jdbcClient.sql(selectIdsSql)
                    .param("cutoff", Timestamp.from(cutoff))
                    .param("limit", batchSize)
                    .query(Long.class)
                    .list();
            if (ids.isEmpty()) {
                break;
            }
            String deleteSql = "DELETE FROM " + table + " WHERE id IN (:ids)";
            int deleted = jdbcClient.sql(deleteSql)
                    .param("ids", ids)
                    .update();
            totalDeleted += deleted;
            if (ids.size() < batchSize) {
                break;
            }
        }
        return totalDeleted;
    }

    private void buildWhereClause(LogQuery query, StringBuilder where, Map<String, Object> params) {
        if (query.getTaskName() != null && !query.getTaskName().isBlank()) {
            where.append(" AND task_name = :taskName");
            params.put("taskName", query.getTaskName().trim());
        }
        if (query.getTaskInstance() != null && !query.getTaskInstance().isBlank()) {
            where.append(" AND task_instance LIKE :taskInstance");
            params.put("taskInstance", "%" + query.getTaskInstance().trim() + "%");
        }
        if (query.getStatus() != null) {
            where.append(" AND status = :status");
            params.put("status", query.getStatus().name());
        }
        if (query.getTriggerType() != null) {
            where.append(" AND trigger_type = :triggerType");
            params.put("triggerType", query.getTriggerType().name());
        }
        if (query.getStartFrom() != null) {
            where.append(" AND start_time >= :startFrom");
            params.put("startFrom", Timestamp.from(query.getStartFrom()));
        }
        if (query.getStartTo() != null) {
            where.append(" AND start_time <= :startTo");
            params.put("startTo", Timestamp.from(query.getStartTo()));
        }
        if (query.getKeyword() != null && !query.getKeyword().isBlank()) {
            where.append(" AND (task_name LIKE :kw OR task_instance LIKE :kw OR display_name LIKE :kw OR exception_message LIKE :kw)");
            params.put("kw", "%" + query.getKeyword().trim() + "%");
        }
    }

    private JdbcClient.StatementSpec bindParams(JdbcClient.StatementSpec spec, Map<String, Object> params) {
        JdbcClient.StatementSpec current = spec;
        for (Map.Entry<String, Object> entry : params.entrySet()) {
            current = current.param(entry.getKey(), entry.getValue());
        }
        return current;
    }

    private ExecutionLog mapRow(ResultSet rs, int rowNum) throws SQLException {
        String trigger = rs.getString("trigger_type");
        String status = rs.getString("status");
        return ExecutionLog.builder()
                .id(rs.getLong("id"))
                .taskName(rs.getString("task_name"))
                .taskInstance(rs.getString("task_instance"))
                .displayName(rs.getString("display_name"))
                .triggerType(trigger != null ? TriggerType.valueOf(trigger) : TriggerType.SCHEDULED)
                .pickedBy(rs.getString("picked_by"))
                .taskParams(rs.getString("task_params"))
                .executionTime(toInstant(rs.getTimestamp("execution_time")))
                .startTime(toInstant(rs.getTimestamp("start_time")))
                .endTime(toInstant(rs.getTimestamp("end_time")))
                .durationMs(rs.getLong("duration_ms"))
                .status(status != null ? ExecutionStatus.valueOf(status) : ExecutionStatus.SUCCESS)
                .exceptionClass(rs.getString("exception_class"))
                .exceptionMessage(rs.getString("exception_message"))
                .exceptionStacktrace(rs.getString("exception_stacktrace"))
                .createdTime(toInstant(rs.getTimestamp("created_time")))
                .build();
    }

    private static Instant toInstant(Timestamp ts) {
        return ts == null ? null : ts.toInstant();
    }

    public record LogMetricSample(Instant startTime, long durationMs, ExecutionStatus status) {
    }
}
