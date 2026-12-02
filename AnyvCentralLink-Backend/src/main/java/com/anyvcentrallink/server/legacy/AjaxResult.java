package com.anyvcentrallink.server.legacy;

import java.util.LinkedHashMap;

/**
 * 若依 AjaxResult：{code, msg, data}。供内嵌 C# Vue 页面/若依页面使用。
 */
public class AjaxResult extends LinkedHashMap<String, Object> {

    public static final int SUCCESS = 200;
    public static final int ERROR = 500;

    public static AjaxResult success() {
        return success(null);
    }

    public static AjaxResult success(Object data) {
        AjaxResult result = new AjaxResult();
        result.put("code", SUCCESS);
        result.put("msg", "操作成功");
        if (data != null) {
            result.put("data", data);
        }
        return result;
    }

    public static AjaxResult error(String msg) {
        AjaxResult result = new AjaxResult();
        result.put("code", ERROR);
        result.put("msg", msg == null ? "操作失败" : msg);
        return result;
    }
}
