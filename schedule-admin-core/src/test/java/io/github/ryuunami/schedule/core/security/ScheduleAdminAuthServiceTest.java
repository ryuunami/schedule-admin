package io.github.ryuunami.schedule.core.security;

import io.github.ryuunami.schedule.core.model.ScheduleAdminException;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ScheduleAdminAuthServiceTest {

    private final ScheduleAdminAuthService authService = new ScheduleAdminAuthService(
            true, "demo-ak", "demo-sk-secret", Duration.ofHours(1), true, new JsonMapper());

    @Test
    void shouldIssueAndVerifyStatelessToken() {
        ScheduleAdminAuthService.LoginResult login = authService.login("demo-ak", "demo-sk-secret");
        assertThat(login.token()).contains(".");
        assertThat(authService.verifyBearerToken(login.token())).contains("demo-ak");
        assertThat(authService.verifyBearerToken(login.token() + "tampered")).isEmpty();
    }

    @Test
    void shouldRejectWrongCredentials() {
        assertThatThrownBy(() -> authService.login("demo-ak", "wrong-secret"))
                .isInstanceOf(ScheduleAdminException.class)
                .hasMessageContaining("AccessKey");
    }

    @Test
    void shouldVerifyHeaderHmacSignatureAndRejectExpiredTimestamp() {
        String nowTs = String.valueOf(Instant.now().getEpochSecond());
        String sig = ScheduleAdminAuthService.signRequest("demo-sk-secret", "GET", "/schedule-admin/api/blueprints", nowTs);

        assertThat(authService.verifyHeaderSignature("demo-ak", nowTs, sig, "GET", "/schedule-admin/api/blueprints"))
                .contains("demo-ak");

        String expiredTs = String.valueOf(Instant.now().minusSeconds(600).getEpochSecond());
        String expiredSig = ScheduleAdminAuthService.signRequest("demo-sk-secret", "GET", "/schedule-admin/api/blueprints", expiredTs);
        assertThat(authService.verifyHeaderSignature("demo-ak", expiredTs, expiredSig, "GET", "/schedule-admin/api/blueprints"))
                .isEmpty();
    }
}
