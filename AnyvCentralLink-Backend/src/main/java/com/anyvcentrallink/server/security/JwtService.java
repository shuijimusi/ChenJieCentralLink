package com.anyvcentrallink.server.security;

import org.springframework.beans.factory.annotation.Value;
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

    @Value("${app.jwt.secret:AnyvCentralLink-2026-Jwt-Secret-Key-Change-Me}")
    private String secret;

    public String create(String username) {
        long now = System.currentTimeMillis() / 1000;
        String payload = "{\"sub\":\"" + escape(username) + "\",\"iat\":" + now + ",\"exp\":" + (now + EXPIRE_SECONDS) + "}";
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
