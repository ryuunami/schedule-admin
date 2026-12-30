package io.github.ryuunami.schedule.starter;

import com.github.kagkarlsson.scheduler.serializer.Jackson3Serializer;
import io.github.ryuunami.schedule.core.alert.AlertService;
import io.github.ryuunami.schedule.core.security.ScheduleAdminAuthFilter;
import io.github.ryuunami.schedule.core.security.ScheduleAdminAuthMode;
import io.github.ryuunami.schedule.core.security.ScheduleAdminAuthService;
import io.github.ryuunami.schedule.core.security.ScheduleAdminExternalAuthenticator;
import io.github.ryuunami.schedule.core.service.CronScheduleService;
import io.github.ryuunami.schedule.core.service.DashboardService;
import io.github.ryuunami.schedule.core.service.ExecutionLogService;
import io.github.ryuunami.schedule.core.service.JobManagementService;
import io.github.ryuunami.schedule.core.web.ScheduleAdminAlertController;
import io.github.ryuunami.schedule.core.web.ScheduleAdminAuthController;
import io.github.ryuunami.schedule.core.web.ScheduleAdminExceptionHandler;
import io.github.ryuunami.schedule.core.web.ScheduleAdminJobController;
import io.github.ryuunami.schedule.core.web.ScheduleAdminLogController;
import io.github.ryuunami.schedule.starter.web.ScheduleAdminResourceConfigurer;
import io.github.ryuunami.schedule.starter.web.ScheduleAdminUiController;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.web.servlet.DispatcherServlet;
import tools.jackson.databind.json.JsonMapper;

import java.security.SecureRandom;
import java.util.HexFormat;

/**
 * Web 管理接口、内嵌前端静态资源与多模式鉴权过滤器自动装配。
 */
