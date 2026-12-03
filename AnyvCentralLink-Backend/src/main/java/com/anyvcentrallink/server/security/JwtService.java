package com.anyvcentrallink.server.security;

import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;

/**
 * 轻量 JWT（HS256）签发与校验，对齐若依 JwtTokenService 的用途，不引入额外依赖。
 */
@Component
public class JwtService {

    private static final String HEADER = base64Url("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
    private static final long EXPIRE_SECONDS = 7L * 24 * 3600;

    /**
     * spec110：签名密钥不再硬编码。
     * 优先取系统属性 app.jwt.secret 或环境变量 APP_JWT_SECRET；都没有时随机生成一份，
     * 并持久化到 {@code data/jwt-secret.key}（重启后旧登录态依然有效，也不会进版本库）。
     */
    private volatile String secret;

    @jakarta.annotation.PostConstruct
    void initSecret() {
        this.secret = resolveSecret();
    }

    private String resolveSecret() {
        String configured = System.getProperty("app.jwt.secret");
        if (configured == null || configured.isBlank()) {
            configured = System.getenv("APP_JWT_SECRET");
        }
        if (configured != null && !configured.isBlank()) {
            return configured.trim();
        }
        try {
            java.nio.file.Path dir = java.nio.file.Paths.get(System.getProperty("user.dir"), "data");
            java.nio.file.Path file = dir.resolve("jwt-secret.key");
            if (java.nio.file.Files.exists(file)) {
                String value = java.nio.file.Files.readString(file, StandardCharsets.UTF_8).trim();
                if (!value.isBlank()) {
                    return value;
                }
            }
            java.nio.file.Files.createDirectories(dir);
            byte[] random = new byte[48];
            java.security.SecureRandom.getInstanceStrong().nextBytes(random);
            String generated = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
            java.nio.file.Files.writeString(file, generated, StandardCharsets.UTF_8);
            return generated;
        } catch (Exception ex) {
            // 落盘失败时退回进程级随机密钥（重启后需要重新登录）
            return java.util.UUID.randomUUID().toString() + java.util.UUID.randomUUID();
        }
    }

    public String create(String username) {
        return create(username, EXPIRE_SECONDS);
    }

    /**
     * spec110/S462：运行时身份（ApiKey 换取）用更短的有效期，
     * 避免外部集成长期持有一份平台会话令牌。
     */
    public String create(String username, long expireSeconds) {
        long now = System.currentTimeMillis() / 1000;
        String payload = "{\"sub\":\"" + escape(username) + "\",\"iat\":" + now + ",\"exp\":" + (now + expireSeconds) + "}";
        String body = HEADER + "." + base64Url(payload.getBytes(StandardCharsets.UTF_8));
        return body + "." + sign(body);
    }

    /** 校验签名与有效期，成功返回用户名。 */
    public Optional<String> parse(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            return Optional.empty();
        }
        String body = parts[0] + "." + parts[1];
        if (!sign(body).equals(parts[2])) {
            return Optional.empty();
        }
        String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
        Long exp = readLong(payload, "exp");
        if (exp != null && exp < System.currentTimeMillis() / 1000) {
            return Optional.empty();
        }
        String sub = readString(payload, "sub");
        return Optional.ofNullable(sub);
    }

    private String sign(String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return base64Url(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("JWT 签名失败", ex);
        }
    }

    private static String base64Url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static String readString(String json, String key) {
        String marker = "\"" + key + "\":\"";
        int start = json.indexOf(marker);
        if (start < 0) {
            return null;
        }
        int from = start + marker.length();
        int end = json.indexOf('"', from);
        return end < 0 ? null : json.substring(from, end);
    }

    private static Long readLong(String json, String key) {
        String marker = "\"" + key + "\":";
        int start = json.indexOf(marker);
        if (start < 0) {
            return null;
        }
        int from = start + marker.length();
        int end = from;
        while (end < json.length() && Character.isDigit(json.charAt(end))) {
            end++;
        }
        try {
            return Long.parseLong(json.substring(from, end));
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
