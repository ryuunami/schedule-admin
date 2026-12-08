package io.github.ryuunami.schedule.core.repository;

import io.github.ryuunami.schedule.core.model.ExecutionLog;
import io.github.ryuunami.schedule.core.model.ExecutionStatus;
import io.github.ryuunami.schedule.core.model.JobConfig;
import io.github.ryuunami.schedule.core.model.LogQuery;
import io.github.ryuunami.schedule.core.model.PageResult;
import io.github.ryuunami.schedule.core.model.TriggerType;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;

class JdbcRepositoriesTest {

    @Test
    void shouldInitializeSchemaAndPerformCrudAndLogCleanup() {
        DriverManagerDataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:repo_test;DB_CLOSE_DELAY=-1;MODE=MySQL", "sa", "");
        TableNameResolver tables = new TableNameResolver("t_");
        new SchemaInitializer(ds, tables).initialize();

        JobConfigRepository jobRepo = new JobConfigRepository(ds, tables);
        jobRepo.insert(JobConfig.builder()
                .taskName("sync-task")
                .taskInstance("inst-1")
                .displayName("测试同步")
                .cronExpression("0 */5 * * * *")
                .timeZone("Asia/Shanghai")
                .taskParams("{\"k\":1}")
                .enabled(true)
                .build());
        assertThat(jobRepo.findById("sync-task", "inst-1")).isPresent();
        jobRepo.updateEnabled("sync-task", "inst-1", false, "tester");
        assertThat(jobRepo.findById("sync-task", "inst-1").orElseThrow().isEnabled()).isFalse();

        ExecutionLogRepository logRepo = new ExecutionLogRepository(ds, tables, new SnowflakeIdGenerator(1));
        Instant oldTime = Instant.now().minus(40, ChronoUnit.DAYS);
        Instant now = Instant.now();
        logRepo.insert(ExecutionLog.builder()
                .taskName("sync-task").taskInstance("inst-1").triggerType(TriggerType.SCHEDULED)
                .executionTime(oldTime).startTime(oldTime).endTime(oldTime).durationMs(50)
                .status(ExecutionStatus.SUCCESS).createdTime(oldTime).build());
        long recentId = logRepo.insert(ExecutionLog.builder()
                .taskName("sync-task").taskInstance("inst-1").triggerType(TriggerType.MANUAL)
                .executionTime(now).startTime(now).endTime(now).durationMs(120)
                .status(ExecutionStatus.FAILED).exceptionMessage("boom").exceptionStacktrace("trace-detail")
                .createdTime(now).build());

        PageResult<ExecutionLog> page = logRepo.queryPage(LogQuery.builder().taskName("sync-task").page(1).size(10).build());
        assertThat(page.total()).isEqualTo(2);
        assertThat(logRepo.findById(recentId).orElseThrow().getExceptionStacktrace()).isEqualTo("trace-detail");

        int deleted = logRepo.deleteOlderThanInBatches(Instant.now().minus(30, ChronoUnit.DAYS), 10);
        assertThat(deleted).isEqualTo(1);
        assertThat(logRepo.queryPage(LogQuery.builder().page(1).size(10).build()).total()).isEqualTo(1);
    }
}
