package io.github.ryuunami.schedule.core.security;

import com.github.kagkarlsson.scheduler.serializer.Jackson3Serializer;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 验证 ScheduleAdminAuthFilter 在 AK_SK、HYBRID、EXTERNAL 模式与自定义外部鉴权 SPI 下的行为。
 */
class ScheduleAdminAuthFilterTest {

    private JsonMapper jsonMapper;
    private ScheduleAdminAuthService enabledAuthService;
    private ScheduleAdminAuthService disabledAuthService;

    @BeforeEach
    void setUp() {
        jsonMapper = Jackson3Serializer.getDefaultJsonMapper();
        enabledAuthService = new ScheduleAdminAuthService(
                true, "admin", "secret-123", Duration.ofHours(1), true, jsonMapper);
        disabledAuthService = new ScheduleAdminAuthService(
                false, "", "", Duration.ofHours(1), true, jsonMapper);
    }

    @Test
    void akSkModeShouldIgnoreServletPrincipalAndRequireScheduleToken() throws Exception {
        ScheduleAdminAuthFilter filter = new ScheduleAdminAuthFilter(
                enabledAuthService, "/schedule-admin", jsonMapper, ScheduleAdminAuthMode.AK_SK, null);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/task/schedule-admin/api/instances");
        request.setContextPath("/task");
        request.setUserPrincipal(() -> "zhangsan");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean called = new AtomicBoolean(false);

        filter.doFilter(request, response, (req, res) -> called.set(true));

        assertThat(called).isFalse();
        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    void hybridModeShouldAcceptServletPrincipalAndIgnoreAnonymousUser() throws Exception {
        ScheduleAdminAuthFilter filter = new ScheduleAdminAuthFilter(
                enabledAuthService, "/schedule-admin", jsonMapper, ScheduleAdminAuthMode.HYBRID, null);

        // 合法 Servlet Principal 直接放行并记录真实操作人
        MockHttpServletRequest authReq = new MockHttpServletRequest("GET", "/task/schedule-admin/api/instances");
        authReq.setContextPath("/task");
        authReq.setUserPrincipal(() -> "zhangsan");
        MockHttpServletResponse authResp = new MockHttpServletResponse();
        AtomicBoolean called = new AtomicBoolean(false);

        filter.doFilter(authReq, authResp, (req, res) -> called.set(true));

        assertThat(called).isTrue();
        assertThat(authResp.getStatus()).isEqualTo(200);
        assertThat(authReq.getAttribute(ScheduleAdminAuthFilter.PRINCIPAL_ATTRIBUTE)).isEqualTo("zhangsan");

        // Spring Security 匿名主体 anonymousUser 不可绕过鉴权
        MockHttpServletRequest anonReq = new MockHttpServletRequest("GET", "/task/schedule-admin/api/instances");
        anonReq.setContextPath("/task");
        anonReq.setUserPrincipal(() -> "anonymousUser");
        MockHttpServletResponse anonResp = new MockHttpServletResponse();
        AtomicBoolean anonCalled = new AtomicBoolean(false);

        filter.doFilter(anonReq, anonResp, (req, res) -> anonCalled.set(true));

        assertThat(anonCalled).isFalse();
        assertThat(anonResp.getStatus()).isEqualTo(401);
    }

    @Test
    void hybridModeShouldSupportCustomSpiAndFallbackToScheduleToken() throws Exception {
        ScheduleAdminExternalAuthenticator headerSpi = req ->
                Optional.ofNullable(req.getHeader("X-Gateway-User")).filter(s -> !s.isBlank());
        ScheduleAdminAuthFilter filter = new ScheduleAdminAuthFilter(
                enabledAuthService, "/schedule-admin", jsonMapper, ScheduleAdminAuthMode.HYBRID, headerSpi);

        // 自定义 SPI 识别成功
        MockHttpServletRequest spiReq = new MockHttpServletRequest("POST", "/schedule-admin/api/instances");
        spiReq.addHeader("X-Gateway-User", "ops-lisi");
        MockHttpServletResponse spiResp = new MockHttpServletResponse();

        filter.doFilter(spiReq, spiResp, new MockFilterChain());

        assertThat(spiResp.getStatus()).isEqualTo(200);
        assertThat(spiReq.getAttribute(ScheduleAdminAuthFilter.PRINCIPAL_ATTRIBUTE)).isEqualTo("ops-lisi");

        // 未带外部头时回退至 X-Schedule-Token
        String token = enabledAuthService.login("admin", "secret-123").token();
        MockHttpServletRequest tokenReq = new MockHttpServletRequest("GET", "/schedule-admin/api/blueprints");
        tokenReq.addHeader(ScheduleAdminAuthFilter.TOKEN_HEADER, token);
        MockHttpServletResponse tokenResp = new MockHttpServletResponse();

        filter.doFilter(tokenReq, tokenResp, new MockFilterChain());

        assertThat(tokenResp.getStatus()).isEqualTo(200);
        assertThat(tokenReq.getAttribute(ScheduleAdminAuthFilter.PRINCIPAL_ATTRIBUTE)).isEqualTo("admin");
    }

    @Test
    void externalModeShouldNotRejectAndShouldPropagateExternalPrincipal() throws Exception {
        ScheduleAdminAuthFilter filter = new ScheduleAdminAuthFilter(
                enabledAuthService, "/schedule-admin", jsonMapper, ScheduleAdminAuthMode.EXTERNAL, null);

        MockHttpServletRequest withUser = new MockHttpServletRequest("PUT", "/schedule-admin/api/instances/a/b");
        withUser.setUserPrincipal(() -> "wangwu");
        MockHttpServletResponse withUserResp = new MockHttpServletResponse();
        AtomicBoolean withUserCalled = new AtomicBoolean(false);
        FilterChain chain1 = (req, res) -> withUserCalled.set(true);

        filter.doFilter(withUser, withUserResp, chain1);

        assertThat(withUserCalled).isTrue();
        assertThat(withUserResp.getStatus()).isEqualTo(200);
        assertThat(withUser.getAttribute(ScheduleAdminAuthFilter.PRINCIPAL_ATTRIBUTE)).isEqualTo("wangwu");

        MockHttpServletRequest noUser = new MockHttpServletRequest("GET", "/schedule-admin/api/instances");
        MockHttpServletResponse noUserResp = new MockHttpServletResponse();
        AtomicBoolean noUserCalled = new AtomicBoolean(false);

        filter.doFilter(noUser, noUserResp, (req, res) -> noUserCalled.set(true));

        assertThat(noUserCalled).isTrue();
        assertThat(noUserResp.getStatus()).isEqualTo(200);
        assertThat(noUser.getAttribute(ScheduleAdminAuthFilter.PRINCIPAL_ATTRIBUTE)).isEqualTo("anonymous");
    }

    @Test
    void disabledAkSkShouldStillResolveExternalPrincipalForAudit() throws Exception {
        ScheduleAdminAuthFilter filter = new ScheduleAdminAuthFilter(
                disabledAuthService, "/schedule-admin", jsonMapper, ScheduleAdminAuthMode.AK_SK, null);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/schedule-admin/api/instances");
        request.setUserPrincipal(() -> "audit-user");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(request.getAttribute(ScheduleAdminAuthFilter.PRINCIPAL_ATTRIBUTE)).isEqualTo("audit-user");
    }
}
