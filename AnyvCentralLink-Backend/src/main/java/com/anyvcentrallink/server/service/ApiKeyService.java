package com.anyvcentrallink.server.service;

import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

/**
 * ApiKey 生成与校验。
 * <p>
 * 格式：sw_ + 12 位 URL 安全字符（大写/小写字母 + 数字）。
 * 之前混入 @#$%&amp;*!? 会让 ApiKey 放进查询参数时被 &amp; 截断，这里去掉特殊字符。
 */
@Service
public class ApiKeyService {

    private static final String PREFIX = "sw_";
    private static final String LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz";
    private static final String DIGITS = "23456789";
    private static final String URL_SAFE = LETTERS + DIGITS;
    private static final SecureRandom RANDOM = new SecureRandom();

    public String generate() {
        StringBuilder body = new StringBuilder(12);
        for (int i = 0; i < 12; i++) {
            body.append(URL_SAFE.charAt(RANDOM.nextInt(URL_SAFE.length())));
        }
        return PREFIX + body;
    }

    public boolean matches(String expected, String provided) {
        if (expected == null || expected.isBlank() || provided == null || provided.isBlank()) {
            return false;
        }
        return MessageDigest.isEqual(expected.trim().getBytes(StandardCharsets.UTF_8),
                provided.trim().getBytes(StandardCharsets.UTF_8));
    }
}
