package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.entity.McpToolEntity;
import com.anyvcentrallink.server.repository.McpToolRepository;
import com.anyvcentrallink.server.service.DataPermissionService;
import com.anyvcentrallink.server.service.McpApiKeyService;
import com.anyvcentrallink.server.service.McpService;
import com.anyvcentrallink.server.service.UserProvisionService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * MCP 服务唯一入口：/mcp?UserName=&Name=
 * <p>
 * 全平台只有一个 MCP 端点，走 JSON-RPC 2.0（initialize / tools/list / tools/call）。
 * 工具的发布与取消只决定客户端连接时是否可见、是否可调用，不再为每个工具单独暴露地址。
 */
@Slf4j
@RestController
@RequestMapping("/mcp")
@RequiredArgsConstructor
public class McpRuntimeController {

    private static final String PROTOCOL_VERSION = "2025-06-18";

    private final McpService mcpService;
    private final McpToolRepository toolRepository;
    private final ObjectMapper objectMapper;
    private final DataPermissionService permissionService;
    private final McpApiKeyService mcpApiKeyService;
    private final UserProvisionService userProvisionService;

    /** 平台自查用：返回当前已发布工具的目录（不参与 MCP 协议，仍要求 ApiKey）。 */
    @GetMapping
    public List<Map<String, Object>> catalog(@RequestHeader(name = "ApiKey", required = false) String apiKey) {
        mcpApiKeyService.validate(apiKey);
        return publishedTools();
    }

    @PostMapping
    public ResponseEntity<Object> rpc(@RequestBody(required = false) JsonNode body,
                                      @RequestHeader(name = "ApiKey", required = false) String apiKey,
                                      @RequestParam(name = "UserName", required = false) String userName,
                                      @RequestParam(name = "Name", required = false) String name,
                                      @RequestParam(name = "AccountSet", required = false) String accountSet,
                                      @RequestParam(name = "sessionId", required = false) String sessionId) {
        mcpApiKeyService.validate(apiKey);
        if (body == null || body.isNull() || !body.isObject()) {
            return ResponseEntity.ok(error(null, -32600, "Invalid Request"));
        }
        boolean hasId = body.hasNonNull("id");
        Object id = hasId ? objectMapper.convertValue(body.get("id"), Object.class) : null;
        String method = body.path("method").asText("");
        JsonNode params = body.path("params");
        if (method.isBlank()) {
            return ResponseEntity.ok(error(id, -32600, "Invalid Request"));
        }
        // MCP 通知（如 notifications/initialized）不需要返回结果
        if (!hasId) {
            return ResponseEntity.accepted().build();
        }
        try {
            return ResponseEntity.ok(dispatch(id, method, params, userName, name, sessionId, accountSet));
        } catch (ResponseStatusException e) {
            return ResponseEntity.ok(error(id, -32602, e.getReason()));
        } catch (Exception e) {
            log.warn("MCP 调用失败 {}: {}", method, e.getMessage());
            return ResponseEntity.ok(error(id, -32603, e.getMessage() == null ? "内部错误" : e.getMessage()));
        }
    }

