package io.github.ryuunami.schedule.example;

import io.github.ryuunami.schedule.core.security.ScheduleAdminAuthService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.HttpURLConnection;
import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 端到端集成测试：在 Spring Boot 4 + 自定义 context-path(/demo) + 真实 db-scheduler 17.2.0 环境下，
 * 完整验证动态路径挂载、AK/SK 鉴权、蓝图自动扫描、动态 Cron 实例全生命周期、立即触发、日志采集与告警通道管理。
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "db-scheduler.polling-interval=200ms",
                "spring.datasource.url=jdbc:h2:mem:schedule_admin_it;DB_CLOSE_DELAY=-1;MODE=MySQL",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password="
        }
)
class ScheduleAdminIntegrationTest {

    @LocalServerPort
    private int port;

    private final JsonMapper jsonMapper = new JsonMapper();

    @Test
    void fullEndToEndWorkflowShouldSucceed() throws Exception {
        String baseUrl = "http://127.0.0.1:" + port + "/demo";
        RestClient client = RestClient.builder().baseUrl(baseUrl).build();

        // 1. 验证无尾斜杠入口自动 302 重定向到带尾斜杠地址
        RestClient noRedirectClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(new SimpleClientHttpRequestFactory() {
                    @Override
                    protected void prepareConnection(HttpURLConnection connection, String httpMethod) throws java.io.IOException {
                        super.prepareConnection(connection, httpMethod);
                        connection.setInstanceFollowRedirects(false);
                    }
                })
                .build();
        ResponseEntity<Void> redirectResp = noRedirectClient.get()
                .uri("/schedule-admin")
                .retrieve()
                .toBodilessEntity();
        assertThat(redirectResp.getStatusCode()).isEqualTo(HttpStatus.FOUND);
        assertThat(redirectResp.getHeaders().getLocation()).hasToString("/demo/schedule-admin/");

        // 2. 验证动态 runtime-config.js 包含真实 context-path，且内嵌前端首页可正常加载
        String runtimeConfig = client.get().uri("/schedule-admin/runtime-config.js").retrieve().body(String.class);
        assertThat(runtimeConfig)
                .contains("window.__SCHEDULE_ADMIN_CONFIG__")
                .contains("\"/demo/schedule-admin/api\"")
                .contains("\"authEnabled\":true");

        String indexHtml = client.get().uri("/schedule-admin/").retrieve().body(String.class);
        assertThat(indexHtml)
                .contains("./runtime-config.js")
                .contains("Schedule Admin");

        // 3. 验证未认证访问管理接口返回 401
        assertThatThrownBy(() -> client.get().uri("/schedule-admin/api/blueprints").retrieve().body(String.class))
                .isInstanceOf(HttpClientErrorException.Unauthorized.class);

        // 4. AK/SK 登录换取无状态 Token
        String loginBody = client.post()
                .uri("/schedule-admin/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("accessKey", "admin", "secretKey", "admin123456"))
                .retrieve()
                .body(String.class);
        String token = jsonMapper.readTree(loginBody).path("data").path("token").asString();
        assertThat(token).isNotBlank();

        // 5. 验证 Header HMAC 签名直调 API 获取自动扫描的蓝图任务列表
        String ts = String.valueOf(Instant.now().getEpochSecond());
        String sig = ScheduleAdminAuthService.signRequest("admin123456", "GET", "/schedule-admin/api/blueprints", ts);
        String blueprintsBody = client.get()
                .uri("/schedule-admin/api/blueprints")
                .header("X-Schedule-Access-Key", "admin")
                .header("X-Schedule-Timestamp", ts)
                .header("X-Schedule-Signature", sig)
                .retrieve()
                .body(String.class);
        JsonNode blueprints = jsonMapper.readTree(blueprintsBody).path("data");
        assertThat(blueprints.size()).isEqualTo(5);
        assertThat(blueprintsBody)
                .contains("order-sync-task")
                .contains("订单数据同步")
                .contains("long-running-demo-task");

        // 5.1 验证蓝图服务端筛选分页接口（使用专属请求头 X-Schedule-Token）
        String blueprintsPageBody = client.get()
                .uri("/schedule-admin/api/blueprints/page?type=DYNAMIC_RECURRING&keyword=order&page=1&size=10")
                .header("X-Schedule-Token", token)
                .retrieve()
                .body(String.class);
        JsonNode bpPageData = jsonMapper.readTree(blueprintsPageBody).path("data");
        assertThat(bpPageData.path("total").asLong()).isEqualTo(1L);
        assertThat(bpPageData.path("records").get(0).path("taskName").asString()).isEqualTo("order-sync-task");

        // 5.2 验证旧版 Authorization: Bearer 向后兼容
        String authMeBody = client.get()
                .uri("/schedule-admin/api/auth/me")
                .header("Authorization", "Bearer " + token)
                .retrieve()
                .body(String.class);
        assertThat(jsonMapper.readTree(authMeBody).path("data").path("accessKey").asString()).isEqualTo("admin");

        // 6. 验证 Cron 预览接口
        String previewBody = client.post()
                .uri("/schedule-admin/api/cron/preview")
                .header("X-Schedule-Token", token)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("cronExpression", "0 0 * * * *", "timeZone", "Asia/Shanghai", "count", 5))
                .retrieve()
                .body(String.class);
        assertThat(jsonMapper.readTree(previewBody).path("data").path("valid").asBoolean()).isTrue();
        assertThat(jsonMapper.readTree(previewBody).path("data").path("nextExecutionTimes").size()).isEqualTo(5);

        // 7. 动态创建实例并立即触发，等待执行完成并验证 SUCCESS 日志入库
        String createdBody = client.post()
                .uri("/schedule-admin/api/instances")
                .header("X-Schedule-Token", token)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "taskName", "order-sync-task",
                        "taskInstance", "tenant-a",
                        "displayName", "租户A订单同步",
                        "cronExpression", "0 0 0 1 1 *",
                        "timeZone", "Asia/Shanghai",
                        "taskParams", "{\"tenantId\":\"tenant-a\",\"batchSize\":200}",
                        "enabled", true
                ))
                .retrieve()
                .body(String.class);
        assertThat(jsonMapper.readTree(createdBody).path("data").path("status").asString()).isEqualTo("SCHEDULED");

        client.post()
                .uri("/schedule-admin/api/instances/order-sync-task/tenant-a/trigger")
                .header("X-Schedule-Token", token)
                .retrieve()
                .toBodilessEntity();

        JsonNode successLog = pollForLog(client, token, "order-sync-task", "tenant-a", "SUCCESS");
        assertThat(successLog).isNotNull();
        assertThat(successLog.path("triggerType").asString()).isEqualTo("MANUAL");

        // 8. 创建一个已停用的模拟失败任务实例，通过临时试跑验证 FAILED 日志与异常堆栈入库
        client.post()
                .uri("/schedule-admin/api/instances")
                .header("X-Schedule-Token", token)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "taskName", "report-generate-task",
                        "taskInstance", "daily-fail-demo",
                        "displayName", "失败演示报表",
                        "cronExpression", "0 0 1 * * *",
                        "taskParams", "{\"simulateFail\":true}",
                        "enabled", false
                ))
                .retrieve()
                .body(String.class);

        client.post()
                .uri("/schedule-admin/api/instances/report-generate-task/daily-fail-demo/trigger")
                .header("X-Schedule-Token", token)
                .retrieve()
                .toBodilessEntity();

        JsonNode failedLog = pollForLog(client, token, "report-generate-task", "daily-fail-demo", "FAILED");
        assertThat(failedLog).isNotNull();
        // 校验 64 位雪花 ID 以字符串序列化，防止浏览器 JS Number 精度丢失
        assertThat(failedLog.path("id").isString()).isTrue();
        String failedLogId = failedLog.path("id").asString();
        String logDetailBody = client.get()
                .uri("/schedule-admin/api/logs/" + failedLogId)
                .header("X-Schedule-Token", token)
                .retrieve()
                .body(String.class);
        assertThat(jsonMapper.readTree(logDetailBody).path("data").path("exceptionStacktrace").asString())
                .contains("模拟报表生成失败");

        // 9. 验证告警通道管理 CRUD 及 Secret 脱敏
        String chCreated = client.post()
                .uri("/schedule-admin/api/alert/channels")
                .header("X-Schedule-Token", token)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "channelName", "运维钉钉群",
                        "channelType", "DINGTALK",
                        "webhookUrl", "https://oapi.dingtalk.com/robot/send?access_token=demo",
                        "secret", "SEC-real-secret",
                        "enabled", true,
                        "defaultChannel", true,
                        "notifyOnFailure", true,
                        "notifyOnDead", true,
                        "notifyOnRecovery", true
                ))
                .retrieve()
                .body(String.class);
        JsonNode chNode = jsonMapper.readTree(chCreated).path("data");
        String channelId = chNode.path("channelId").asString();
        assertThat(chNode.path("secret").asString()).isEqualTo("******");

        client.delete()
                .uri("/schedule-admin/api/alert/channels/" + channelId)
                .header("X-Schedule-Token", token)
                .retrieve()
                .toBodilessEntity();

        // 10. 验证首页仪表盘统计接口
        String summaryBody = client.get()
                .uri("/schedule-admin/api/dashboard/summary")
                .header("X-Schedule-Token", token)
                .retrieve()
                .body(String.class);
        JsonNode summary = jsonMapper.readTree(summaryBody).path("data");
        assertThat(summary.path("totalBlueprints").asInt()).isEqualTo(5);
        assertThat(summary.path("todayTotalExecutions").asLong()).isGreaterThanOrEqualTo(2L);
        assertThat(summary.path("dailyTrends").size()).isEqualTo(7);
    }

    private JsonNode pollForLog(RestClient client, String token, String taskName, String instance, String expectedStatus)
            throws InterruptedException {
        long deadline = System.currentTimeMillis() + 8000;
        while (System.currentTimeMillis() < deadline) {
            String body = client.get()
                    .uri(uriBuilder -> uriBuilder.path("/schedule-admin/api/logs")
                            .queryParam("taskName", taskName)
                            .queryParam("taskInstance", instance)
                            .queryParam("status", expectedStatus)
                            .build())
                    .header("X-Schedule-Token", token)
                    .retrieve()
                    .body(String.class);
            JsonNode records = jsonMapper.readTree(body).path("data").path("records");
            if (records.isArray() && !records.isEmpty()) {
                return records.get(0);
            }
            Thread.sleep(150);
        }
        return null;
    }
}
