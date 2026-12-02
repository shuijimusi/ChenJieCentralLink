package com.anyvcentrallink.server.web.legacy;

import com.anyvcentrallink.server.common.PageResult;
import com.anyvcentrallink.server.legacy.AjaxResult;
import com.anyvcentrallink.server.legacy.TableDataInfo;
import com.anyvcentrallink.server.service.connect.ConnectStore;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * C# 沃维平台 /connect/{module}/{action} 旧接口兼容层。
 * <p>搬运过来的 C# 页面仍按旧路径调用，这里统一转成 {@link ConnectStore} 的通用 CRUD，
 * 让页面在 Java 后端上先跑起来；不在映射表里的模块保持 404，等待逐个补齐。</p>
 */
@RestController
@RequiredArgsConstructor
public class LegacyConnectCompatController {

    private final ConnectStore store;

    /** 旧模块路径 → ConnectStore 模块键。 */
    private static final Map<String, String> MODULES = Map.ofEntries(
            Map.entry("sqlConnection", "connections"),
            Map.entry("globalProperties", "properties"),
            Map.entry("jobs", "jobs"),
            Map.entry("jobLog", "job-logs"),
            Map.entry("stream", "streams"),
            Map.entry("trigger", "triggers"),
            Map.entry("bot", "bots"),
            Map.entry("platform", "platform-apps")
    );

    /* ------------------------------ 通用 CRUD ------------------------------ */

    @PostMapping("/connect/{module}/list")
    public AjaxResult list(@PathVariable String module,
                           @RequestBody(required = false) Map<String, Object> body,
                           @RequestParam(required = false, defaultValue = "1") int pageNum,
                           @RequestParam(required = false, defaultValue = "20") int pageSize,
                           @RequestParam(required = false) Integer page,
                           @RequestParam(required = false) Integer limit) {
        String key = MODULES.get(module);
        if (key == null) {
            return AjaxResult.error("模块暂未接入: " + module);
        }
        Map<String, Object> query = body == null ? Map.of() : body;
        String keyword = str(query.get("Keyword"), str(query.get("keyword"), null));
        Map<String, String> filters = new LinkedHashMap<>();
        query.forEach((k, v) -> {
            String column = snake(k);
            if ("keyword".equals(column) || "page_num".equals(column) || "page_size".equals(column)) {
                return;
            }
            if (v != null && !String.valueOf(v).isBlank()) {
                filters.put(column, String.valueOf(v));
            }
        });
        int safePage = page != null ? page : pageNum;
        int safeSize = limit != null ? limit : pageSize;
        PageResult<Map<String, Object>> result = store.list(key, safePage, safeSize, keyword, filters);
        return AjaxResult.success(TableDataInfo.of(result.list(), result.total()));
    }

    @PostMapping("/connect/{module}/query")
    public AjaxResult query(@PathVariable String module, @RequestBody Map<String, Object> body) {
        String key = MODULES.get(module);
        if (key == null) {
            return AjaxResult.error("模块暂未接入: " + module);
        }
        Long id = longVal(body == null ? null : body.get("id"));
        if (id == null) {
            return AjaxResult.error("标识异常，返回空值");
        }
        return AjaxResult.success(store.get(key, id));
    }

    @PostMapping("/connect/{module}/add")
    public AjaxResult add(@PathVariable String module, @RequestBody Map<String, Object> body) {
        String key = MODULES.get(module);
        if (key == null) {
            return AjaxResult.error("模块暂未接入: " + module);
        }
        return AjaxResult.success(store.create(key, normalize(body)));
    }

    @PostMapping("/connect/{module}/edit")
    public AjaxResult edit(@PathVariable String module, @RequestBody Map<String, Object> body) {
        String key = MODULES.get(module);
        if (key == null) {
            return AjaxResult.error("模块暂未接入: " + module);
        }
        Long id = longVal(body == null ? null : body.get("id"));
        if (id == null) {
            return AjaxResult.error("数据不存在");
        }
        return AjaxResult.success(store.update(key, id, normalize(body)));
    }

    @PostMapping("/connect/{module}/remove")
    public AjaxResult remove(@PathVariable String module, @RequestBody Object body) {
        String key = MODULES.get(module);
        if (key == null) {
            return AjaxResult.error("模块暂未接入: " + module);
        }
        for (Long id : collectIds(body)) {
            store.delete(key, id);
        }
        return AjaxResult.success();
    }

    @PostMapping("/connect/{module}/setOnline")
    public AjaxResult setOnline(@PathVariable String module, @RequestBody Map<String, Object> body) {
        String key = MODULES.get(module);
        if (key == null) {
            return AjaxResult.error("模块暂未接入: " + module);
        }
        Long id = longVal(body == null ? null : body.get("id"));
        if (id == null) {
            return AjaxResult.error("数据不存在");
        }
        Object online = body.get("isOnline") != null ? body.get("isOnline") : body.get("is_online");
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("is_online", onlineValue(online));
        return AjaxResult.success(store.update(key, id, values));
    }

    /* ------------------------------ 连接流画布 ------------------------------ */

    @PostMapping("/connect/stream/savechart")
    public AjaxResult saveChart(@RequestBody Map<String, Object> body) {
        Long id = longVal(body == null ? null : body.get("id"));
        if (id == null) {
            return AjaxResult.error("数据不存在");
        }
        Object chart = body.get("chartData") != null ? body.get("chartData") : body.get("chart_data");
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("chart_data", chart);
        return AjaxResult.success(store.update("streams", id, values));
    }

    @PostMapping("/connect/stream/getchart")
    public AjaxResult getChart(@RequestBody Map<String, Object> body) {
        Long id = longVal(body == null ? null : body.get("id"));
        if (id == null) {
            return AjaxResult.error("数据不存在");
        }
        return AjaxResult.success(store.get("streams", id).get("chart_data"));
    }

    /* ------------------------------ 工具方法 ------------------------------ */

    private static Map<String, Object> normalize(Map<String, Object> body) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (body == null) {
            return out;
        }
        body.forEach((k, v) -> out.put(snake(k), v));
        return out;
    }

    private static String snake(String key) {
        if (key == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (char c : key.toCharArray()) {
            if (Character.isUpperCase(c)) {
                if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '_') {
                    sb.append('_');
                }
                sb.append(Character.toLowerCase(c));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static Object onlineValue(Object online) {
        if (online instanceof Boolean b) {
            return b ? 1 : 0;
        }
        if (online instanceof String s) {
            return "true".equalsIgnoreCase(s) || "1".equals(s) ? 1 : 0;
        }
        return online;
    }

    private static List<Long> collectIds(Object body) {
        List<Long> ids = new ArrayList<>();
        if (body instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> map) {
                    Long id = longVal(map.get("id"));
                    if (id != null) {
                        ids.add(id);
                    }
                } else {
                    Long id = longVal(item);
                    if (id != null) {
                        ids.add(id);
                    }
                }
            }
        } else if (body instanceof Map<?, ?> map) {
            Object raw = map.get("ids") != null ? map.get("ids") : map.get("id");
            if (raw instanceof List<?> list) {
                for (Object item : list) {
                    Long id = longVal(item);
                    if (id != null) {
                        ids.add(id);
                    }
                }
            } else {
                Long id = longVal(raw);
                if (id != null) {
                    ids.add(id);
                }
            }
        }
        return ids;
    }

    private static Long longVal(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (Exception e) {
            return null;
        }
    }

    private static String str(Object... values) {
        for (Object value : values) {
            if (value != null && !String.valueOf(value).isBlank()) {
                return String.valueOf(value);
            }
        }
        return null;
    }
}
