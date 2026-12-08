package io.github.ryuunami.schedule.starter;

import com.github.kagkarlsson.scheduler.boot.autoconfigure.DbSchedulerAutoConfiguration;
import io.github.ryuunami.schedule.core.repository.SchemaInitializer;
import io.github.ryuunami.schedule.core.repository.TableNameResolver;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.context.annotation.Bean;

import javax.sql.DataSource;

/**
 * 数据库表名解析与可选表结构自动初始化配置。
 * 保证在 {@link DbSchedulerAutoConfiguration} 启动前完成建表。
 */
@AutoConfiguration(
        after = DataSourceAutoConfiguration.class,
        before = DbSchedulerAutoConfiguration.class
)
@EnableConfigurationProperties(ScheduleAdminProperties.class)
@ConditionalOnBean(DataSource.class)
@ConditionalOnProperty(prefix = "schedule-admin", name = "enabled", havingValue = "true", matchIfMissing = true)
public class ScheduleAdminSchemaAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public TableNameResolver scheduleAdminTableNameResolver(ScheduleAdminProperties properties) {
        return new TableNameResolver(properties.getSchema().getTablePrefix());
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "schedule-admin.schema", name = "auto-init", havingValue = "true")
    public SchemaInitializer scheduleAdminSchemaInitializer(DataSource dataSource, TableNameResolver tables) {
        SchemaInitializer initializer = new SchemaInitializer(dataSource, tables);
        initializer.initialize();
        return initializer;
    }
}
