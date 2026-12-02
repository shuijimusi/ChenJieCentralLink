package com.anyvcentrallink.server.service;

import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

/**
 * ApiKey 生成与校验。
 * <p>
 * 格式：sw_ + 10 位，固定包含 2 个特殊字符、3 个字母、5 个数字，位置随机；
 * 例如 sw_%4a7K#2m9Q。
 */
@Service
public class ApiKeyService {

    private static final String PREFIX = "sw_";
    private static final String SPECIALS = "@#$%&*!?";
    private static final String LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz";
    private static final String DIGITS = "23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    public String generate() {
        StringBuilder body = new StringBuilder(10);
        for (int i = 0; i < 2; i++) {
            body.append(SPECIALS.charAt(RANDOM.nextInt(SPECIALS.length())));
        }
        for (int i = 0; i < 3; i++) {
            body.append(LETTERS.charAt(RANDOM.nextInt(LETTERS.length())));
        }
        for (int i = 0; i < 5; i++) {
            body.append(DIGITS.charAt(RANDOM.nextInt(DIGITS.length())));
        }
        char[] chars = body.toString().toCharArray();
        for (int i = chars.length - 1; i > 0; i--) {
            int j = RANDOM.nextInt(i + 1);
            char temp = chars[i];
            chars[i] = chars[j];
            chars[j] = temp;
        }
        return PREFIX + new String(chars);
    }

    public boolean matches(String expected, String provided) {
        if (expected == null || expected.isBlank() || provided == null || provided.isBlank()) {
            return false;
        }
        return MessageDigest.isEqual(expected.trim().getBytes(StandardCharsets.UTF_8),
                provided.trim().getBytes(StandardCharsets.UTF_8));
    }
}
