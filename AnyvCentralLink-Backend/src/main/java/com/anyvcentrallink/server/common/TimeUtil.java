package com.anyvcentrallink.server.common;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** 时间统一以 yyyy-MM-dd HH:mm:ss 字符串存储与输出，避免前端解析差异。 */
public final class TimeUtil {

    public static final String DATE_PATTERN = "yyyy-MM-dd";
    public static final String DATETIME_PATTERN = "yyyy-MM-dd HH:mm:ss";

    private static final DateTimeFormatter DATETIME = DateTimeFormatter.ofPattern(DATETIME_PATTERN);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern(DATE_PATTERN);

    private TimeUtil() {
    }

    public static String now() {
        return LocalDateTime.now().format(DATETIME);
    }

    public static String today() {
        return LocalDateTime.now().format(DATE);
    }
}
