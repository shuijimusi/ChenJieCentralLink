package com.anyvcentrallink.server.web.legacy;

import com.anyvcentrallink.server.legacy.AjaxResult;
import com.anyvcentrallink.server.legacy.TableDataInfo;
import com.anyvcentrallink.server.service.connect.ConnectRuntimeService;
import com.anyvcentrallink.server.service.connect.ConnectStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * C# 定时任务配置页的旧接口兼容层（spec66）。
 * <p>任务主数据在 {@code connect_job}，这里把页面用的 camelCase DTO 与表字段互转，
 * 试运行交给 {@link ConnectRuntimeService}。</p>
 */
@RestController
@RequiredArgsConstructor
public class LegacyConnectJobController {

    private final ConnectStore store;
    private final ConnectRuntimeService runtime;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @PostMapping("/connect/jobApi/detail")
    public AjaxResult detail(@RequestBody Map<String, Object> body) {
        long id = longVal(body == null ? null : body.get("id"), 0);
        if (id == 0) {
            return AjaxResult.error("Job ID 为空");
        }
        Map<String, Object> job = store.get("jobs", id);
        Map<String, Object> dto = new LinkedHashMap<>();
        dto.put("id", job.get("id"));
        dto.put("name", job.get("name"));
        dto.put("type", job.get("type"));
        dto.put("cronExpr", job.get("cron_expr"));
        dto.put("httpUrl", job.get("http_url"));
        dto.put("httpMethod", job.get("http_method"));
        dto.put("inputParams", job.get("input_params"));
        dto.put("outputParams", job.get("output_params"));
        dto.put("flowId", job.get("flow_id"));
        dto.put("isOnline", job.get("is_online"));
        dto.put("describe", job.get("describe"));
        Object flowId = job.get("flow_id");
        if (flowId instanceof Number number) {
            try {
                Map<String, Object> flow = store.get("streams", number.longValue());
                dto.put("flowName", flow.get("name"));
            } catch (Exception ignored) {
                // 连接流已删除时不影响任务详情
            }
        }
        return AjaxResult.success(dto);
    }

    @PostMapping("/connect/jobApi/save1")
    public AjaxResult save1(@RequestBody Map<String, Object> body) {
        return saveJob(body);
    }

    @PostMapping("/connect/jobApi/save2")
    public AjaxResult save2(@RequestBody Map<String, Object> body) {
        return saveJob(body);
    }

    @PostMapping("/connect/jobApi/saveInputParams")
    public AjaxResult saveInputParams(@RequestBody Map<String, Object> body) {
        long id = longVal(body.get("id"), 0);
        if (id == 0) {
            return AjaxResult.error("Job ID 为空");
        }
        Object inputParams = body.get("inputParams");
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("input_params", inputParams instanceof String text ? text : toJson(inputParams));
        return AjaxResult.success(store.update("jobs", id, values));
    }

    @PostMapping("/connect/jobApi/getglobalpropertiesList")
    public AjaxResult globalProperties(@RequestBody(required = false) Map<String, Object> body) {
        int pageNum = (int) longVal(body == null ? null : body.get("pageNum"), 1);
        int pageSize = (int) longVal(body == null ? null : body.get("pageSize"), 500);
        var page = store.list("properties", pageNum, pageSize, null, Map.of());
        return AjaxResult.success(TableDataInfo.of(page.list(), page.total()));
    }

