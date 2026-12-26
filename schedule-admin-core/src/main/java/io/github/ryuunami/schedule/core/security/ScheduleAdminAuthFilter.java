package io.github.ryuunami.schedule.core.security;

import io.github.ryuunami.schedule.core.model.ApiResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * 轻量独立鉴权过滤器：仅拦截 Schedule Admin 自身管理 API，不强依赖 Spring Security，不干扰宿主业务接口。
 */
public class ScheduleAdminAuthFilter extends OncePerRequestFilter {

    public static final String PRINCIPAL_ATTRIBUTE = "SCHEDULE_ADMIN_PRINCIPAL";
    public static final String TOKEN_HEADER = "X-Schedule-Token";

    private final ScheduleAdminAuthService authService;
    private final String apiPrefix;
    private final JsonMapper jsonMapper;

    public ScheduleAdminAuthFilter(ScheduleAdminAuthService authService, String uiBasePath, JsonMapper jsonMapper) {
        this.authService = authService;
        String normalized = normalizePath(uiBasePath);
        this.apiPrefix = normalized + "/api";
        this.jsonMapper = jsonMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String pathWithinApp = resolvePathWithinApplication(request);
        if (!pathWithinApp.startsWith(apiPrefix + "/") && !pathWithinApp.equals(apiPrefix)) {
            filterChain.doFilter(request, response);
            return;
        }

        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }

        // 放行公共配置与登录接口
        if (pathWithinApp.startsWith(apiPrefix + "/public/") || pathWithinApp.equals(apiPrefix + "/auth/login")) {
            filterChain.doFilter(request, response);
            return;
        }

        if (!authService.isEnabled()) {
            request.setAttribute(PRINCIPAL_ATTRIBUTE, "anonymous");
            filterChain.doFilter(request, response);
            return;
        }

        Optional<String> principal = authenticate(request, pathWithinApp);
        if (principal.isPresent()) {
            request.setAttribute(PRINCIPAL_ATTRIBUTE, principal.get());
            filterChain.doFilter(request, response);
            return;
        }

        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        ApiResponse<Void> body = ApiResponse.error(401, "未认证或凭证已失效，请重新登录");
        response.getWriter().write(jsonMapper.writeValueAsString(body));
    }

    private Optional<String> authenticate(HttpServletRequest request, String pathWithinApp) {
        // 优先读取专属请求头 X-Schedule-Token，避免与宿主 Spring Security OAuth2 或网关的 Authorization: Bearer 冲突
        String scheduleToken = request.getHeader(TOKEN_HEADER);
        if (scheduleToken != null && !scheduleToken.isBlank()) {
            Optional<String> verified = authService.verifyBearerToken(scheduleToken.trim());
            if (verified.isPresent()) {
                return verified;
            }
        }

        // 向后兼容旧版 Authorization: Bearer <token> 调用方式
        String authHeader = request.getHeader("Authorization");
        if (authHeader != null && authHeader.regionMatches(true, 0, "Bearer ", 0, 7)) {
            String token = authHeader.substring(7).trim();
            Optional<String> verified = authService.verifyBearerToken(token);
            if (verified.isPresent()) {
                return verified;
            }
        }

        String ak = request.getHeader("X-Schedule-Access-Key");
        String ts = request.getHeader("X-Schedule-Timestamp");
        String sig = request.getHeader("X-Schedule-Signature");
        if (ak != null && ts != null && sig != null) {
            return authService.verifyHeaderSignature(ak, ts, sig, request.getMethod(), pathWithinApp);
        }
        return Optional.empty();
    }

    private String resolvePathWithinApplication(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String ctx = request.getContextPath();
        if (ctx != null && !ctx.isEmpty() && uri.startsWith(ctx)) {
            return uri.substring(ctx.length());
        }
        return uri;
    }

    private static String normalizePath(String path) {
        if (path == null || path.isBlank()) {
            return "/schedule-admin";
        }
        String p = path.trim();
        if (!p.startsWith("/")) {
            p = "/" + p;
        }
        while (p.endsWith("/") && p.length() > 1) {
            p = p.substring(0, p.length() - 1);
        }
        return p;
    }
}
