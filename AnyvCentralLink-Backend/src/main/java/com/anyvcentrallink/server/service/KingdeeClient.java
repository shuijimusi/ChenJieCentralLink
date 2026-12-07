package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.entity.DataConnectionEntity;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 金蝶云星空 WebAPI 客户端（走开放接口，不碰物理表）。
 * <p>
 * 覆盖星空 V7/V8/V9（公有云与私有云同一套 WebAPI）：登录用账套ID + 集成用户 + 应用ID/密钥，
 * 元数据用 QueryBusinessInfo，取数用 ExecuteBillQuery，表单目录用 BOS_OBJECTTYPE。
 * 星辰/EAS 是不同协议，这里只做版本识别与明确提示，不伪造实现。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class KingdeeClient {

    private static final String LOGIN = "Kingdee.BOS.WebApi.ServicesStub.AuthService.LoginByAppSecret.common.kdsvc";
    private static final String QUERY = "Kingdee.BOS.WebApi.ServicesStub.DynamicFormService.ExecuteBillQuery.common.kdsvc";
    private static final String META = "Kingdee.BOS.WebApi.ServicesStub.DynamicFormService.QueryBusinessInfo.common.kdsvc";
    private static final String CATALOG_FORM = "BOS_OBJECTTYPE";

    private final ObjectMapper objectMapper;

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private record Session(String cookie, long loginAt) {
    }

    private final Map<String, Session> sessions = new ConcurrentHashMap<>();

    /* ------------------------------ 配置 ------------------------------ */

    public record Config(String product, String serverUrl, String acctId, String username,
                         String appId, String appSecret, int lcid, int orgNum) {
    }

    public Config config(DataConnectionEntity conn) {
        String json = conn == null || conn.getConfigJson() == null ? "{}" : conn.getConfigJson();
        JsonNode node;
        try {
            node = objectMapper.readTree(json);
        } catch (Exception e) {
            node = objectMapper.createObjectNode();
        }
        String product = text(node, "product", "k3cloud");
        String serverUrl = text(node, "serverUrl", conn == null || conn.getHost() == null ? "" : conn.getHost());
        String acctId = text(node, "acctId", conn == null ? "" : conn.getAccountSetCode());
        String username = text(node, "username", conn == null ? "" : conn.getUsername());
        String appId = text(node, "appId", "");
        // 密钥只写不读：优先取密码列，历史配置里的 appSecret 作为兼容回退
        String appSecret = conn == null || conn.getPassword() == null ? "" : conn.getPassword();
        if (appSecret.isBlank()) {
            appSecret = text(node, "appSecret", "");
        }
        int lcid = node.path("lcid").asInt(2052);
        int orgNum = node.path("orgNum").asInt(0);
        return new Config(product, serverUrl, acctId, username, appId, appSecret, lcid, orgNum);
    }

    public void saveConfig(DataConnectionEntity conn, Map<String, Object> body) {
        ObjectNode node = objectMapper.createObjectNode();
        try {
            if (conn.getConfigJson() != null && !conn.getConfigJson().isBlank()) {
                node = (ObjectNode) objectMapper.readTree(conn.getConfigJson());
            }
        } catch (Exception ignored) {
            // 旧配置不是 JSON 时重建
        }
        // 密钥不再落在配置 JSON 里，统一进 password 列（不返回前端）
        node.remove("appSecret");
        for (String key : List.of("product", "serverUrl", "acctId", "username", "appId")) {
            Object value = body.get(key);
            if (value != null && !isMasked(String.valueOf(value))) {
                node.put(key, String.valueOf(value));
            }
        }
        if (body.get("lcid") != null) {
            node.put("lcid", Integer.parseInt(String.valueOf(body.get("lcid"))));
        }
        if (body.get("orgNum") != null) {
            node.put("orgNum", Integer.parseInt(String.valueOf(body.get("orgNum"))));
        }
        String secret = body.get("appSecret") == null ? "" : String.valueOf(body.get("appSecret"));
        if (!secret.isBlank() && !isMasked(secret)) {
            conn.setPassword(secret);
        }
        try {
            conn.setConfigJson(objectMapper.writeValueAsString(node));
        } catch (Exception e) {
            throw new IllegalArgumentException("金蝶连接配置保存失败：" + e.getMessage());
        }
    }

    private boolean isMasked(String value) {
        String text = value == null ? "" : value.trim();
        return text.equals("********") || text.equals("......") || text.equals("******");
    }

    /* ------------------------------ 登录 ------------------------------ */

    public boolean test(DataConnectionEntity conn) {
        login(conn, true);
        return true;
    }

    /** 配置变更后丢弃缓存的登录态，下次调用重新登录。 */
    public void invalidate(String connectionId) {
        if (connectionId != null) {
            sessions.remove(connectionId);
        }
    }

    private String login(DataConnectionEntity conn, boolean force) {
        Config cfg = config(conn);
        if (!"k3cloud".equalsIgnoreCase(cfg.product())) {
            throw new IllegalArgumentException(productMessage(cfg.product()));
        }
        if (cfg.serverUrl().isBlank() || cfg.acctId().isBlank() || cfg.username().isBlank()
                || cfg.appId().isBlank() || cfg.appSecret().isBlank()) {
            throw new IllegalArgumentException("金蝶连接不完整：需要服务地址、账套ID、集成用户、应用ID、应用密钥");
        }
        Session cached = sessions.get(conn.getId());
        if (!force && cached != null && System.currentTimeMillis() - cached.loginAt() < 20 * 60 * 1000L) {
            return cached.cookie();
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("acctID", cfg.acctId());
        body.put("username", cfg.username());
        body.put("appId", cfg.appId());
        body.put("appSecret", cfg.appSecret());
        body.put("lcid", cfg.lcid());
        HttpResponse<String> response = post(cfg, LOGIN, body, null);
        String cookie = "";
        for (String header : response.headers().allValues("set-cookie")) {
            if (header.toLowerCase().startsWith("kdservice-sessionid=")) {
                cookie = header.split(";", 2)[0];
            }
        }
        boolean ok;
        try {
            JsonNode node = objectMapper.readTree(response.body());
            ok = node.path("LoginResultType").asInt(0) == 1
                    || node.path("Result").path("ResponseStatus").path("IsSuccess").asBoolean(false);
            if (!ok) {
                String message = node.path("Message").asText("");
                if (message.isBlank()) {
                    message = node.path("Result").path("ResponseStatus").path("Errors").path(0)
                            .path("Message").asText("");
                }
                throw new IllegalArgumentException("金蝶登录失败：" + (message.isBlank()
                        ? trim(response.body()) : message));
            }
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("金蝶登录返回无法解析：" + trim(response.body()));
        }
        sessions.put(conn.getId(), new Session(cookie, System.currentTimeMillis()));
        return cookie;
    }

    /* ------------------------------ 表单目录 ------------------------------ */

    /** BOS_OBJECTTYPE 枚举表单目录：每项 [formId, 中文名]。 */
    public List<String[]> listForms(DataConnectionEntity conn, int maxRows) {
        List<String[]> rows = new ArrayList<>();
        int page = 2000;
        int offset = 0;
        while (rows.size() < maxRows) {
            List<List<Object>> pageRows = query(conn, CATALOG_FORM, "FID,FNAME", "",
                    "FID ASC", offset, page);
            if (pageRows.isEmpty()) {
                break;
            }
            for (List<Object> item : pageRows) {
                if (item.size() < 2) {
                    continue;
                }
                String formId = String.valueOf(item.get(0) == null ? "" : item.get(0)).trim();
                String name = mlText(item.get(1));
                if (formId.isBlank()) {
                    continue;
                }
                rows.add(new String[]{formId, name});
            }
            if (pageRows.size() < page) {
                break;
            }
            offset += page;
        }
        return rows;
    }

    /* ------------------------------ 元数据 ------------------------------ */

    /** QueryBusinessInfo：字段清单（标识、中文名、类型、外键目标表单）。 */
    public List<Map<String, Object>> fields(DataConnectionEntity conn, String formId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("FormId", formId);
        HttpResponse<String> response = post(config(conn), META, body, login(conn, false));
        JsonNode root = parse(response.body());
        JsonNode result = root.path("Result").path("ResponseStatus");
        if (!result.path("IsSuccess").asBoolean(true)) {
            throw new IllegalArgumentException("金蝶取元数据失败：" + firstError(result));
        }
        List<Map<String, Object>> fields = new ArrayList<>();
        JsonNode entries = root.path("Result").path("NeedReturnData").path("Entrys");
        for (JsonNode entry : entries) {
            for (JsonNode field : entry.path("Fields")) {
                String key = field.path("Key").asText("");
                if (key.isBlank()) {
                    continue;
                }
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("key", key);
                item.put("name", mlTextNode(field.path("Name")));
                item.put("type", field.path("FieldType").asText(""));
                item.put("lookup", field.path("LookUpObjectFormId").asText(""));
                item.put("property", field.path("PropertyName").asText(""));
                fields.add(item);
            }
        }
        return fields;
    }

    /* ------------------------------ 取数 ------------------------------ */

    /** ExecuteBillQuery：一页最多 2000 行，StartRow 翻页。 */
    public List<List<Object>> query(DataConnectionEntity conn, String formId, String fieldKeys,
                                    String filter, String order, int startRow, int limit) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("FormId", formId);
        body.put("FieldKeys", fieldKeys);
        body.put("FilterString", filter == null ? "" : filter);
        body.put("OrderString", order == null ? "" : order);
        body.put("TopRowCount", 0);
        body.put("StartRow", Math.max(startRow, 0));
        body.put("Limit", Math.max(1, Math.min(limit, 2000)));
        HttpResponse<String> response = post(config(conn), QUERY, body, login(conn, false));
        return parseRows(response.body());
    }

    /* ------------------------------ HTTP ------------------------------ */

    private HttpResponse<String> post(Config cfg, String service, Object body, String cookie) {
        String base = baseUrl(cfg.serverUrl());
        String url = base + "/" + service;
        String json;
        try {
            Map<String, Object> wrapper = new LinkedHashMap<>();
            wrapper.put("data", body);
            json = objectMapper.writeValueAsString(wrapper);
        } catch (Exception e) {
            throw new IllegalArgumentException("金蝶请求序列化失败：" + e.getMessage());
        }
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(60))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
        if (cookie != null && !cookie.isBlank()) {
            builder.header("Cookie", cookie);
        }
        try {
            HttpResponse<String> response = http.send(builder.build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) {
                throw new IllegalArgumentException("金蝶接口 HTTP " + response.statusCode()
                        + "（" + service + "）：" + trim(response.body()));
            }
            return response;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("金蝶接口不可达（" + url + "）：" + e.getMessage());
        }
    }

    private String baseUrl(String serverUrl) {
        String value = serverUrl == null ? "" : serverUrl.trim().replaceAll("/+$", "");
        if (value.toLowerCase().endsWith("/k3cloud")) {
            return value;
        }
        if (value.contains("/K3Cloud/")) {
            return value.substring(0, value.indexOf("/K3Cloud/"));
        }
        return value + "/K3Cloud";
    }

    private JsonNode parse(String body) {
        try {
            return objectMapper.readTree(body);
        } catch (Exception e) {
            throw new IllegalArgumentException("金蝶返回不是合法 JSON：" + trim(body));
        }
    }

    /** ExecuteBillQuery 返回：成功是二维数组；失败是带 ResponseStatus 的对象。 */
    private List<List<Object>> parseRows(String body) {
        JsonNode root = parse(body);
        if (root.isArray()) {
            List<List<Object>> rows = new ArrayList<>();
            for (JsonNode row : root) {
                List<Object> values = new ArrayList<>();
                for (JsonNode cell : row) {
                    values.add(cell.isNull() ? null : cell.asText());
                }
                rows.add(values);
            }
            return rows;
        }
        JsonNode status = root.path("Result").path("ResponseStatus");
        if (!status.path("IsSuccess").asBoolean(true)) {
            throw new IllegalArgumentException("金蝶取数失败：" + firstError(status));
        }
        JsonNode data = root.path("Result").path("NeedReturnData");
        if (data.isArray()) {
            List<List<Object>> rows = new ArrayList<>();
            for (JsonNode row : data) {
                List<Object> values = new ArrayList<>();
                for (JsonNode cell : row) {
                    values.add(cell.isNull() ? null : cell.asText());
                }
                rows.add(values);
            }
            return rows;
        }
        return List.of();
    }

    private String firstError(JsonNode status) {
        JsonNode errors = status.path("Errors");
        if (errors.isArray() && !errors.isEmpty()) {
            String message = errors.get(0).path("Message").asText("");
            if (!message.isBlank()) {
                return message;
            }
        }
        return "未知错误";
    }

    private String productMessage(String product) {
        String value = product == null ? "" : product.toLowerCase();
        if (value.contains("kis")) {
            return "KIS 专业版/旗舰版没有开放 WebAPI，请改用「数据库连接」直连数据库取数";
        }
        if (value.contains("cosmic") || value.contains("star") || value.contains("星辰")) {
            return "金蝶云星辰走开放平台 OpenAPI，当前版本暂未接入；请先使用星空 WebAPI 连接";
        }
        if (value.contains("eas")) {
            return "EAS 走 WebService，当前版本暂未接入；请先使用星空 WebAPI 连接";
        }
        return "暂不支持的金蝶版本：" + product;
    }

    /* ------------------------------ 工具 ------------------------------ */

    private String text(JsonNode node, String key, String fallback) {
        return node.hasNonNull(key) && !node.path(key).asText("").isBlank()
                ? node.path(key).asText("").trim() : (fallback == null ? "" : fallback.trim());
    }

    /** 多语言字段：可能是字符串、数组或对象，统一取中文值。 */
    private String mlText(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof String text) {
            return text;
        }
        try {
            return mlTextNode(objectMapper.valueToTree(value));
        } catch (Exception e) {
            return String.valueOf(value);
        }
    }

    private String mlTextNode(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return "";
        }
        if (node.isTextual()) {
            return node.asText();
        }
        if (node.isArray()) {
            for (JsonNode item : node) {
                String value = mlTextNode(item);
                if (!value.isBlank()) {
                    return value;
                }
            }
            return "";
        }
        if (node.isObject()) {
            for (String key : List.of("Value", "value", "Name", "name", "Text")) {
                if (node.hasNonNull(key)) {
                    return node.path(key).asText("");
                }
            }
        }
        return node.asText("");
    }

    private String trim(String value) {
        String text = value == null ? "" : value.replaceAll("\\s+", " ").trim();
        return text.length() > 300 ? text.substring(0, 300) + "..." : text;
    }
}
