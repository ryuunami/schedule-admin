package io.github.ryuunami.schedule.core.security;

import jakarta.servlet.http.HttpServletRequest;

import java.security.Principal;
import java.util.Optional;

/**
 * 外部鉴权扩展点（SPI）：用于从宿主应用请求中识别已通过外部认证的用户身份。
 * <p>
 * 宿主应用可按需注册自定义实现为 Spring Bean（如读取 Spring Security JWT 声明、Sa-Token 会话或网关透传请求头）。
 * 返回非空白用户名即表示外部鉴权已通过，该用户名将写入 {@link ScheduleAdminAuthFilter#PRINCIPAL_ATTRIBUTE}
 * 并记录到任务变更审计字段（{@code updated_by}）。
 */
@FunctionalInterface
public interface ScheduleAdminExternalAuthenticator {

    /**
     * 识别当前请求的外部已认证用户标识。
     *
     * @param request 当前 HTTP 请求
     * @return 已认证用户标识（非空白字符串）；未通过外部认证时返回 {@link Optional#empty()}
     */
    Optional<String> authenticate(HttpServletRequest request);

    /**
     * 默认实现：基于标准 Servlet {@link HttpServletRequest#getUserPrincipal()}，
     * 零依赖兼容 Spring Security（含 OAuth2 Resource Server JWT）及标准容器安全上下文。
     */
    static ScheduleAdminExternalAuthenticator servletPrincipal() {
        return request -> {
            if (request == null) {
                return Optional.empty();
            }
            Principal principal = request.getUserPrincipal();
            if (principal == null) {
                return Optional.empty();
            }
            String name = principal.getName();
            if (name == null || name.isBlank() || "anonymousUser".equals(name)) {
                return Optional.empty();
            }
            return Optional.of(name.trim());
        };
    }
}
