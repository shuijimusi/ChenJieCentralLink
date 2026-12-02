package com.anyvcentrallink.server.common;

import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.Arrays;

/** 查询条件构造工具，行为对齐前端 mock 的过滤逻辑。 */
public final class Filters {

    private Filters() {
    }

    /** 参数有效（非空且不等于 all）。 */
    public static boolean present(String value) {
        return value != null && !value.isBlank() && !"all".equalsIgnoreCase(value.trim());
    }

    /** 多字段模糊匹配（忽略大小写）。 */
    public static <T> Specification<T> keyword(String keyword, String... fields) {
        String pattern = "%" + keyword.trim().toLowerCase() + "%";
        return (root, query, cb) -> cb.or(Arrays.stream(fields)
                .map(field -> cb.like(cb.lower(root.get(field).as(String.class)), pattern))
                .toArray(Predicate[]::new));
    }

    /** 文件夹前缀匹配：folder 等于指定目录，或位于其子目录下。 */
    public static <T> Specification<T> folderScope(String folder) {
        String value = folder.trim();
        String escaped = value.replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_")
                .replace("[", "\\[");
        return (root, query, cb) -> cb.or(
                cb.equal(root.get("folder").as(String.class), value),
                cb.like(root.get("folder").as(String.class), escaped + "/%", '\\'));
    }

    /** 开始时间，仅日期时补齐到 00:00:00。 */
    public static String startOf(String value) {
        if (!present(value)) {
            return null;
        }
        String v = value.trim();
        return v.length() == 10 ? v + " 00:00:00" : v;
    }

    /** 结束时间，仅日期时补齐到 23:59:59。 */
    public static String endOf(String value) {
        if (!present(value)) {
            return null;
        }
        String v = value.trim();
        return v.length() == 10 ? v + " 23:59:59" : v;
    }
}
