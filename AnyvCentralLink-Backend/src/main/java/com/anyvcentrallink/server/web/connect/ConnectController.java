package com.anyvcentrallink.server.web.connect;

import com.anyvcentrallink.server.common.PageResult;
import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.service.connect.ConnectRuntimeService;
import com.anyvcentrallink.server.service.connect.ConnectStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 中控连接接口（C# 沃维·智能集成平台 Connect 模块迁移，spec38）。
 * <p>通用 CRUD 走 {@link ConnectStore} 白名单；连接器额外提供类型配置、试运行、版本快照与整包导入导出。</p>
 */
@RestController
@RequestMapping("/api/connect")
@RequiredArgsConstructor
public class ConnectController {

    private final ConnectStore store;
    private final ConnectRuntimeService runtime;
    private final ObjectMapper objectMapper;

    /* ------------------------------ 通用 CRUD ------------------------------ */

    @GetMapping("/{module}")
    public PageResult<Map<String, Object>> list(@PathVariable String module,
                                                @RequestParam(defaultValue = "1") int page,
                                                @RequestParam(defaultValue = "20") int pageSize,
                                                @RequestParam(required = false) String keyword,
                                                @RequestParam Map<String, String> params) {
        return store.list(module, page, pageSize, keyword, params);
    }

    @GetMapping("/{module}/{id}")
    public Map<String, Object> get(@PathVariable String module, @PathVariable long id) {
        return store.get(module, id);
    }

    @PostMapping("/{module}")
    public Map<String, Object> create(@PathVariable String module, @RequestBody Map<String, Object> body) {
        return store.create(module, body);
    }

    @PutMapping("/{module}/{id}")
    public Map<String, Object> update(@PathVariable String module, @PathVariable long id,
                                      @RequestBody Map<String, Object> body) {
        return store.update(module, id, body);
    }

    @DeleteMapping("/{module}/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String module, @PathVariable long id) {
        store.delete(module, id);
    }

    /* ------------------------------ 连接器配置 ------------------------------ */

    @GetMapping("/bridges/{id}/config")
    public Map<String, Object> bridgeConfig(@PathVariable long id) {
        store.get("bridges", id);
        return store.findFirst("bridge-configs", Map.of("bridge_id", id));
    }

    @PutMapping("/bridges/{id}/config")
    public Map<String, Object> saveBridgeConfig(@PathVariable long id, @RequestBody Map<String, Object> body) {
        Map<String, Object> bridge = store.get("bridges", id);
        String type = body.get("configType") == null ? str(bridge.get("type")) : String.valueOf(body.get("configType"));
        Object json = body.get("configJson");
        String configJson = json instanceof String text ? text : toJson(json);
        Map<String, Object> existing = store.findFirst("bridge-configs", Map.of("bridge_id", id));
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("bridge_id", id);
        values.put("config_type", type);
        values.put("config_json", configJson);
        if (existing == null) {
            return store.create("bridge-configs", values);
        }
        return store.update("bridge-configs", ((Number) existing.get("id")).longValue(), values);
    }

    /* ------------------------------ 连接器试运行 ------------------------------ */

    @PostMapping("/bridges/{id}/test")
    public Map<String, Object> testBridge(@PathVariable long id, @RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> bridge = store.get("bridges", id);
        String type = str(bridge.get("type"));
        Map<String, Object> config = store.findFirst("bridge-configs", Map.of("bridge_id", id));
        Map<String, Object> cfg = parseObject(config == null ? null : config.get("config_json"));
        if (body != null && body.get("configJson") instanceof Map<?, ?> draft) {
            cfg = castMap(draft);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("type", type);
        try {
            switch (type == null ? "" : type.toLowerCase()) {
                case "api" -> result.putAll(testApi(cfg));
                case "sql" -> result.putAll(testSql(cfg));
                case "mcp" -> result.putAll(testMcp(cfg));
                case "script" -> result.put("message", "脚本类型由运行时在 MCP/技能中执行，配置已保存。");
                case "stream" -> result.put("message", "连接流类型由连接流运行时执行，配置已保存。");
                case "kingdee_sdk", "kingdeesdk" -> result.put("message", "金蝶 SDK 类型由运行时执行，配置已保存。");
                default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "未知连接器类型: " + type);
            }
            result.putIfAbsent("ok", true);
        } catch (Exception error) {
            result.put("ok", false);
            result.put("message", rootMessage(error));
        }
        return result;
    }

