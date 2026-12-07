package com.anyvcentrallink.server.common;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 数据库连接允许的 SQL 类型。
 * <p>
 * 规则：SELECT 永远开启（写死），INSERT / UPDATE / DELETE 由连接页勾选；
 * 查询统一走「首次 SELECT 全量 → 之后 pkl 增量」，即 SELECT 只是取数入口，
 * 读取一律落到 pkl，不会因为页面写了查询语句就绕开同步管线。
 */
public final class SqlTypes {

    public static final String SELECT = "SELECT";
    public static final String INSERT = "INSERT";
    public static final String UPDATE = "UPDATE";
    public static final String DELETE = "DELETE";

    private static final List<String> ORDER = List.of(SELECT, INSERT, UPDATE, DELETE);

    private SqlTypes() {
    }

    /** 归一化：去重、统一大写、SELECT 强制保留。 */
    public static String normalize(String raw) {
        Set<String> selected = new LinkedHashSet<>();
        if (raw != null) {
            for (String part : raw.split("[,;|\\s]+")) {
                String value = part.trim().toUpperCase(Locale.ROOT);
                if (ORDER.contains(value)) {
                    selected.add(value);
                }
            }
        }
        selected.add(SELECT);
        return String.join(",", ORDER.stream().filter(selected::contains).toList());
    }

    /** 空值按「仅 SELECT」处理；SELECT 无条件放行。 */
    public static boolean allows(String types, String operation) {
        if (operation == null || operation.isBlank()) {
            return false;
        }
        String op = operation.trim().toUpperCase(Locale.ROOT);
        if (SELECT.equals(op)) {
            return true;
        }
        if (types == null || types.isBlank()) {
            return false;
        }
        return normalize(types).contains(op);
    }

    /** 平台自建连接：增删改查全部开放。 */
    public static String all() {
        return String.join(",", ORDER);
    }
}
