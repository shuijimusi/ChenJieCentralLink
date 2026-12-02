package com.anyvcentrallink.server.web.legacy;

import com.anyvcentrallink.server.common.PageResult;
import com.anyvcentrallink.server.legacy.AjaxResult;
import com.anyvcentrallink.server.legacy.TableDataInfo;
import com.anyvcentrallink.server.service.connect.ConnectRuntimeService;
import com.anyvcentrallink.server.service.connect.ConnectStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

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
 * C# 连接器配置类旧接口兼容层（spec66）。
 * <p>六个配置页（API / SQL / 金蝶SDK / 脚本 / 连接流 / MCP）在 C# 版各自有独立表，
 * 本平台已合并为 {@code connect_bridge_config(bridge_id, config_type, config_json)}，
 * 这里按「页面提交什么就原样存什么、读的时候原样还原」的方式承接，保证配置可保存、可回填。</p>
 */
@RestController
@RequiredArgsConstructor
public class LegacyConnectConfigController {

    private final ConnectStore store;
    private final ConnectRuntimeService runtime;
    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    private static final String CONFIG_TABLE = "bridge-configs";
    private static final String SQL = "SQL";
    private static final String API = "API";
    private static final String KINGDEE = "KingdeeSDK";
    private static final String SCRIPT = "Script";
    private static final String STREAM = "Stream";
    private static final String MCP = "MCP";

    /* ============================ SQL 配置 ============================ */

    @PostMapping("/connect/sqlConfig/list")
    public AjaxResult listSqlConfig(@RequestBody(required = false) Map<String, Object> body) {
        long bridgeId = longVal(body == null ? null : body.get("bridgeId"), 0);
        return listConfigRows(bridgeId, SQL);
    }

    @PostMapping("/connect/sqlConfig/query")
    public AjaxResult querySqlConfig(@RequestBody Map<String, Object> body) {
        return queryConfig(body);
    }

    @PostMapping("/connect/sqlConfig/add")
    public AjaxResult addSqlConfig(@RequestBody Map<String, Object> body) {
        return saveConfig(body, SQL, null);
    }

    @PostMapping("/connect/sqlConfig/edit")
    public AjaxResult editSqlConfig(@RequestBody Map<String, Object> body) {
        Map<String, Object> copy = new LinkedHashMap<>(body);
        Object id = copy.remove("id");
        return saveConfig(copy, SQL, id == null ? null : longVal(id, 0));
    }

    @PostMapping("/connect/sqlConfig/remove")
    public AjaxResult removeSqlConfig(@RequestBody Map<String, Object> body) {
        return removeConfig(body);
    }