    private Map<String, Object> dispatch(Object id, String method, JsonNode params,
                                         String userName, String name, String sessionId,
                                         String accountSet) throws Exception {
        switch (method) {
            case "initialize":
                Map<String, Object> info = new LinkedHashMap<>();
                info.put("protocolVersion", PROTOCOL_VERSION);
                info.put("capabilities", Map.of("tools", Map.of("listChanged", false)));
                info.put("serverInfo", Map.of("name", "AnyvCentralLink", "version", "1.0.0"));
                info.put("instructions", "数据中台 MCP 服务（两个取数工具）："
                        + "① search_datasheets（skillName + keyword 必传）先定位表：技能命中直接返回该技能的最优表集、"
                        + "全字段与一层关系，并把 pkl 批量落到会话目录；未命中按关键词返回前 5 张表。"
                        + "关键词请写成「连接名+别名」（如 高米采购明细），连接名必须参与，避免多账套选错表。"
                        + "② fetch_table_data（table + scriptDir）单表整表落盘，返回「连接名+别名.pkl」路径与读取方式，"
                        + "不做条件筛选，筛选/汇总在智能体自己的脚本里用 pandas 完成。"
                        + "scriptDir 必须位于 MCP 参数配置的脚本根目录下；技能外的表带 reason 再调 search_datasheets 可补进技能。"
                        + "返回数据已按字段权限裁剪。");
                return result(id, info);
            case "ping":
                return result(id, Map.of());
            case "tools/list":
                mcpService.validateUserParams(userName, name);
                return result(id, Map.of("tools", publishedTools()));
            case "resources/list":
                return result(id, Map.of("resources", List.of()));
            case "prompts/list":
                return result(id, Map.of("prompts", List.of()));
            case "tools/call":
                return callTool(id, params, userName, name, sessionId, accountSet);
            default:
                return errorBody(id, -32601, "Method not found: " + method);
        }
    }

    private Map<String, Object> callTool(Object id, JsonNode params,
                                         String userName, String name, String sessionId,
                                         String accountSet) throws Exception {
        mcpService.validateUserParams(userName, name);
        String toolName = params.path("name").asText("");
        if (toolName.isBlank()) {
            return errorBody(id, -32602, "缺少工具名称");
        }
        JsonNode arguments = params.path("arguments");
        Map<String, Object> args = arguments.isObject()
                ? objectMapper.convertValue(arguments, new TypeReference<Map<String, Object>>() { })
                : new LinkedHashMap<>();
        // 账套：URL 上的 AccountSet 作为该连接的默认账套，工具入参显式传入时优先
        if (accountSet != null && !accountSet.isBlank() && !args.containsKey("accountSet")) {
            args.put("accountSet", accountSet.trim());
        }
        Object data;
        try {
            data = mcpService.invoke(toolName, args, userName, name, sessionId);
        } catch (ResponseStatusException e) {
            Map<String, Object> content = new LinkedHashMap<>();
            content.put("content", List.of(Map.of("type", "text", "text", String.valueOf(e.getReason()))));
            content.put("isError", true);
            return result(id, content);
        }
        Map<String, Object> content = new LinkedHashMap<>();
        Object filtered = applyFieldPermissions(data, userName, args);
        String text = filtered instanceof String value ? value : objectMapper.writeValueAsString(filtered);
        content.put("content", List.of(Map.of("type", "text", "text", text)));
        content.put("isError", false);
        // 请求成功即落地用户：不存在新增，存在按本次信息更新
        userProvisionService.touch(userName, name, "", "");
        return result(id, content);
    }

