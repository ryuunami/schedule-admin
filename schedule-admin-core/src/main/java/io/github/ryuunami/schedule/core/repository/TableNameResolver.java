package io.github.ryuunami.schedule.core.repository;

import java.util.regex.Pattern;

/**
 * 统一解析并校验带可选前缀的数据库表名，防止非法标识符拼入 SQL。
 */
public class TableNameResolver {

    private static final Pattern SAFE_PREFIX = Pattern.compile("^[a-zA-Z0-9_]*$");

    private final String prefix;

    public TableNameResolver(String tablePrefix) {
        String normalized = tablePrefix == null ? "" : tablePrefix.trim();
        if (!SAFE_PREFIX.matcher(normalized).matches()) {
            throw new IllegalArgumentException("Invalid tablePrefix: " + tablePrefix);
        }
        this.prefix = normalized;
    }

    public String prefix() {
        return prefix;
    }

    public String jobConfigTable() {
        return prefix + "schedule_admin_job_config";
    }

    public String executionLogTable() {
        return prefix + "schedule_admin_execution_log";
    }

    public String alertChannelTable() {
        return prefix + "schedule_admin_alert_channel";
    }
}