@Slf4j
@AutoConfiguration(after = ScheduleAdminCoreAutoConfiguration.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass(DispatcherServlet.class)
@ConditionalOnBean(JobManagementService.class)
@ConditionalOnProperty(prefix = "schedule-admin.ui", name = "enabled", havingValue = "true", matchIfMissing = true)
public class ScheduleAdminWebAutoConfiguration {

    private static final String VERSION = resolveVersion();

    @Bean
    @ConditionalOnMissingBean
    public ScheduleAdminAuthService scheduleAdminAuthService(
            ScheduleAdminProperties properties,
            ObjectProvider<JsonMapper> jsonMapperProvider) {
        ScheduleAdminProperties.AuthProperties auth = properties.getAuth();
        ScheduleAdminAuthMode mode = auth.getMode() != null ? auth.getMode() : ScheduleAdminAuthMode.AK_SK;
        boolean effectiveAkSkEnabled = auth.isEnabled() && mode != ScheduleAdminAuthMode.EXTERNAL;
        String ak = auth.getAccessKey();
        String sk = auth.getSecretKey();

        if (effectiveAkSkEnabled && (ak == null || ak.isBlank() || sk == null || sk.isBlank())) {
            SecureRandom random = new SecureRandom();
            if (ak == null || ak.isBlank()) {
                ak = "sa_" + randomHex(random, 8);
            }
            if (sk == null || sk.isBlank()) {
                sk = randomHex(random, 16);
            }
            log.warn("""
                    
                    ======================================================================
                    Schedule Admin 未配置 schedule-admin.auth.access-key / secret-key，
                    已自动生成临时访问凭证（建议在生产环境中显式配置）：
                      AccessKey : {}
                      SecretKey : {}
                    ======================================================================
                    """, ak, sk);
        }

        return new ScheduleAdminAuthService(
                effectiveAkSkEnabled,
                ak,
                sk,
                auth.getTokenTtl(),
                auth.isAllowHeaderSignature(),
                jsonMapperProvider.getIfAvailable(Jackson3Serializer::getDefaultJsonMapper));
    }

    @Bean
    @ConditionalOnMissingBean
    public ScheduleAdminExternalAuthenticator scheduleAdminExternalAuthenticator() {
        return ScheduleAdminExternalAuthenticator.servletPrincipal();
    }

    @Bean
    @ConditionalOnMissingBean(name = "scheduleAdminAuthFilterRegistration")
    public FilterRegistrationBean<ScheduleAdminAuthFilter> scheduleAdminAuthFilterRegistration(
            ScheduleAdminAuthService authService,
            ScheduleAdminProperties properties,
            ObjectProvider<ScheduleAdminExternalAuthenticator> externalAuthenticatorProvider,
            ObjectProvider<JsonMapper> jsonMapperProvider) {
        String uiPath = ScheduleAdminUiController.normalizePath(properties.getUi().getPath());
        ScheduleAdminProperties.AuthProperties auth = properties.getAuth();
        ScheduleAdminAuthMode mode = auth.getMode() != null ? auth.getMode() : ScheduleAdminAuthMode.AK_SK;
        ScheduleAdminExternalAuthenticator externalAuthenticator = externalAuthenticatorProvider
                .getIfAvailable(ScheduleAdminExternalAuthenticator::servletPrincipal);
        ScheduleAdminAuthFilter filter = new ScheduleAdminAuthFilter(
                authService,
                uiPath,
                jsonMapperProvider.getIfAvailable(Jackson3Serializer::getDefaultJsonMapper),
                mode,
                externalAuthenticator);
        FilterRegistrationBean<ScheduleAdminAuthFilter> reg = new FilterRegistrationBean<>(filter);
        reg.setName("scheduleAdminAuthFilter");
        reg.addUrlPatterns(uiPath + "/api/*");
        reg.setOrder(auth.getFilterOrder());
        return reg;
    }

    @Bean
    @ConditionalOnMissingBean
    public ScheduleAdminExceptionHandler scheduleAdminExceptionHandler() {
        return new ScheduleAdminExceptionHandler();
    }

    @Bean
    @ConditionalOnMissingBean
    public ScheduleAdminAuthController scheduleAdminAuthController(
            ScheduleAdminAuthService authService,
            ScheduleAdminProperties properties) {
        return new ScheduleAdminAuthController(authService, properties.getUi().getTitle(), VERSION);
    }

    @Bean
    @ConditionalOnMissingBean
    public ScheduleAdminJobController scheduleAdminJobController(
            DashboardService dashboardService,
            JobManagementService jobManagementService,
            CronScheduleService cronScheduleService) {
        return new ScheduleAdminJobController(dashboardService, jobManagementService, cronScheduleService);
    }

    @Bean
    @ConditionalOnMissingBean
    public ScheduleAdminLogController scheduleAdminLogController(ExecutionLogService logService) {
        return new ScheduleAdminLogController(logService);
    }

    @Bean
    @ConditionalOnMissingBean
    public ScheduleAdminAlertController scheduleAdminAlertController(AlertService alertService) {
        return new ScheduleAdminAlertController(alertService);
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "schedule-admin.ui", name = "static-enabled", havingValue = "true", matchIfMissing = true)
    public ScheduleAdminUiController scheduleAdminUiController(
            ScheduleAdminAuthService authService,
            ScheduleAdminProperties properties,
            ObjectProvider<JsonMapper> jsonMapperProvider) {
        return new ScheduleAdminUiController(
                properties.getUi().getPath(),
                authService.isEnabled(),
                properties.getUi().getTitle(),
                VERSION,
                jsonMapperProvider.getIfAvailable(Jackson3Serializer::getDefaultJsonMapper));
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "schedule-admin.ui", name = "static-enabled", havingValue = "true", matchIfMissing = true)
    public ScheduleAdminResourceConfigurer scheduleAdminResourceConfigurer(ScheduleAdminProperties properties) {
        return new ScheduleAdminResourceConfigurer(properties.getUi().getPath());
    }

    private static String randomHex(SecureRandom random, int bytesLen) {
        byte[] buf = new byte[bytesLen];
        random.nextBytes(buf);
        return HexFormat.of().formatHex(buf);
    }

    private static String resolveVersion() {
        Package pkg = ScheduleAdminWebAutoConfiguration.class.getPackage();
        String v = (pkg != null) ? pkg.getImplementationVersion() : null;
        return (v != null && !v.isBlank()) ? v : "0.0.3";
    }
}
