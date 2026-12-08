package io.github.ryuunami.schedule.core.security;

import io.github.ryuunami.schedule.core.model.ScheduleAdminException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 基于 AccessKey / SecretKey 的无状态鉴权服务：
 * 1. 登录签发 HMAC-SHA256 紧凑 Token（集群多节点无需共享 Session/Redis）
 * 2. 支持外部脚本通过 X-Schedule-Access-Key / X-Schedule-Timestamp / X-Schedule-Signature 请求头直调 API
 */
public class ScheduleAdminAuthService {

    private static final long MAX_CLOCK_SKEW_SECONDS = 300L;

    private final boolean enabled;
    private final String accessKey;
    private final String secretKey;
    private final Duration tokenTtl;
    private final boolean allowHeaderSignature;
    private final JsonMapper jsonMapper;

    public ScheduleAdminAuthService(boolean enabled,
                                    String accessKey,
                                    String secretKey,
                                    Duration tokenTtl,
                                    boolean allowHeaderSignature,
                                    JsonMapper jsonMapper) {
        this.enabled = enabled;
        this.accessKey = accessKey == null ? "" : accessKey;
        this.secretKey = secretKey == null ? "" : secretKey;
        this.tokenTtl = (tokenTtl == null || tokenTtl.isNegative() || tokenTtl.isZero())
                ? Duration.ofHours(12)
                : tokenTtl;
        this.allowHeaderSignature = allowHeaderSignature;
        this.jsonMapper = jsonMapper;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean isAllowHeaderSignature() {
        return allowHeaderSignature;
    }

    public LoginResult login(String inputAk, String inputSk) {
        if (!enabled) {
            return new LoginResult("anonymous", "", Instant.now().plus(tokenTtl));
        }
        if (inputAk == null || inputSk == null
                || !constantTimeEquals(accessKey, inputAk.trim())
                || !constantTimeEquals(secretKey, inputSk.trim())) {
            throw ScheduleAdminException.unauthorized("AccessKey 或 SecretKey 错误");
        }
        Instant now = Instant.now();
        Instant expiresAt = now.plus(tokenTtl);
        String token = issueToken(accessKey, now.getEpochSecond(), expiresAt.getEpochSecond());
        return new LoginResult(accessKey, token, expiresAt);
    }

    public Optional<String> verifyBearerToken(String token) {
        if (!enabled) {
            return Optional.of("anonymous");
        }
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        int dot = token.indexOf('.');
        if (dot <= 0 || dot >= token.length() - 1) {
            return Optional.empty();
        }
        String payloadB64 = token.substring(0, dot);
        String signatureB64 = token.substring(dot + 1);
        String expectedSig = hmacBase64Url(secretKey, payloadB64);
        if (!constantTimeEquals(expectedSig, signatureB64)) {
            return Optional.empty();
        }
        try {
            byte[] payloadBytes = Base64.getUrlDecoder().decode(payloadB64);
            JsonNode node = jsonMapper.readTree(payloadBytes);
            String ak = node.path("ak").asString("");
            long exp = node.path("exp").asLong(0L);
            if (!constantTimeEquals(accessKey, ak)) {
                return Optional.empty();
            }
            if (Instant.now().getEpochSecond() > exp) {
                return Optional.empty();
            }
            return Optional.of(ak);
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    public Optional<String> verifyHeaderSignature(String reqAk, String timestampHeader, String signatureHeader,
                                                  String httpMethod, String requestPath) {
        if (!enabled) {
            return Optional.of("anonymous");
        }
        if (!allowHeaderSignature) {
            return Optional.empty();
        }
        if (reqAk == null || timestampHeader == null || signatureHeader == null) {
            return Optional.empty();
        }
        if (!constantTimeEquals(accessKey, reqAk.trim())) {
            return Optional.empty();
        }
        long ts;
        try {
            ts = Long.parseLong(timestampHeader.trim());
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
        // 支持秒级或毫秒级时间戳
        long tsSeconds = ts > 1_000_000_000_000L ? ts / 1000L : ts;
        long nowSeconds = Instant.now().getEpochSecond();
        if (Math.abs(nowSeconds - tsSeconds) > MAX_CLOCK_SKEW_SECONDS) {
            return Optional.empty();
        }
        String canonical = httpMethod.toUpperCase() + "\n" + requestPath + "\n" + timestampHeader.trim();
        String expectedHex = hmacHex(secretKey, canonical);
        if (!constantTimeEquals(expectedHex, signatureHeader.trim().toLowerCase())) {
            return Optional.empty();
        }
        return Optional.of(accessKey);
    }

    public static String signRequest(String secretKey, String httpMethod, String requestPath, String timestamp) {
        String canonical = httpMethod.toUpperCase() + "\n" + requestPath + "\n" + timestamp;
        return hmacHex(secretKey, canonical);
    }

    private String issueToken(String ak, long iat, long exp) {
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("ak", ak);
        claims.put("iat", iat);
        claims.put("exp", exp);
        String json = jsonMapper.writeValueAsString(claims);
        String payloadB64 = Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
        String signatureB64 = hmacBase64Url(secretKey, payloadB64);
        return payloadB64 + "." + signatureB64;
    }

    private static String hmacBase64Url(String secret, String data) {
        byte[] raw = hmacBytes(secret, data);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
    }

    private static String hmacHex(String secret, String data) {
        return HexFormat.of().formatHex(hmacBytes(secret, data));
    }

    private static byte[] hmacBytes(String secret, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("HMAC-SHA256 calculation failed", e);
        }
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    public record LoginResult(String accessKey, String token, Instant expiresAt) {
    }
}
