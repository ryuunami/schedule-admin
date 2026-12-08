package io.github.ryuunami.schedule.core.repository;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.util.Locale;

/**
 * 可选的数据库表结构幂等初始化器（默认关闭，可通过 schedule-admin.schema.auto-init=true 开启）。
 * 自动识别 MySQL / PostgreSQL / H2 并按需替换自定义表前缀。
 */
@Slf4j
public class SchemaInitializer {

    private final DataSource dataSource;
    private final TableNameResolver tables;

    public SchemaInitializer(DataSource dataSource, TableNameResolver tables) {
        this.dataSource = dataSource;
        this.tables = tables;
    }

    public void initialize() {
        String vendor = detectVendor();
        String location = "db/schedule-admin/" + vendor + ".sql";
        ClassPathResource resource = new ClassPathResource(location);
        if (!resource.exists()) {
            throw new IllegalStateException("Schema script not found on classpath: " + location);
        }

        try {
            String sql = resource.getContentAsString(StandardCharsets.UTF_8);
            if (!tables.prefix().isEmpty()) {
                sql = sql
                        .replace("schedule_admin_job_config", tables.jobConfigTable())
                        .replace("schedule_admin_execution_log", tables.executionLogTable())
                        .replace("schedule_admin_alert_channel", tables.alertChannelTable());
            }

            ResourceDatabasePopulator populator = new ResourceDatabasePopulator();
            populator.setContinueOnError(false);
            populator.setIgnoreFailedDrops(true);
            populator.addScript(new ByteArrayResource(sql.getBytes(StandardCharsets.UTF_8)));
            populator.execute(dataSource);
            log.info("Schedule Admin schema initialized successfully using script [{}]", location);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to initialize Schedule Admin schema (" + location + ")", e);
        }
    }

    private String detectVendor() {
        try (Connection conn = dataSource.getConnection()) {
            DatabaseMetaData meta = conn.getMetaData();
            String product = meta.getDatabaseProductName().toLowerCase(Locale.ROOT);
            if (product.contains("postgresql")) {
                return "postgresql";
            }
            if (product.contains("h2")) {
                return "h2";
            }
            if (product.contains("mysql") || product.contains("mariadb")) {
                return "mysql";
            }
            log.warn("Unrecognized database product [{}], defaulting schema script to mysql.sql", product);
            return "mysql";
        } catch (Exception e) {
            throw new IllegalStateException("Failed to detect database product name", e);
        }
    }
}
