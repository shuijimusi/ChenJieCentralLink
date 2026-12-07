package com.anyvcentrallink.server.common;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** 稳定的记录主键：同一自然键永远得到同一个 id，便于同步时对比增删改。 */
public final class HashIds {

    private HashIds() {
    }

    public static String of(String prefix, String... parts) {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] bytes = digest.digest(String.join("|", parts).getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder(prefix);
            for (byte b : bytes) {
                builder.append(String.format("%02x", b));
            }
            return builder.toString();
        } catch (Exception e) {
            return prefix + Math.abs(String.join("|", parts).hashCode());
        }
    }
}