    @PostMapping("/connect/jobApi/test")
    public AjaxResult test(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> payload = body == null ? Map.of() : body;
        String url = str(payload.get("url"));
        Map<String, Object> result = new LinkedHashMap<>();
        if (url == null || url.isBlank()) {
            result.put("success", false);
            result.put("message", "请求地址为空");
            return AjaxResult.success(result);
        }
        String method = str(payload.get("method"));
        if (method == null || method.isBlank()) {
            method = "POST";
        }
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(20));
            Map<String, Object> headers = parseMap(payload.get("headers"));
            headers.forEach((k, v) -> builder.header(k, String.valueOf(v)));
            String bodyText = payload.get("body") == null ? null : String.valueOf(payload.get("body"));
            if ("GET".equalsIgnoreCase(method)) {
                builder.GET();
            } else if (bodyText == null || bodyText.isBlank()) {
                builder.method(method.toUpperCase(), HttpRequest.BodyPublishers.noBody());
            } else {
                builder.method(method.toUpperCase(), HttpRequest.BodyPublishers.ofString(bodyText));
                if (!headers.containsKey("Content-Type")) {
                    builder.header("Content-Type", "application/json");
                }
            }
            HttpResponse<String> response = HttpClient.newHttpClient()
                    .send(builder.build(), HttpResponse.BodyHandlers.ofString());
            result.put("success", response.statusCode() >= 200 && response.statusCode() < 300);
            result.put("status", response.statusCode());
            result.put("body", response.body());
            result.put("message", "HTTP " + response.statusCode());
        } catch (Exception error) {
            result.put("success", false);
            result.put("message", error.getMessage());
        }
        return AjaxResult.success(result);
    }

    @GetMapping("/connect/jobLog/list")
    public AjaxResult jobLogs(@RequestParam(required = false, defaultValue = "1") int pageNum,
                              @RequestParam(required = false, defaultValue = "20") int pageSize,
                              @RequestParam(required = false) String message,
                              @RequestParam(required = false) String level,
                              @RequestParam(required = false) Long jobId) {
        Map<String, String> filters = new LinkedHashMap<>();
        if (message != null && !message.isBlank()) {
            filters.put("message", message);
        }
        if (level != null && !level.isBlank()) {
            filters.put("level", level);
        }
        if (jobId != null) {
            filters.put("job_id", String.valueOf(jobId));
        }
        var page = store.list("job-logs", pageNum, pageSize, null, filters);
        return AjaxResult.success(TableDataInfo.of(page.list(), page.total()));
    }

    @PostMapping("/connect/jobApi/runOnce")
    public AjaxResult runOnce(@RequestBody Map<String, Object> body) {
        long id = longVal(body == null ? null : body.get("id"), 0);
        if (id == 0) {
            return AjaxResult.error("Job ID 为空");
        }
        return AjaxResult.success(runtime.runJob(id, "manual"));
    }

    private AjaxResult saveJob(Map<String, Object> body) {
        Map<String, Object> values = new LinkedHashMap<>();
        putIfPresent(values, "name", body.get("name"));
        putIfPresent(values, "type", body.get("type"));
        putIfPresent(values, "describe", body.get("describe"));
        putIfPresent(values, "cron_expr", body.get("cronExpr"));
        putIfPresent(values, "flow_id", body.get("flowId"));
        putIfPresent(values, "http_url", body.get("httpUrl"));
        putIfPresent(values, "http_method", body.get("httpMethod"));
        putIfPresent(values, "input_params", stringify(body.get("inputParams")));
        putIfPresent(values, "output_params", stringify(body.get("outputParams")));
        putIfPresent(values, "is_online", onlineValue(body.get("isOnline")));

        long id = longVal(body.get("id"), 0);
        if (id > 0) {
            return AjaxResult.success(store.update("jobs", id, values));
        }
        return AjaxResult.success(store.create("jobs", values));
    }

    private static void putIfPresent(Map<String, Object> values, String key, Object value) {
        if (value != null) {
            values.put(key, value);
        }
    }

    private static Object stringify(Object value) {
        return value instanceof String || value == null ? value : String.valueOf(value);
    }

    private static Object onlineValue(Object online) {
        if (online instanceof Boolean bool) {
            return bool ? 1 : 0;
        }
        if ("true".equalsIgnoreCase(String.valueOf(online))) {
            return 1;
        }
        if ("false".equalsIgnoreCase(String.valueOf(online))) {
            return 0;
        }
        return online;
    }

    private Map<String, Object> parseMap(Object value) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (value == null) {
            return out;
        }
        if (value instanceof Map<?, ?> map) {
            map.forEach((k, v) -> out.put(String.valueOf(k), v));
            return out;
        }
        try {
            Map<?, ?> parsed = objectMapper.readValue(String.valueOf(value), Map.class);
            parsed.forEach((k, v) -> out.put(String.valueOf(k), v));
        } catch (Exception ignored) {
            // 非 JSON 请求头按空处理
        }
        return out;
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception error) {
            return String.valueOf(value);
        }
    }

    private static long longVal(Object value, long fallback) {
        if (value == null) {
            return fallback;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
