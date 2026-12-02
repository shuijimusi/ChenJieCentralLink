package com.anyvcentrallink.server.web.legacy;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 若依 / ZR.Admin 兼容响应体：{code, msg, data}。
 * 内嵌的 C# Vue 前端（/legacy/）只认这套结构，不能沿用本平台自定义返回。
 */
public final class LegacyResult {

    private LegacyResult() {
    }

    public static Map<String, Object> ok(Object data) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", 200);
        body.put("msg", "操作成功");
        if (data != null) {
            body.put("data", data);
        }
        return body;
    }

    public static Map<String, Object> ok() {
        return ok(null);
    }

    public static Map<String, Object> fail(String msg) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", 500);
        body.put("msg", msg == null ? "操作失败" : msg);
        return body;
    }
}
