package io.github.ryuunami.schedule.core.web;

import io.github.ryuunami.schedule.core.model.ApiResponse;
import io.github.ryuunami.schedule.core.security.ScheduleAdminAuthFilter;
import io.github.ryuunami.schedule.core.security.ScheduleAdminAuthService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 公共配置与 AK/SK 登录鉴权控制器。
 */
@RestController
@RequestMapping("${schedule-admin.ui.path:/schedule-admin}/api")
public class ScheduleAdminAuthController {

    private final ScheduleAdminAuthService authService;
    private final String title;
    private final String version;

    public ScheduleAdminAuthController(ScheduleAdminAuthService authService, String title, String version) {
        this.authService = authService;
        this.title = title;
        this.version = version;
    }

    @GetMapping("/public/config")
    public ApiResponse<PublicConfigResponse> publicConfig() {
        return ApiResponse.ok(new PublicConfigResponse(authService.isEnabled(), title, version));
    }

    @PostMapping("/auth/login")
    public ApiResponse<ScheduleAdminAuthService.LoginResult> login(@RequestBody LoginRequest request) {
        String ak = request != null ? request.accessKey() : null;
        String sk = request != null ? request.secretKey() : null;
        return ApiResponse.ok(authService.login(ak, sk));
    }

    @GetMapping("/auth/me")
    public ApiResponse<CurrentUserResponse> currentUser(HttpServletRequest request) {
        Object principal = request.getAttribute(ScheduleAdminAuthFilter.PRINCIPAL_ATTRIBUTE);
        String accessKey = principal != null ? principal.toString() : "anonymous";
        return ApiResponse.ok(new CurrentUserResponse(accessKey, authService.isEnabled()));
    }

    public record LoginRequest(String accessKey, String secretKey) {
    }

    public record PublicConfigResponse(boolean authEnabled, String title, String version) {
    }

    public record CurrentUserResponse(String accessKey, boolean authEnabled) {
    }
}