    private Map<String, Object> testApi(Map<String, Object> cfg) throws Exception {
        String url = str(cfg.get("url"));
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("接口地址为空，请先填写配置");
        }
        String method = str(cfg.get("method"));
        if (method == null || method.isBlank()) {
            method = "GET";
        }
        Map<String, Object> query = castMap(cfg.get("query"));
        if (!query.isEmpty()) {
            StringBuilder sb = new StringBuilder(url);
            sb.append(url.contains("?") ? "&" : "?");
            boolean first = true;
            for (Map.Entry<String, Object> entry : query.entrySet()) {
                if (!first) {
                    sb.append('&');
                }
                first = false;
                sb.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8))
                        .append('=')
                        .append(URLEncoder.encode(str(entry.getValue()), StandardCharsets.UTF_8));
            }
            url = sb.toString();
        }
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20));
        Map<String, Object> headers = castMap(cfg.get("headers"));
        headers.forEach((key, value) -> builder.header(key, str(value)));
        String bodyText = cfg.get("body") instanceof String text ? text : toJson(cfg.get("body"));
        if (bodyText == null || bodyText.isBlank()) {
            builder.method(method.toUpperCase(), HttpRequest.BodyPublishers.noBody());
        } else {
            if (!headers.containsKey("Content-Type")) {
                builder.header("Content-Type", "application/json");
            }
            builder.method(method.toUpperCase(), HttpRequest.BodyPublishers.ofString(bodyText));
        }
        HttpResponse<String> response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", response.statusCode());
        out.put("body", truncate(response.body()));
        return out;
    }

    private Map<String, Object> testSql(Map<String, Object> cfg) throws Exception {
        Object connectionId = cfg.get("connectionId");
        if (connectionId == null) {
            throw new IllegalArgumentException("未选择数据连接");
        }
        Map<String, Object> connection = store.get("connections", Long.parseLong(str(connectionId)));
        String sqlText = str(cfg.get("sqlText"));
        if (sqlText == null || sqlText.isBlank()) {
            throw new IllegalArgumentException("SQL 语句为空");
        }
        String dbType = str(connection.get("db_type"));
        String host = str(connection.get("host"));
        String database = str(connection.get("database"));
        String port = str(connection.get("port"));
        String url;
        if (dbType != null && dbType.toLowerCase().contains("mysql")) {
            url = "jdbc:mysql://" + host + ":" + (port == null || port.isBlank() ? "3306" : port) + "/" + database
                    + "?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true";
        } else {
            String instance = str(connection.get("instance"));
            url = "jdbc:sqlserver://" + host + ":" + (port == null || port.isBlank() ? "1433" : port)
                    + ";databaseName=" + database + ";encrypt=true;trustServerCertificate=true"
                    + (instance == null || instance.isBlank() ? "" : ";instanceName=" + instance);
        }
        DriverManager.setLoginTimeout(10);
        try (Connection conn = DriverManager.getConnection(url,
                str(connection.get("username")), str(connection.get("password")));
             Statement statement = conn.createStatement()) {
            statement.setMaxRows(50);
            try (ResultSet rs = statement.executeQuery(sqlText)) {
                ResultSetMetaData meta = rs.getMetaData();
                int count = meta.getColumnCount();
                List<Map<String, Object>> rows = new ArrayList<>();
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int i = 1; i <= count; i++) {
                        row.put(meta.getColumnLabel(i), rs.getObject(i));
                    }
                    rows.add(row);
                }
                Map<String, Object> out = new LinkedHashMap<>();
                out.put("columns", count);
                out.put("rows", rows);
                out.put("total", rows.size());
                return out;
            }
        }
    }

    private Map<String, Object> testMcp(Map<String, Object> cfg) throws Exception {
        String endpoint = str(cfg.get("endpointUrl"));
        if (endpoint == null || endpoint.isBlank()) {
            throw new IllegalArgumentException("MCP 端点地址为空");
        }
        Map<String, Object> query = castMap(cfg.get("queryParams"));
        if (!query.isEmpty()) {
            StringBuilder sb = new StringBuilder(endpoint);
            sb.append(endpoint.contains("?") ? "&" : "?");
            boolean first = true;
            for (Map.Entry<String, Object> entry : query.entrySet()) {
                if (!first) {
                    sb.append('&');
                }
                first = false;
                sb.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8))
                        .append('=')
                        .append(URLEncoder.encode(str(entry.getValue()), StandardCharsets.UTF_8));
            }
            endpoint = sb.toString();
        }
        String payload = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\",\"params\":{}}";
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(endpoint))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json, text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(payload));
        castMap(cfg.get("staticHeaders")).forEach((key, value) -> builder.header(key, str(value)));
        HttpResponse<String> response = HttpClient.newHttpClient()
                .send(builder.build(), HttpResponse.BodyHandlers.ofString());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", response.statusCode());
        out.put("body", truncate(response.body()));
        return out;
    }

    /* ------------------------------ 作业执行 / 机器人推送 ------------------------------ */

    @PostMapping("/jobs/{id}/run")
    public Map<String, Object> runJob(@PathVariable long id) {
        return runtime.runJob(id, "manual");
    }

    @PostMapping("/bots/{id}/test")
    public Map<String, Object> testBot(@PathVariable long id, @RequestBody(required = false) Map<String, Object> body) {
        String content = body == null || body.get("content") == null ? "中控连接测试消息" : String.valueOf(body.get("content"));
        return runtime.pushBot(id, "测试推送", content);
    }

    /* ------------------------------ 运行时入口（spec40） ------------------------------ */

    @PostMapping("/streams/{id}/run")
    public Map<String, Object> runStream(@PathVariable long id, @RequestBody(required = false) Map<String, Object> input) {
        return runtime.executeStream(id, input == null ? new LinkedHashMap<>() : input);
    }

    @PostMapping("/triggers/dispatch")
    public Map<String, Object> dispatchTrigger(@RequestBody Map<String, Object> body) {
        String message = body.get("message") == null ? "" : String.valueOf(body.get("message"));
        Map<String, Object> extra = new LinkedHashMap<>(body);
        extra.remove("message");
        return runtime.dispatch(message, extra);
    }

    @PostMapping("/bots/{id}/push")
    public Map<String, Object> pushBot(@PathVariable long id, @RequestBody(required = false) Map<String, Object> body) {
        String content = body == null || body.get("content") == null ? "中控连接推送" : String.valueOf(body.get("content"));
        String title = body == null || body.get("title") == null ? "中控连接推送" : String.valueOf(body.get("title"));
        return runtime.pushBot(id, title, content);
    }

    /* ------------------------------ 版本快照 ------------------------------ */

    @GetMapping("/bridges/{id}/versions")
    public PageResult<Map<String, Object>> versions(@PathVariable long id) {
        return store.list("versions", 1, 500, null, Map.of("bridgeId", String.valueOf(id)));
    }

    @PostMapping("/bridges/{id}/versions")
    public Map<String, Object> createVersion(@PathVariable long id, @RequestBody(required = false) Map<String, Object> body) throws Exception {
        Map<String, Object> bridge = store.get("bridges", id);
        Map<String, Object> config = store.findFirst("bridge-configs", Map.of("bridge_id", id));
        PageResult<Map<String, Object>> versions = store.list("versions", 1, 500, null, Map.of("bridgeId", String.valueOf(id)));
        int next = 1;
        for (Map<String, Object> item : versions.list()) {
            Object no = item.get("version_no");
            if (no instanceof Number number) {
                next = Math.max(next, number.intValue() + 1);
            }
        }
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("bridge", bridge);
        snapshot.put("config", config);
        store.updateByFilter("versions", Map.of("bridge_id", id), Map.of("is_current", 0));
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("bridge_id", id);
        values.put("version_no", next);
        values.put("version_name", body == null ? null : body.get("versionName"));
        values.put("change_note", body == null ? null : body.get("changeNote"));
        values.put("snapshot", objectMapper.writeValueAsString(snapshot));
        values.put("is_current", 1);
        values.put("create_by", "开发人员");
        return store.create("versions", values);
    }

    @PostMapping("/bridges/{id}/versions/{versionId}/restore")
    public Map<String, Object> restoreVersion(@PathVariable long id, @PathVariable long versionId) throws Exception {
        Map<String, Object> version = store.get("versions", versionId);
        String snapshotText = str(version.get("snapshot"));
        if (snapshotText == null || snapshotText.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "该版本没有快照内容");
        }
        Map<String, Object> snapshot = parseObject(snapshotText);
        Map<String, Object> bridge = castMap(snapshot.get("bridge"));
        if (!bridge.isEmpty()) {
            store.update("bridges", id, bridge);
        }
        Map<String, Object> config = castMap(snapshot.get("config"));
        if (!config.isEmpty()) {
            Map<String, Object> saved = new LinkedHashMap<>();
            saved.put("configType", config.get("config_type"));
            saved.put("configJson", config.get("config_json"));
            saveBridgeConfig(id, saved);
        }
        store.updateByFilter("versions", Map.of("bridge_id", id), Map.of("is_current", 0));
        store.update("versions", versionId, Map.of("is_current", 1));
        return store.get("bridges", id);
    }

    /* ------------------------------ 工具方法 ------------------------------ */

    private Map<String, Object> parseObject(Object text) {
        if (text == null) {
            return new LinkedHashMap<>();
        }
        if (text instanceof Map<?, ?> map) {
            return castMap(map);
        }
        String value = String.valueOf(text).trim();
        if (value.isEmpty()) {
            return new LinkedHashMap<>();
        }
        try {
            return objectMapper.readValue(value, new com.fasterxml.jackson.core.type.TypeReference<LinkedHashMap<String, Object>>() {
            });
        } catch (Exception ignored) {
            Map<String, Object> fallback = new LinkedHashMap<>();
            fallback.put("raw", value);
            return fallback;
        }
    }

    private Map<String, Object> castMap(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>();
            map.forEach((key, item) -> result.put(String.valueOf(key), item));
            return result;
        }
        return new LinkedHashMap<>();
    }

    private String toJson(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof String text) {
            return text;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ignored) {
            return String.valueOf(value);
        }
    }

    private String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() > 4000 ? value.substring(0, 4000) + "…" : value;
    }

    private String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        String message = current.getMessage();
        return message == null || message.isBlank() ? current.getClass().getSimpleName() : message;
    }
}
