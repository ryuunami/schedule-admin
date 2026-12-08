package io.github.ryuunami.schedule.starter.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 内嵌前端入口与动态运行时配置脚本控制器：
 * - 访问 /{ctx}/schedule-admin 自动重定向到 /{ctx}/schedule-admin/ 以保障相对路径资源解析
 * - 访问 /{ctx}/schedule-admin/runtime-config.js 动态下发真实 apiBaseUrl（兼容任意 context-path 与 Nginx 反向代理）
 */
@RestController
public class ScheduleAdminUiController {

    private static final String INDEX_RESOURCE = "META-INF/resources/schedule-admin/index.html";

    private final String normalizedUiPath;
    private final boolean authEnabled;
    private final String title;
    private final String version;
    private final JsonMapper jsonMapper;

    public ScheduleAdminUiController(String uiPath,
                                     boolean authEnabled,
                                     String title,
                                     String version,
                                     JsonMapper jsonMapper) {
        this.normalizedUiPath = normalizePath(uiPath);
        this.authEnabled = authEnabled;
        this.title = title;
        this.version = version;
        this.jsonMapper = jsonMapper;
    }

    @GetMapping("${schedule-admin.ui.path:/schedule-admin}")
    public ResponseEntity<Void> redirectToTrailingSlash(HttpServletRequest request) {
        String target = resolveExternalBasePath(request) + "/";
        return ResponseEntity.status(HttpStatus.FOUND)
                .header(HttpHeaders.LOCATION, target)
                .build();
    }

    @GetMapping(
            path = {
                    "${schedule-admin.ui.path:/schedule-admin}/",
                    "${schedule-admin.ui.path:/schedule-admin}/index.html"
            },
            produces = MediaType.TEXT_HTML_VALUE
    )
    public ResponseEntity<String> indexHtml() throws IOException {
        ClassPathResource resource = new ClassPathResource(INDEX_RESOURCE);
        if (!resource.exists()) {
            String fallback = """
                    <!doctype html>
                    <html lang="zh">
                    <head><meta charset="UTF-8"><title>%s</title></head>
                    <body style="font-family:sans-serif;padding:40px;color:#333;">
                      <h2>%s 后端服务已就绪</h2>
                      <p>当前 Starter JAR 尚未打包内嵌前端静态资源。请执行 <code>./gradlew :schedule-admin-starter:jar -PbuildFrontend=true</code> 构建内嵌前端，或在开发模式启动 <code>schedule-admin-frontend</code> 进行联调。</p>
                    </body>
                    </html>
                    """.formatted(title, title);
            return ResponseEntity.ok()
                    .cacheControl(CacheControl.noStore())
                    .contentType(MediaType.TEXT_HTML)
                    .body(fallback);
        }
        String html = resource.getContentAsString(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noCache())
                .contentType(MediaType.TEXT_HTML)
                .body(html);
    }

    @GetMapping(
            path = "${schedule-admin.ui.path:/schedule-admin}/runtime-config.js",
            produces = "application/javascript;charset=UTF-8"
    )
    public ResponseEntity<String> runtimeConfigJs(HttpServletRequest request) {
        String externalBasePath = resolveExternalBasePath(request);
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("uiBasePath", externalBasePath);
        config.put("apiBaseUrl", externalBasePath + "/api");
        config.put("authEnabled", authEnabled);
        config.put("title", title);
        config.put("version", version);

        String script = "window.__SCHEDULE_ADMIN_CONFIG__ = " + jsonMapper.writeValueAsString(config) + ";\n";
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(script);
    }

    private String resolveExternalBasePath(HttpServletRequest request) {
        String forwardedPrefix = request.getHeader("X-Forwarded-Prefix");
        String prefix = "";
        if (forwardedPrefix != null && !forwardedPrefix.isBlank()) {
            prefix = trimTrailingSlash(forwardedPrefix.split(",")[0].trim());
        }
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isBlank() && !"/".equals(contextPath)) {
            prefix = prefix + trimTrailingSlash(contextPath);
        }
        return prefix + normalizedUiPath;
    }

    public static String normalizePath(String path) {
        if (path == null || path.isBlank()) {
            return "/schedule-admin";
        }
        String p = path.trim();
        if (!p.startsWith("/")) {
            p = "/" + p;
        }
        return trimTrailingSlash(p);
    }

    private static String trimTrailingSlash(String path) {
        String p = path;
        while (p.endsWith("/") && p.length() > 1) {
            p = p.substring(0, p.length() - 1);
        }
        return "/".equals(p) ? "" : p;
    }
}