    /**
     * 与应用同一套字段权限：工具返回前按「库 + 表」的字段权限规则剔除不可见列。
     * system 工具已自行过滤，这里再兜底一次（幂等）；python 工具返回的 rows 也会被裁剪。
     */
    @SuppressWarnings("unchecked")
    private Object applyFieldPermissions(Object data, String userName, Map<String, Object> args) {
        if (!(data instanceof Map<?, ?> raw)) {
            return data;
        }
        Object rowsValue = raw.get("rows");
        if (!(rowsValue instanceof List<?> rows) || rows.isEmpty()) {
            return data;
        }
        String database = firstText(raw.get("database"), args.get("database"));
        String table = firstText(raw.get("table"), args.get("table"));
        if (database == null || table == null) {
            return data;
        }
        Map<String, Set<String>> rules = permissionService.rulesFor(database, table);
        if (rules.isEmpty()) {
            return data;
        }
        Set<String> roles = permissionService.resolveRoles(userName);
        Set<String> columns = new LinkedHashSet<>();
        for (Object row : rows) {
            if (row instanceof Map<?, ?> map) {
                for (Object key : map.keySet()) {
                    columns.add(String.valueOf(key));
                }
            }
        }
        Set<String> hidden = new LinkedHashSet<>();
        for (String column : columns) {
            Set<String> allowed = rules.get(column.toLowerCase(Locale.ROOT));
            if (allowed != null && !allowed.isEmpty() && Collections.disjoint(allowed, roles)) {
                hidden.add(column);
            }
        }
        if (hidden.isEmpty()) {
            return data;
        }
        List<Map<String, Object>> filteredRows = new ArrayList<>();
        for (Object row : rows) {
            if (!(row instanceof Map<?, ?> map)) {
                continue;
            }
            Map<String, Object> copy = new LinkedHashMap<>();
            map.forEach((key, value) -> {
                String name = String.valueOf(key);
                if (!hidden.contains(name)) {
                    copy.put(name, value);
                }
            });
            filteredRows.add(copy);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        raw.forEach((key, value) -> result.put(String.valueOf(key), value));
        result.put("rows", filteredRows);
        Set<String> allHidden = new LinkedHashSet<>(hidden);
        if (raw.get("hiddenFields") instanceof List<?> existing) {
            for (Object item : existing) {
                allHidden.add(String.valueOf(item));
            }
        }
        result.put("hiddenFields", new ArrayList<>(allHidden));
        if (raw.get("columns") instanceof List<?> columnList) {
            List<Object> kept = new ArrayList<>();
            for (Object column : columnList) {
                if (column instanceof Map<?, ?> map && hidden.contains(String.valueOf(map.get("name")))) {
                    continue;
                }
                kept.add(column);
            }
            result.put("columns", kept);
        }
        return result;
    }

    private String firstText(Object primary, Object fallback) {
        if (primary != null && !String.valueOf(primary).isBlank()) {
            return String.valueOf(primary);
        }
        if (fallback != null && !String.valueOf(fallback).isBlank()) {
            return String.valueOf(fallback);
        }
        return null;
    }

    private List<Map<String, Object>> publishedTools() {
        return toolRepository.findAll().stream()
                .filter(tool -> "published".equalsIgnoreCase(tool.getStatus()))
                .map(tool -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("name", tool.getToolName());
                    item.put("title", tool.getName());
                    item.put("description", tool.getDescription() == null ? "" : tool.getDescription());
                    item.put("inputSchema", jsonSchema(tool.getInputSchema()));
                    item.put("systemTool", tool.getSystemTool());
                    item.put("endpoint", mcpService.fillEndpoint(tool).getEndpoint());
                    return item;
                })
                .toList();
    }

    /** 把简化的入参定义（数组）转成 MCP 客户端要求的 JSON Schema。 */
    private Map<String, Object> jsonSchema(String raw) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        Map<String, Object> properties = new LinkedHashMap<>();
        List<String> required = new ArrayList<>();
        try {
            JsonNode node = objectMapper.readTree(raw == null || raw.isBlank() ? "[]" : raw);
            if (node.isArray()) {
                for (JsonNode field : node) {
                    String fieldName = field.path("name").asText("");
                    if (fieldName.isBlank()) {
                        continue;
                    }
                    Map<String, Object> property = new LinkedHashMap<>();
                    String type = field.path("type").asText("string");
                    property.put("type", type);
                    String description = field.path("description").asText("");
                    if (!description.isBlank()) {
                        property.put("description", description);
                    }
                    properties.put(fieldName, property);
                    if (field.path("required").asBoolean(false)) {
                        required.add(fieldName);
                    }
                }
            }
        } catch (Exception ignored) {
            // 入参定义不合法时返回空对象 Schema，不阻断工具列表
        }
        schema.put("properties", properties);
        schema.put("required", required);
        return schema;
    }

    private Map<String, Object> result(Object id, Object value) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("jsonrpc", "2.0");
        response.put("id", id);
        response.put("result", value);
        return response;
    }

    private ResponseEntity<Object> error(Object id, int code, String message) {
        return ResponseEntity.ok(errorBody(id, code, message));
    }

    private Map<String, Object> errorBody(Object id, int code, String message) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("jsonrpc", "2.0");
        response.put("id", id);
        response.put("error", Map.of("code", code, "message", message));
        return response;
    }
}
