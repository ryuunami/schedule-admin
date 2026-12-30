package io.github.ryuunami.schedule.example;

import io.github.ryuunami.schedule.core.security.ScheduleAdminExternalAuthenticator;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 集成测试：验证关闭独立静态前端（ui.static-enabled=false）+ 双轨混合鉴权（auth.mode=hybrid）
 * + 自定义外部鉴权 SPI 的端到端行为。
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "schedule-admin.ui.static-enabled=false",
                "schedule-admin.auth.mode=hybrid",
                "db-scheduler.polling-interval=500ms",
                "spring.datasource.url=jdbc:h2:mem:schedule_admin_api_only;DB_CLOSE_DELAY=-1;MODE=MySQL",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password="
        }
)
@Import(ScheduleAdminExternalAuthAndApiOnlyIntegrationTest.CustomExternalAuthConfig.class)
class ScheduleAdminExternalAuthAndApiOnlyIntegrationTest {

    @LocalServerPort
    private int port;

    private final JsonMapper jsonMapper = new JsonMapper();

    @TestConfiguration
    static class CustomExternalAuthConfig {
        @Bean
        ScheduleAdminExternalAuthenticator testHeaderAuthenticator() {
            return request -> Optional.ofNullable(request.getHeader("X-Host-User"))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty());
        }
    }

    @Test
    void staticUiShouldBeDisabledWhileApiSupportsHybridExternalSpiAndAkSkFallback() {
        String baseUrl = "http://127.0.0.1:" + port + "/demo";
        RestClient client = RestClient.builder().baseUrl(baseUrl).build();

        // 1. 独立静态 UI 入口与 runtime-config.js 均已关闭（返回 404）
        assertThatThrownBy(() -> client.get().uri("/schedule-admin").retrieve().toBodilessEntity())
                .isInstanceOf(HttpClientErrorException.NotFound.class);
        assertThatThrownBy(() -> client.get().uri("/schedule-admin/").retrieve().toBodilessEntity())
                .isInstanceOf(HttpClientErrorException.NotFound.class);
        assertThatThrownBy(() -> client.get().uri("/schedule-admin/runtime-config.js").retrieve().body(String.class))
                .isInstanceOf(HttpClientErrorException.NotFound.class);

        // 2. 无任何凭证访问管理 API 仍被拦截为 401
        assertThatThrownBy(() -> client.get().uri("/schedule-admin/api/blueprints").retrieve().body(String.class))
                .isInstanceOf(HttpClientErrorException.Unauthorized.class);

        // 3. 通过自定义外部鉴权 SPI 免登访问，且 /auth/me 与实例创建审计 updatedBy 均准确记录真实操作人
        String meBody = client.get()
                .uri("/schedule-admin/api/auth/me")
                .header("X-Host-User", "lisi")
                .retrieve()
                .body(String.class);
        assertThat(jsonMapper.readTree(meBody).path("data").path("accessKey").asString()).isEqualTo("lisi");

        String createdBody = client.post()
                .uri("/schedule-admin/api/instances")
                .header("X-Host-User", "lisi")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "taskName", "order-sync-task",
                        "taskInstance", "hybrid-audit-01",
                        "displayName", "双轨鉴权审计测试",
                        "cronExpression", "0 0 0 1 1 *",
                        "timeZone", "Asia/Shanghai",
                        "enabled", false
                ))
                .retrieve()
                .body(String.class);
        JsonNode createdData = jsonMapper.readTree(createdBody).path("data");
        assertThat(createdData.path("taskInstance").asString()).isEqualTo("hybrid-audit-01");
        assertThat(createdData.path("updatedBy").asString()).isEqualTo("lisi");

        // 4. HYBRID 模式下原有 AK/SK 登录与 X-Schedule-Token 调用仍然可用
        String loginBody = client.post()
                .uri("/schedule-admin/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("accessKey", "admin", "secretKey", "admin123456"))
                .retrieve()
                .body(String.class);
        String token = jsonMapper.readTree(loginBody).path("data").path("token").asString();
        assertThat(token).isNotBlank();

        String blueprintsBody = client.get()
                .uri("/schedule-admin/api/blueprints")
                .header("X-Schedule-Token", token)
                .retrieve()
                .body(String.class);
        assertThat(jsonMapper.readTree(blueprintsBody).path("data").size()).isEqualTo(5);
    }
}
