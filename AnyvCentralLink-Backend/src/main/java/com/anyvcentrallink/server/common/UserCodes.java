package com.anyvcentrallink.server.common;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ERP 用户代码归一：入口把工号 0000 传成 0000_2、0000_3 这类去重后缀时，
 * 权限判定要能回到 0000（用户的 ERP 代码本身）。只处理「纯数字工号 + _数字」形态，
 * 避免误伤 zhang_san_2 这类正常用户名。
 */
public final class UserCodes {

    private static final Pattern CODE_WITH_SUFFIX = Pattern.compile("^(\\d{2,})_(\\d{1,3})$");

    private UserCodes() {
    }

    /** 候选代码：原值在前，归一的工号在后。 */
    public static Set<String> candidates(String username) {
        Set<String> result = new LinkedHashSet<>();
        if (username == null || username.isBlank()) {
            return result;
        }
        String value = username.trim();
        result.add(value);
        Matcher matcher = CODE_WITH_SUFFIX.matcher(value);
        if (matcher.matches()) {
            result.add(matcher.group(1));
        }
        return result;
    }

    /** 归一后的用户代码；不是「工号_数字」形态时返回原值。 */
    public static String code(String username) {
        if (username == null) {
            return "";
        }
        String value = username.trim();
        Matcher matcher = CODE_WITH_SUFFIX.matcher(value);
        return matcher.matches() ? matcher.group(1) : value;
    }

    /** 是否带 ERP 去重后缀。 */
    public static boolean hasSuffix(String username) {
        return username != null && CODE_WITH_SUFFIX.matcher(username.trim()).matches();
    }

    public static String lower(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }
}
