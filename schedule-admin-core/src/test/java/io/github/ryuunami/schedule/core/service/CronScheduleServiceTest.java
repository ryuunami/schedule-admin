package io.github.ryuunami.schedule.core.service;

import io.github.ryuunami.schedule.core.model.CronPreviewResult;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CronScheduleServiceTest {

    private final CronScheduleService service = new CronScheduleService();

    @Test
    void shouldPreviewNextExecutionTimesForValidCron() {
        CronPreviewResult result = service.preview("0 */5 * * * *", "Asia/Shanghai", 5);
        assertThat(result.valid()).isTrue();
        assertThat(result.nextExecutionTimes()).hasSize(5);
        for (int i = 1; i < result.nextExecutionTimes().size(); i++) {
            assertThat(result.nextExecutionTimes().get(i)).isAfter(result.nextExecutionTimes().get(i - 1));
        }
    }

    @Test
    void shouldRejectInvalidCronExpression() {
        CronPreviewResult result = service.preview("invalid-cron", "Asia/Shanghai", 5);
        assertThat(result.valid()).isFalse();
        assertThat(result.nextExecutionTimes()).isEmpty();
        assertThat(result.errorMessage()).isNotBlank();
    }
}
