package com.anyvcentrallink.server.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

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

/**
 * 企业门户 API 客户端：账密换 Token、读取门户条目、新建/更新外链。
 * 只提供读、建、改三类操作，刻意不实现删除，避免任何调用链误删门户条目。
 */
@Service
@RequiredArgsConstructor
public class PortalClient {

    /** 企业门户连接参数：baseUrl 形如 http://1.2.3.4:8186（不带路由）。 */
    public record PortalConfig(String baseUrl, String username, String password,
                               String publishBaseUrl, int folderId, int timeoutSeconds) {
    }

    public record PortalItem(long id, String name, String pcSrc, String mobileSrc, String note) {
    }

    private final ObjectMapper objectMapper;

    public String login(PortalConfig config) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("username", config.username());
        body.put("password", config.password());
        JsonNode response = send(config, "POST", "/api/fdc/auth/account/login/", null, body, true);
        String token = response.path("token").asText("");
        if (token.isBlank()) {
            throw new IllegalStateException("企业门户登录失败：返回中没有 token");
        }
        return token;
    }

    /** 读取全部门户条目（外链 / 报表 / 首页都在这个列表里）。 */
    public List<PortalItem> listItems(PortalConfig config, String token) {
        List<PortalItem> items = new ArrayList<>();
        String next = "/api/fdc/data/portal/?page=1&count=200";
        int pages = 0;
        while (next != null && !next.isBlank() && pages < 20) {
            JsonNode response = send(config, "GET", next, token, null, false);
            JsonNode results = response.isArray() ? response : response.path("results");
            if (results.isArray()) {
                results.forEach(node -> items.add(toItem(node)));
            }
            JsonNode nextNode = response.path("next");
            next = nextNode.isNull() || nextNode.isMissingNode() ? null : nextNode.asText("");
            pages++;
        }
        return items;
    }

    public JsonNode detail(PortalConfig config, String token, long id) {
        return send(config, "GET", "/api/fdc/data/portal/" + id + "/", token, null, false);
    }

    public PortalItem create(PortalConfig config, String token, Map<String, Object> payload) {
        JsonNode response = send(config, "POST", "/api/fdc/data/portal/", token, payload, false);
        return toItem(response);
    }

    public PortalItem update(PortalConfig config, String token, long id, Map<String, Object> payload) {
        JsonNode response = send(config, "PATCH", "/api/fdc/data/portal/" + id + "/", token, payload, false);
        return toItem(response);
    }

    private PortalItem toItem(JsonNode node) {
        return new PortalItem(
                node.path("id").asLong(0),
                node.path("name").asText(""),
                node.path("pc_src").asText(""),
                node.path("mobile_src").asText(""),
                node.path("note").asText(""));
    }

    private JsonNode send(PortalConfig config, String method, String path, String token,
                          Object body, boolean login) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(config.baseUrl() + path))
                    .timeout(Duration.ofSeconds(Math.max(config.timeoutSeconds(), 5)))
                    .header("Accept", "application/json");
            if (token != null && !token.isBlank()) {
                builder.header("Authorization", "Token " + token);
            }
            if (body != null) {
                builder.header("Content-Type", "application/json");
                builder.method(method, HttpRequest.BodyPublishers.ofString(
                        objectMapper.writeValueAsString(body), StandardCharsets.UTF_8));
            } else {
                builder.method(method, HttpRequest.BodyPublishers.noBody());
            }
            HttpResponse<String> response = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(Math.max(config.timeoutSeconds(), 5)))
                    .build()
                    .send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            int status = response.statusCode();
            JsonNode json = parse(response.body());
            if (status < 200 || status >= 300) {
                throw new IllegalStateException((login ? "门户登录失败：" : "门户接口失败：")
                        + status + " " + errorText(json, response.body()));
            }
            return json;
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            String reason = e.getMessage();
            if (reason == null || reason.isBlank()) {
                reason = e.getClass().getSimpleName() + "（请检查门户地址、端口与网络连通性）";
            }
            throw new IllegalStateException("连接企业门户失败：" + reason, e);
        }
    }

    private JsonNode parse(String text) {
        try {
            return text == null || text.isBlank() ? objectMapper.createObjectNode() : objectMapper.readTree(text);
        } catch (Exception e) {
            return objectMapper.createObjectNode();
        }
    }

    private String errorText(JsonNode json, String raw) {
        if (json != null) {
            if (json.has("detail")) {
                return json.path("detail").asText("");
            }
            if (json.has("message")) {
                return json.path("message").asText("");
            }
            if (json.has("non_field_errors") && json.path("non_field_errors").isArray()) {
                return json.path("non_field_errors").get(0).asText("");
            }
        }
        String text = raw == null ? "" : raw.trim();
        return text.length() > 300 ? text.substring(0, 300) : text;
    }
}
