package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.AppEntity;
import com.anyvcentrallink.server.repository.AppRepository;
import com.anyvcentrallink.server.repository.SystemSettingRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * AI 应用发布：读取本机 HTML → 构建应用页 → 发布刷新 ApiKey → 同步企业门户外链。
 * 门户侧只做「有则更新、无则新建」，永不删除；htmlPath 直接读磁盘，不做文件上传。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AppPortalPublishService {

    private static final long MAX_HTML_BYTES = 5L * 1024 * 1024;
    private static final String APP_PUBLISH_PREFIX = "/app-publish/";

    private final AppRepository appRepository;
    private final SystemSettingRepository settingRepository;
    private final AppManifestService manifestService;
    private final AppPageBuilderService pageBuilder;
    private final ApiKeyService apiKeyService;
    private final PortalClient portalClient;
    private final ObjectMapper objectMapper;

    public Map<String, Object> publish(Map<String, Object> params) {
        String appId = text(params, "appId", "app_id");
        String appName = text(params, "appName", "app_name");
        String templateAppId = text(params, "templateAppId", "template_app_id");
        String htmlPath = text(params, "htmlPath", "html_path");
        String inlineHtml = text(params, "html");
        String resourceKey = text(params, "resourceKey", "resource_key");
        boolean keepPreviewData = bool(params, "keepPreviewData", "keep_preview_data");
        boolean syncPortal = has(params, "syncPortal", "sync_portal")
                ? bool(params, "syncPortal", "sync_portal") : true;
        boolean dryRun = bool(params, "dryRun", "dry_run");

        PortalClient.PortalConfig config = syncPortal ? portalConfig() : null;
        AppEntity app = resolveApp(appId, appName, templateAppId, dryRun);
        String html = readHtml(htmlPath, inlineHtml);

        Map<String, Object> built = pageBuilder.build(app.getId(), html, resourceKey, keepPreviewData);
        List<String> errors = stringList(built.get("errors"));
        if (!errors.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "页面校验未通过：" + String.join("；", errors));
        }
        String transformed = built.get("html") == null ? "" : String.valueOf(built.get("html"));
        if (transformed.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "页面构建结果为空");
        }

        String apiKey = app.getApiKey();
        if (!dryRun) {
            app.setHtmlContent(transformed);
            apiKey = publishApp(app);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ok", true);
        result.put("dryRun", dryRun);
        result.put("appId", app.getId());
        result.put("appName", app.getName());
        result.put("published", !dryRun);
        result.put("apiKey", dryRun && (apiKey == null || apiKey.isBlank()) ? "DRY_RUN_API_KEY" : apiKey);
        result.put("page", built);
        result.put("warnings", built.get("warnings"));

        if (!syncPortal) {
            result.put("portal", Map.of("synced", false, "reason", "syncPortal=false"));
            return result;
        }

        try {
            String token = portalClient.login(config);
            String publishUrl = config.publishBaseUrl() + APP_PUBLISH_PREFIX + app.getId();
            String matchName = appName.isBlank() ? app.getName() : appName;
            List<PortalClient.PortalItem> matches = new ArrayList<>();
            for (PortalClient.PortalItem item : portalClient.listItems(config, token)) {
                if (matchesApp(item, app.getId(), matchName)) {
                    matches.add(item);
                }
            }
            boolean create = matches.isEmpty();
            PortalClient.PortalItem existing = create ? null : matches.get(0);
            String finalName = existing != null && existing.name() != null && !existing.name().isBlank()
                    ? existing.name() : matchName;
            Map<String, Object> payload = payload(config, token, existing, app, finalName, publishUrl, apiKey, create);

            Map<String, Object> portalResult = new LinkedHashMap<>();
            portalResult.put("synced", true);
            portalResult.put("action", dryRun ? (create ? "would-create" : "would-update") : (create ? "created" : "updated"));
            portalResult.put("matched", matches.size());
            portalResult.put("url", publishUrl);
            portalResult.put("baseUrl", config.baseUrl());
            portalResult.put("payload", payload);
            if (!dryRun) {
                PortalClient.PortalItem saved = create
                        ? portalClient.create(config, token, payload)
                        : portalClient.update(config, token, existing.id(), payload);
                portalResult.put("id", saved.id());
                portalResult.put("name", saved.name());
            } else if (existing != null) {
                portalResult.put("id", existing.id());
                portalResult.put("name", existing.name());
            }
            result.put("portal", portalResult);
            return result;
        } catch (Exception e) {
            log.warn("门户同步失败 {}: {}", app.getId(), e.getMessage());
            String prefix = dryRun ? "门户同步预演失败：" : "应用已发布，但同步企业门户失败：";
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, prefix + e.getMessage());
        }
    }

    /** 发布应用：写入页面、校验配置、刷新 ApiKey。 */
    private String publishApp(AppEntity app) {
        if (app.getDatabaseName() == null || app.getDatabaseName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "发布前请先选择数据库");
        }
        if (app.getHtmlContent() == null || app.getHtmlContent().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "发布前请先准备页面内容");
        }
        if (app.getManifestJson() != null && !app.getManifestJson().isBlank()) {
            manifestService.validate(app, app.getManifestJson());
            app.setPublishedManifestJson(app.getManifestJson());
        }
        app.setStatus("published");
        app.setPublishedAt(TimeUtil.now());
        app.setApiKey(apiKeyService.generate());
        app.setApiKeyUpdatedAt(TimeUtil.now());
        app.setUpdatedAt(TimeUtil.now());
        appRepository.save(app);
        return app.getApiKey();
    }

    private Map<String, Object> payload(PortalClient.PortalConfig config, String token,
                                        PortalClient.PortalItem existing, AppEntity app,
                                        String name, String publishUrl, String apiKey, boolean create) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", name);
        payload.put("type", 4);
        payload.put("pc_src", publishUrl);
        payload.put("mobile_src", publishUrl);
        payload.put("pc_show", true);
        payload.put("mobile_show", true);
        payload.put("pc_name", name);
        payload.put("mobile_name", name);
        payload.put("parameter_passing_enabled", true);
        payload.put("link_parameters", linkParameters(existing, token, config, apiKey));
        payload.put("note", "AnyvCentralLink MCP 自动同步，应用ID " + app.getId() + "，请勿手工修改 ApiKey");
        if (create) {
            payload.put("folder", config.folderId());
        }
        return payload;
    }

    /** 保留门户已有参数，只覆盖我们负责的 5 个（ApiKey 使用最新发布值）。 */
    private List<Map<String, Object>> linkParameters(PortalClient.PortalItem existing, String token,
                                                     PortalClient.PortalConfig config, String apiKey) {
        Map<String, Map<String, Object>> byKey = new LinkedHashMap<>();
        if (existing != null && existing.id() > 0) {
            try {
                JsonNode detail = portalClient.detail(config, token, existing.id());
                JsonNode params = detail.path("link_parameters");
                if (params.isArray()) {
                    for (JsonNode node : params) {
                        String key = node.path("key").asText("");
                        if (key.isBlank()) {
                            continue;
                        }
                        Map<String, Object> item = new LinkedHashMap<>();
                        item.put("key", key);
                        item.put("value_type", node.path("value_type").asText("fixed"));
                        item.put("value", node.path("value").isNull() ? "" : node.path("value").asText(""));
                        byKey.put(key, item);
                    }
                }
            } catch (Exception e) {
                log.warn("读取门户外链参数失败 {}: {}", existing.id(), e.getMessage());
            }
        }
        byKey.put("UserName", dynamic("UserName", "system_username"));
        byKey.put("Name", dynamic("Name", "system_realname"));
        byKey.put("Department", dynamic("Department", "system_departments"));
        byKey.put("Role", dynamic("Role", "system_roles"));
        Map<String, Object> apiKeyParam = new LinkedHashMap<>();
        apiKeyParam.put("key", "ApiKey");
        apiKeyParam.put("value_type", "fixed");
        apiKeyParam.put("value", apiKey == null ? "" : apiKey);
        byKey.put("ApiKey", apiKeyParam);
        return new ArrayList<>(byKey.values());
    }

    private Map<String, Object> dynamic(String key, String value) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("key", key);
        item.put("value_type", "dynamic");
        item.put("value", value);
        return item;
    }

    private boolean matchesApp(PortalClient.PortalItem item, String appId, String name) {
        String marker = APP_PUBLISH_PREFIX + appId;
        String pc = item.pcSrc() == null ? "" : item.pcSrc();
        String mobile = item.mobileSrc() == null ? "" : item.mobileSrc();
        if (pc.contains(marker) || mobile.contains(marker)) {
            return true;
        }
        return name != null && !name.isBlank() && name.equals(item.name());
    }

    private AppEntity resolveApp(String appId, String appName, String templateAppId, boolean dryRun) {
        if (appId != null && !appId.isBlank()) {
            return appRepository.findById(appId.trim())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "应用不存在：" + appId));
        }
        if (dryRun) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "dryRun 需要传 appId（预览不新建应用）");
        }
        if (appName == null || appName.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "新建应用需要 appName");
        }
        if (templateAppId == null || templateAppId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "新建应用需要 templateAppId（复用其数据配置）");
        }
        AppEntity template = appRepository.findById(templateAppId.trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "模板应用不存在：" + templateAppId));
        String id = "app" + System.currentTimeMillis();
        AppEntity app = new AppEntity();
        app.setId(id);
        app.setCode(id);
        app.setRouteName(id);
        app.setName(appName.trim());
        app.setDescription(template.getDescription());
        app.setFolder(template.getFolder());
        app.setConnectionId(template.getConnectionId());
        app.setDatabaseName(template.getDatabaseName());
        app.setManifestJson(template.getManifestJson());
        app.setPreviewRows(template.getPreviewRows());
        app.setOwner("MCP");
        app.setStatus("draft");
        app.setCreatedAt(TimeUtil.now());
        app.setUpdatedAt(TimeUtil.now());
        app.setHtmlContent("");
        return appRepository.save(app);
    }

    private String readHtml(String htmlPath, String inlineHtml) {
        if (htmlPath == null || htmlPath.isBlank()) {
            if (inlineHtml != null && !inlineHtml.isBlank()) {
                return inlineHtml;
            }
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请传 htmlPath（本机 HTML 绝对路径）");
        }
        Path path = Paths.get(htmlPath.trim());
        if (!path.isAbsolute()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "htmlPath 必须是绝对路径");
        }
        if (!Files.isRegularFile(path)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "HTML 文件不存在：" + htmlPath);
        }
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        if (!name.endsWith(".html") && !name.endsWith(".htm")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "只支持 .html / .htm 文件");
        }
        try {
            long size = Files.size(path);
            if (size > MAX_HTML_BYTES) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "HTML 文件超过 5MB 上限");
            }
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "读取 HTML 文件失败：" + e.getMessage());
        }
    }

    private PortalClient.PortalConfig portalConfig() {
        String base = setting("mcp.portal.base_url", "");
        String username = setting("mcp.portal.username", "");
        String password = setting("mcp.portal.password", "");
        String publishBase = setting("mcp.portal.publish_base_url", "");
        if (base.isBlank() || username.isBlank() || password.isBlank() || publishBase.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "门户参数未配置完整：请在 MCP 参数配置填写门户地址、账号、密码、发布外网地址");
        }
        String baseUrl = normalizeBase(base, true);
        String publishUrl = normalizeBase(publishBase, false);
        int folderId;
        try {
            folderId = Integer.parseInt(setting("mcp.portal.folder_id", "1").trim());
        } catch (NumberFormatException e) {
            folderId = 1;
        }
        int timeout;
        try {
            timeout = Integer.parseInt(setting("mcp.portal.timeout_seconds", "15").trim());
        } catch (NumberFormatException e) {
            timeout = 15;
        }
        return new PortalClient.PortalConfig(baseUrl, username, password, publishUrl, folderId, timeout);
    }

    private String normalizeBase(String value, boolean hostOnly) {
        String text = value.trim();
        if (!text.startsWith("http://") && !text.startsWith("https://")) {
            text = "http://" + text;
        }
        while (text.endsWith("/")) {
            text = text.substring(0, text.length() - 1);
        }
        if (hostOnly) {
            URI uri;
            try {
                uri = URI.create(text);
            } catch (Exception e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "门户地址格式不正确：" + value);
            }
            String path = uri.getPath();
            if (path != null && !path.isBlank() && !"/".equals(path)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "门户地址只填 IP:端口，不要带路由");
            }
        }
        return text;
    }

    private String setting(String key, String fallback) {
        return settingRepository.findById(key).map(item -> item.getValue() == null ? "" : item.getValue())
                .orElse(fallback);
    }

    private String text(Map<String, Object> params, String... keys) {
        for (String key : keys) {
            Object value = params.get(key);
            if (value != null && !String.valueOf(value).isBlank()) {
                return String.valueOf(value).trim();
            }
        }
        return "";
    }

    private boolean has(Map<String, Object> params, String... keys) {
        for (String key : keys) {
            if (params.containsKey(key)) {
                return true;
            }
        }
        return false;
    }

    private boolean bool(Map<String, Object> params, String... keys) {
        for (String key : keys) {
            Object value = params.get(key);
            if (value == null) {
                continue;
            }
            if (value instanceof Boolean b) {
                return b;
            }
            String text = String.valueOf(value).trim();
            if (!text.isBlank()) {
                return "true".equalsIgnoreCase(text) || "1".equals(text);
            }
        }
        return false;
    }

    private List<String> stringList(Object value) {
        List<String> list = new ArrayList<>();
        if (value instanceof List<?> items) {
            for (Object item : items) {
                if (item != null) {
                    list.add(String.valueOf(item));
                }
            }
        }
        return list;
    }
}