    @PostMapping("/connect/sqlConfig/roles")
    public AjaxResult sqlRoles() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT role_id AS roleId, role_name AS roleName FROM dbo.ry_sys_role ORDER BY role_id");
        return AjaxResult.success(rows);
    }

    @PostMapping("/connect/sqlConfig/procParams")
    public AjaxResult procParams(@RequestBody Map<String, Object> body) {
        return AjaxResult.success(new ArrayList<>());
    }

    @PostMapping("/connect/sqlConfig/execute")
    public AjaxResult executeSql(@RequestBody Map<String, Object> body) {
        return runSql(body);
    }

    @PostMapping("/connect/sqlConfig/call")
    public AjaxResult callSql(@RequestBody(required = false) Map<String, Object> body) {
        return runSql(body == null ? Map.of() : body);
    }

    @PostMapping("/connect/sqlConfig/export")
    public AjaxResult exportSql(@RequestBody(required = false) Map<String, Object> body) {
        return listConfigRows(longVal(body == null ? null : body.get("bridgeId"), 0), SQL);
    }

    @PostMapping("/connect/sqlConfig/import")
    public AjaxResult importSql(@RequestBody(required = false) Map<String, Object> body) {
        return AjaxResult.success();
    }

    /* ============================ API 配置 ============================ */

    @GetMapping("/connect/bridgeApiConfig/list")
    public AjaxResult getApiConfig(@RequestParam(required = false) Long bridgeId) {
        return singleConfig(bridgeId == null ? 0 : bridgeId, API);
    }

    @PostMapping("/connect/bridgeApiConfig/updata")
    public AjaxResult saveApiConfig(@RequestBody Map<String, Object> body) {
        Object bridgeId = body.get("bridgeId") != null ? body.get("bridgeId") : body.get("connectBridgeInfoId");
        return saveConfig(body, API, longVal(bridgeId, 0));
    }

    @PostMapping("/connect/bridgeApiConfig/remove")
    public AjaxResult removeApiConfig(@RequestBody Map<String, Object> body) {
        return removeConfig(body);
    }

    @GetMapping("/connect/bridgeApiConfig/options")
    public AjaxResult apiOptions() {
        return AjaxResult.success(new LinkedHashMap<>());
    }

    @PostMapping("/connect/bridgeApiConfig/test")
    public AjaxResult testApiConfig(@RequestBody(required = false) Map<String, Object> body) {
        return httpTest(body == null ? Map.of() : body);
    }

    @PostMapping("/connect/bridgeApiConfig/call")
    public AjaxResult callApiConfig(@RequestBody(required = false) Map<String, Object> body) {
        return httpTest(body == null ? Map.of() : body);
    }

    @PostMapping("/connect/bridgeApiConfig/export")
    public AjaxResult exportApiConfig(@RequestBody(required = false) Map<String, Object> body) {
        return AjaxResult.success(new ArrayList<>());
    }

    @PostMapping("/connect/bridgeApiConfig/import")
    public AjaxResult importApiConfig(@RequestBody(required = false) Map<String, Object> body) {
        return AjaxResult.success();
    }

    /* ============================ 金蝶 SDK 配置 ============================ */

    @GetMapping("/connect/bridgeKingdeeSDKConfig/list")
    public AjaxResult getKingdeeConfig(@RequestParam(required = false) Long bridgeId) {
        return singleConfig(bridgeId == null ? 0 : bridgeId, KINGDEE);
    }

    @PostMapping("/connect/bridgeKingdeeSDKConfig/updata")
    public AjaxResult saveKingdeeConfig(@RequestBody Map<String, Object> body) {
        Object bridgeId = body.get("connectBridgeInfoId") != null ? body.get("connectBridgeInfoId") : body.get("bridgeId");
        return saveConfig(body, KINGDEE, longVal(bridgeId, 0));
    }

    @GetMapping("/connect/bridgeKingdeeSDKConfig/options")
    public AjaxResult kingdeeOptions() {
        return AjaxResult.success(new LinkedHashMap<>());
    }

    @PostMapping("/connect/bridgeKingdeeSDKConfig/test")
    public AjaxResult testKingdee(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", false);
        result.put("message", "金蝶 SDK 调用需使用金蝶专用客户端，当前 Java 端仅保存配置。");
        return AjaxResult.success(result);
    }

    @PostMapping("/connect/bridgeKingdeeSDKConfig/checkAuth")
    public AjaxResult checkKingdeeAuth(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", false);
        result.put("message", "金蝶授权检测需使用金蝶专用客户端，当前 Java 端未接入。");
        return AjaxResult.success(result);
    }

    @PostMapping("/connect/bridgeKingdeeSDKConfig/export")
    public AjaxResult exportKingdee(@RequestBody(required = false) Map<String, Object> body) {
        return AjaxResult.success(new ArrayList<>());
    }

    @PostMapping("/connect/bridgeKingdeeSDKConfig/import")
    public AjaxResult importKingdee(@RequestBody(required = false) Map<String, Object> body) {
        return AjaxResult.success();
    }

    /* ============================ 脚本配置 ============================ */

    @GetMapping("/connect/bridgeScriptConfig/list")
    public AjaxResult getScriptConfig(@RequestParam(required = false) Long bridgeId) {
        return singleConfig(bridgeId == null ? 0 : bridgeId, SCRIPT);
    }

    @PostMapping("/connect/bridgeScriptConfig/updata")
    public AjaxResult saveScriptConfig(@RequestBody Map<String, Object> body) {
        Object bridgeId = body.get("bridgeId") != null ? body.get("bridgeId") : body.get("connectBridgeInfoId");
        return saveConfig(body, SCRIPT, longVal(bridgeId, 0));
    }

    @GetMapping("/connect/bridgeScriptConfig/options")
    public AjaxResult scriptOptions() {
        return AjaxResult.success(new LinkedHashMap<>());
    }

    @PostMapping("/connect/bridgeScriptConfig/test")
    public AjaxResult testScript(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", false);
        result.put("message", "脚本执行沙箱尚未在 Java 端接入，配置已保存。");
        return AjaxResult.success(result);
    }

    @PostMapping("/connect/bridgeScriptConfig/call")
    public AjaxResult callScript(@RequestBody(required = false) Map<String, Object> body) {
        return testScript(body);
    }

    /* ============================ 连接流配置 ============================ */

    @PostMapping("/connect/bridgeStreamConfig/query")
    public AjaxResult getStreamConfig(@RequestBody(required = false) Map<String, Object> body) {
        long bridgeId = longVal(body == null ? null : body.get("bridgeId"), 0);
        Map<String, Object> data = configData(bridgeId, STREAM);
        Map<String, Object> bridge = bridgeId == 0 ? null : safeBridge(bridgeId);
        if (bridge != null) {
            data.putIfAbsent("bridgeName", bridge.get("name"));
        }
        return AjaxResult.success(data);
    }

    @PostMapping("/connect/bridgeStreamConfig/save")
    public AjaxResult saveStreamConfig(@RequestBody Map<String, Object> body) {
        long bridgeId = longVal(body.get("bridgeId"), 0);
        AjaxResult result = saveConfig(body, STREAM, bridgeId);
        Object enterPath = body.get("enterPath");
        if (bridgeId > 0 && enterPath != null) {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("url", String.valueOf(enterPath));
            store.update("bridges", bridgeId, values);
        }
        return result;
    }

    @PostMapping("/connect/bridgeStreamConfig/test")
    public AjaxResult testStreamConfig(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", false);
        result.put("message", "连接流试跑需连接流运行时，当前 Java 端未接入。");
        return AjaxResult.success(result);
    }

    /* ============================ MCP 配置 ============================ */

    @PostMapping("/connect/mcpConfig/list")
    public AjaxResult listMcpConfig(@RequestBody(required = false) Map<String, Object> body) {
        long bridgeId = longVal(body == null ? null : body.get("bridgeId"), 0);
        return listConfigRows(bridgeId, MCP);
    }

    @PostMapping("/connect/mcpConfig/query")
    public AjaxResult queryMcpConfig(@RequestBody Map<String, Object> body) {
        return queryConfig(body);
    }

    @PostMapping("/connect/mcpConfig/add")
    public AjaxResult saveMcpConfig(@RequestBody Map<String, Object> body) {
        long bridgeId = longVal(body.get("bridgeId"), 0);
        Object id = body.get("id");
        AjaxResult result = saveConfig(body, MCP, bridgeId);
        Object endpoint = body.get("endpointUrl");
        if (bridgeId > 0 && endpoint != null) {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("url", String.valueOf(endpoint));
            store.update("bridges", bridgeId, values);
        }
        return result;
    }

    @PostMapping("/connect/mcpConfig/test")
    public AjaxResult testMcp(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> payload = body == null ? Map.of() : body;
        String endpoint = str(payload.get("endpointUrl"));
        Map<String, Object> result = new LinkedHashMap<>();
        if (endpoint == null || endpoint.isBlank()) {
            result.put("success", false);
            result.put("message", "MCP 端点地址为空");
            return AjaxResult.success(result);
        }
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(30))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json, text/event-stream")
                    .POST(HttpRequest.BodyPublishers.ofString(
                            "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\",\"params\":{}}"));
            Map<String, Object> headers = parseJsonMap(payload.get("staticHeaders"));
            headers.forEach((k, v) -> builder.header(k, String.valueOf(v)));
            HttpResponse<String> response = HttpClient.newHttpClient()
                    .send(builder.build(), HttpResponse.BodyHandlers.ofString());
            result.put("success", response.statusCode() >= 200 && response.statusCode() < 300);
            result.put("message", "HTTP " + response.statusCode());
            result.put("tools", new ArrayList<>());
            result.put("body", response.body());
        } catch (Exception error) {
            result.put("success", false);
            result.put("message", error.getMessage());
        }
        return AjaxResult.success(result);
    }

    @PostMapping("/connect/mcpConfig/call")
    public AjaxResult callMcp(@RequestBody(required = false) Map<String, Object> body) {
        return testMcp(body);
    }

    /* ============================ 连接测试 ============================ */

    @PostMapping("/connect/sqlConnection/test")
    public AjaxResult testConnection(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> payload = body == null ? Map.of() : body;
        Map<String, Object> result = new LinkedHashMap<>();
        try {
            long id = longVal(payload.get("id"), 0);
            String url;
            String user;
            String password;
            if (id > 0) {
                Map<String, Object> connection = store.get("connections", id);
                url = jdbcUrl(connection);
                user = str(connection.get("username"));
                password = str(connection.get("password"));
            } else {
                url = jdbcUrl(payload);
                user = str(payload.get("username"));
                password = str(payload.get("password"));
            }
            DriverManager.setLoginTimeout(10);
            try (Connection ignored = DriverManager.getConnection(url, user, password)) {
                result.put("success", true);
                result.put("message", "连接成功");
            }
        } catch (Exception error) {
            result.put("success", false);
            result.put("message", rootMessage(error));
        }
        return AjaxResult.success(result);
    }

    @PostMapping("/connect/sqlConnection/importBatch")
    public AjaxResult importConnections(@RequestBody(required = false) Object body) {
        return AjaxResult.success();
    }

    /* ============================ 版本 ============================ */

    @PostMapping("/connect/bridge/version/list")
    public AjaxResult listVersions(@RequestBody(required = false) Map<String, Object> body) {
        long bridgeId = longVal(body == null ? null : body.get("bridgeId"), 0);
        PageResult<Map<String, Object>> page = store.list("versions", 1, 500, null,
                Map.of("bridgeId", String.valueOf(bridgeId)));
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> item : page.list()) {
            Map<String, Object> row = new LinkedHashMap<>(item);
            row.remove("snapshot");
            rows.add(row);
        }
        return AjaxResult.success(rows);
    }

    @PostMapping("/connect/bridge/version/detail")
    public AjaxResult versionDetail(@RequestBody Map<String, Object> body) {
        long versionId = longVal(body.get("versionId"), 0);
        return AjaxResult.success(store.get("versions", versionId));
    }

    @PostMapping("/connect/bridge/version/create")
    public AjaxResult createVersion(@RequestBody Map<String, Object> body) throws Exception {
        long bridgeId = longVal(body.get("bridgeId"), 0);
        if (bridgeId == 0) {
            return AjaxResult.error("连接器 ID 为空");
        }
        Map<String, Object> bridge = store.get("bridges", bridgeId);
        Map<String, Object> config = store.findFirst(CONFIG_TABLE, Map.of("bridge_id", bridgeId));
        PageResult<Map<String, Object>> versions = store.list("versions", 1, 500, null,
                Map.of("bridgeId", String.valueOf(bridgeId)));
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
        store.updateByFilter("versions", Map.of("bridge_id", bridgeId), Map.of("is_current", 0));
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("bridge_id", bridgeId);
        values.put("version_no", next);
        values.put("version_name", body.get("versionName"));
        values.put("change_note", body.get("changeNote"));
        values.put("snapshot", objectMapper.writeValueAsString(snapshot));
        values.put("is_current", 1);
        values.put("create_by", "开发人员");
        return AjaxResult.success(store.create("versions", values));
    }

    @PostMapping("/connect/bridge/version/rollback")
    public AjaxResult rollbackVersion(@RequestBody Map<String, Object> body) throws Exception {
        long versionId = longVal(body.get("versionId"), 0);
        Map<String, Object> version = store.get("versions", versionId);
        String snapshotText = str(version.get("snapshot"));
        if (snapshotText == null || snapshotText.isBlank()) {
            return AjaxResult.error("该版本没有快照内容");
        }
        Map<String, Object> snapshot = parseJsonMap(snapshotText);
        Object bridgeRaw = snapshot.get("bridge");
        if (bridgeRaw instanceof Map<?, ?> bridgeMap && !bridgeMap.isEmpty()) {
            long bridgeId = longVal(version.get("bridge_id"), 0);
            store.update("bridges", bridgeId, castMap(bridgeMap));
        }
        Object configRaw = snapshot.get("config");
        if (configRaw instanceof Map<?, ?> configMap) {
            Map<String, Object> config = castMap(configMap);
            Object bridgeIdValue = config.get("bridge_id");
            if (bridgeIdValue != null) {
                saveRawConfig(longVal(bridgeIdValue, 0), str(config.get("config_type")),
                        str(config.get("config_json")), longVal(config.get("id"), 0));
            }
        }
        long bridgeId = longVal(version.get("bridge_id"), 0);
        store.updateByFilter("versions", Map.of("bridge_id", bridgeId), Map.of("is_current", 0));
        store.update("versions", versionId, Map.of("is_current", 1));
        return AjaxResult.success();
    }

    /* ============================ 连接流画布 ============================ */

    @GetMapping("/connect/flow/{flowId}")
    public AjaxResult getFlow(@org.springframework.web.bind.annotation.PathVariable String flowId) {
        long id = longVal(flowId, 0);
        if (id == 0) {
            return AjaxResult.success(new LinkedHashMap<>());
        }
        Map<String, Object> row = store.findFirst(CONFIG_TABLE, Map.of("bridge_id", id, "config_type", "Flow"));
        if (row == null) {
            Map<String, Object> empty = new LinkedHashMap<>();
            empty.put("cells", new ArrayList<>());
            return AjaxResult.success(empty);
        }
        return AjaxResult.success(toConfigDto(row));
    }

    @PostMapping("/connect/flow/save")
    public AjaxResult saveFlow(@RequestBody Map<String, Object> body) {
        long flowId = longVal(body.get("flowId"), 0);
        if (flowId == 0) {
            flowId = longVal(body.get("id"), 0);
        }
        if (flowId == 0) {
            return AjaxResult.error("连接流 ID 为空");
        }
        return saveConfig(body, "Flow", flowId);
    }

    /* ============================ 连接流运行 ============================ */

    @PostMapping("/connect/stream/run")
    public AjaxResult runStream(@RequestBody Map<String, Object> body) {
        long id = longVal(body == null ? null : body.get("id"), 0);
        if (id == 0) {
            return AjaxResult.error("连接流 ID 为空");
        }
        Map<String, Object> input = new LinkedHashMap<>(body);
        input.remove("id");
        return AjaxResult.success(runtime.executeStream(id, input));
    }

    /** 按连接流名称触发（AI 工具 / 外部系统调用）。 */
    @PostMapping("/connect/stream/trigger/byName/{name}")
    public AjaxResult triggerStreamByName(@org.springframework.web.bind.annotation.PathVariable String name,
                                          @RequestBody(required = false) Map<String, Object> body) {
        if (name == null || name.isBlank()) {
            return AjaxResult.error("连接流名称为空");
        }
        Map<String, Object> stream = store.findFirst("streams", Map.of("name", name));
        if (stream == null) {
            return AjaxResult.error("未找到连接流：" + name);
        }
        long id = longVal(stream.get("id"), 0);
        if (id == 0) {
            return AjaxResult.error("连接流 ID 无效：" + name);
        }
        Map<String, Object> input = body == null ? new LinkedHashMap<>() : new LinkedHashMap<>(body);
        input.remove("id");
        return AjaxResult.success(runtime.executeStream(id, input));
    }

    @GetMapping("/connect/stream/runLog/{logId}")
    public AjaxResult streamRunLog(@org.springframework.web.bind.annotation.PathVariable String logId) {
        long id = longVal(logId, 0);
        if (id == 0) {
            return AjaxResult.success(new LinkedHashMap<>());
        }
        try {
            return AjaxResult.success(store.get("stream-logs", id));
        } catch (Exception ignored) {
            return AjaxResult.success(new LinkedHashMap<>());
        }
    }

    /* ============================ 平台下拉 ============================ */

    @GetMapping("/connect/platform/options")
    public AjaxResult platformOptions() {
        List<String> values = new ArrayList<>();
        try {
            values.addAll(jdbc.queryForList(
                    "SELECT DISTINCT platform FROM dbo.connect_bridge WHERE platform IS NOT NULL AND platform <> '' ORDER BY platform",
                    String.class));
            values.addAll(jdbc.queryForList(
                    "SELECT DISTINCT name FROM dbo.connect_platform_app WHERE name IS NOT NULL AND name <> '' ORDER BY name",
                    String.class));
        } catch (Exception ignored) {
            // 表尚未初始化时返回空列表
        }
        List<String> distinct = values.stream().distinct().toList();
        return AjaxResult.success(distinct);
    }

    /* ============================ 作业批量导入导出 ============================ */

    @PostMapping("/connect/jobs/exportBatch")
    public AjaxResult exportJobs(@RequestBody(required = false) List<Object> ids) {
        List<Map<String, Object>> rows = new ArrayList<>();
        if (ids != null) {
            for (Object item : ids) {
                long id = longVal(item, 0);
                if (id == 0) {
                    continue;
                }
                try {
                    rows.add(store.get("jobs", id));
                } catch (Exception ignored) {
                    // 任务已删除时跳过
                }
            }
        }
        return AjaxResult.success(rows);
    }

    @PostMapping("/connect/jobs/importBatch")
    public AjaxResult importJobs(@RequestBody(required = false) Map<String, Object> body) {
        Object jobsRaw = body == null ? null : body.get("jobs");
        if (!(jobsRaw instanceof List<?> list)) {
            return AjaxResult.error("导入内容为空");
        }
        int created = 0;
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> map)) {
                continue;
            }
            Map<String, Object> row = castMap(map);
            row.remove("id");
            row.remove("create_time");
            row.remove("update_time");
            store.create("jobs", row);
            created++;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("created", created);
        return AjaxResult.success(result);
    }

    /* ============================ 内部方法 ============================ */

    private AjaxResult listConfigRows(long bridgeId, String type) {
        Map<String, Object> row = findConfig(bridgeId, type);
        List<Map<String, Object>> rows = new ArrayList<>();
        if (row != null) {
            rows.add(toConfigDto(row));
        }
        return AjaxResult.success(TableDataInfo.of(rows, rows.size()));
    }

    private AjaxResult singleConfig(long bridgeId, String type) {
        Map<String, Object> row = findConfig(bridgeId, type);
        return AjaxResult.success(row == null ? new LinkedHashMap<>() : toConfigDto(row));
    }

    private AjaxResult queryConfig(Map<String, Object> body) {
        long id = longVal(body == null ? null : body.get("id"), 0);
        if (id == 0) {
            return AjaxResult.error("标识异常，返回空值");
        }
        return AjaxResult.success(toConfigDto(store.get(CONFIG_TABLE, id)));
    }

    private AjaxResult removeConfig(Map<String, Object> body) {
        long id = longVal(body == null ? null : body.get("id"), 0);
        if (id > 0) {
            store.delete(CONFIG_TABLE, id);
        }
        return AjaxResult.success();
    }

    private AjaxResult saveConfig(Map<String, Object> body, String type, Long bridgeId) {
        long id = longVal(body.get("id"), 0);
        Map<String, Object> payload = new LinkedHashMap<>(body);
        payload.remove("id");
        payload.remove("pageNum");
        payload.remove("pageSize");
        String json;
        try {
            json = objectMapper.writeValueAsString(payload);
        } catch (Exception error) {
            return AjaxResult.error("配置序列化失败：" + error.getMessage());
        }
        return AjaxResult.success(saveRawConfig(bridgeId == null ? 0 : bridgeId, type, json, id));
    }

    private Map<String, Object> saveRawConfig(long bridgeId, String type, String json, Long id) {
        Map<String, Object> row;
        if (id != null && id > 0) {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("config_json", json);
            row = store.update(CONFIG_TABLE, id, values);
        } else {
            Map<String, Object> existing = bridgeId > 0 ? findConfig(bridgeId, type) : null;
            if (existing != null) {
                Map<String, Object> values = new LinkedHashMap<>();
                values.put("config_json", json);
                row = store.update(CONFIG_TABLE, longVal(existing.get("id"), 0), values);
            } else {
                Map<String, Object> values = new LinkedHashMap<>();
                values.put("bridge_id", bridgeId);
                values.put("config_type", type);
                values.put("config_json", json);
                row = store.create(CONFIG_TABLE, values);
            }
        }
        return toConfigDto(row);
    }

    private Map<String, Object> findConfig(long bridgeId, String type) {
        if (bridgeId <= 0) {
            return null;
        }
        return store.findFirst(CONFIG_TABLE, Map.of("bridge_id", bridgeId, "config_type", type));
    }

    private Map<String, Object> configData(long bridgeId, String type) {
        Map<String, Object> row = findConfig(bridgeId, type);
        return row == null ? new LinkedHashMap<>() : toConfigDto(row);
    }

    private Map<String, Object> toConfigDto(Map<String, Object> row) {
        Map<String, Object> dto = new LinkedHashMap<>();
        if (row == null) {
            return dto;
        }
        Object id = row.get("id");
        dto.put("id", id);
        Map<String, Object> parsed = parseJsonMap(row.get("config_json"));
        dto.putAll(parsed);
        dto.put("id", id);
        return dto;
    }

    private Map<String, Object> safeBridge(long bridgeId) {
        try {
            return store.get("bridges", bridgeId);
        } catch (Exception ignored) {
            return null;
        }
    }

    private AjaxResult runSql(Map<String, Object> body) {
        long connectionId = longVal(body.get("connectionId"), 0);
        String sqlText = str(body.get("sqlText"));
        Map<String, Object> result = new LinkedHashMap<>();
        if (connectionId == 0 || sqlText == null || sqlText.isBlank()) {
            result.put("success", false);
            result.put("message", "数据源或 SQL 为空");
            return AjaxResult.success(result);
        }
        try {
            Map<String, Object> connection = store.get("connections", connectionId);
            DriverManager.setLoginTimeout(10);
            try (Connection conn = DriverManager.getConnection(jdbcUrl(connection),
                    str(connection.get("username")), str(connection.get("password")));
                 Statement statement = conn.createStatement()) {
                statement.setMaxRows(500);
                String trimmed = sqlText.trim().toLowerCase();
                if (trimmed.startsWith("select") || trimmed.startsWith("with") || trimmed.startsWith("exec")) {
                    try (ResultSet rs = statement.executeQuery(sqlText)) {
                        ResultSetMetaData meta = rs.getMetaData();
                        int count = meta.getColumnCount();
                        List<String> columns = new ArrayList<>();
                        for (int i = 1; i <= count; i++) {
                            columns.add(meta.getColumnLabel(i));
                        }
                        List<Map<String, Object>> rows = new ArrayList<>();
                        while (rs.next()) {
                            Map<String, Object> row = new LinkedHashMap<>();
                            for (int i = 1; i <= count; i++) {
                                row.put(meta.getColumnLabel(i), rs.getObject(i));
                            }
                            rows.add(row);
                        }
                        result.put("success", true);
                        result.put("columns", columns);
                        result.put("rows", rows);
                        result.put("total", rows.size());
                    }
                } else {
                    int affected = statement.executeUpdate(sqlText);
                    result.put("success", true);
                    result.put("affected", affected);
                }
            }
        } catch (Exception error) {
            result.put("success", false);
            result.put("message", rootMessage(error));
        }
        return AjaxResult.success(result);
    }

    private AjaxResult httpTest(Map<String, Object> body) {
        Map<String, Object> result = new LinkedHashMap<>();
        String url = str(body.get("url"));
        if (url == null || url.isBlank()) {
            result.put("success", false);
            result.put("message", "接口地址为空");
            return AjaxResult.success(result);
        }
        String method = str(body.get("method"));
        if (method == null || method.isBlank()) {
            method = "GET";
        }
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(20));
            Map<String, Object> headers = parseJsonMap(body.get("headers"));
            headers.forEach((k, v) -> builder.header(k, String.valueOf(v)));
            String bodyText = body.get("body") instanceof String text ? text : null;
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

    private String jdbcUrl(Map<String, Object> connection) {
        String dbType = str(connection.get("db_type"));
        String host = str(connection.get("host"));
        String database = str(connection.get("database"));
        String port = str(connection.get("port"));
        if (dbType != null && dbType.toLowerCase().contains("mysql")) {
            return "jdbc:mysql://" + host + ":" + (port == null || port.isBlank() ? "3306" : port) + "/" + database
                    + "?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true";
        }
        String instance = str(connection.get("instance"));
        return "jdbc:sqlserver://" + host + ":" + (port == null || port.isBlank() ? "1433" : port)
                + ";databaseName=" + database + ";encrypt=true;trustServerCertificate=true"
                + (instance == null || instance.isBlank() ? "" : ";instanceName=" + instance);
    }

    private Map<String, Object> parseJsonMap(Object value) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (value == null) {
            return out;
        }
        if (value instanceof Map<?, ?> map) {
            return castMap(map);
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) {
            return out;
        }
        try {
            Map<?, ?> parsed = objectMapper.readValue(text, Map.class);
            return castMap(parsed);
        } catch (Exception ignored) {
            return out;
        }
    }

    private Map<String, Object> castMap(Map<?, ?> map) {
        Map<String, Object> out = new LinkedHashMap<>();
        map.forEach((k, v) -> out.put(String.valueOf(k), v));
        return out;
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

    private static String rootMessage(Exception error) {
        Throwable current = error;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }
}
