package io.github.ryuunami.schedule.core.security;

/**
 * Schedule Admin 管理 API 的鉴权模式。
 */
public enum ScheduleAdminAuthMode {

    /**
     * 内置 AK/SK 鉴权（默认）：仅校验 X-Schedule-Token、内置 Bearer Token 或 AK/SK 请求头签名。
     */
    AK_SK,

    /**
     * 双轨混合鉴权：优先识别通过 {@link ScheduleAdminExternalAuthenticator}（或标准 Servlet Principal）
     * 认证的宿主用户并直接放行；未识别到外部身份时自动回退至内置 AK/SK 鉴权。
     * 适用于同时保留独立运维页面与统一后台免登集成的场景。
     */
    HYBRID,

    /**
     * 外部委托鉴权：完全交由宿主安全框架（如 Spring Security OAuth2、Sa-Token、API 网关）拦截未认证请求；
     * 内置过滤器不再返回 401，仅通过 {@link ScheduleAdminExternalAuthenticator} 解析真实操作人用于变更审计。
     */
    EXTERNAL
}
