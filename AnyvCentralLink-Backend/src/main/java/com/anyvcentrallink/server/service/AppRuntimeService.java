package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.entity.AppEntity;
import com.anyvcentrallink.server.entity.AppFieldPermissionEntity;
import com.anyvcentrallink.server.entity.DataConnectionEntity;
import com.anyvcentrallink.server.entity.DataFieldPermissionEntity;
import com.anyvcentrallink.server.entity.ErpFieldPermissionEntity;
import com.anyvcentrallink.server.repository.AppFieldPermissionRepository;
import com.anyvcentrallink.server.repository.AppRepository;
import com.anyvcentrallink.server.repository.DataConnectionRepository;
import com.anyvcentrallink.server.repository.DataFieldPermissionRepository;
import com.anyvcentrallink.server.repository.ErpFieldPermissionRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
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
 * 应用运行时：发布校验、四参数校验、pkl 数据注入与字段级权限过滤。
 * 未授权字段不会出现在返回结构中（整列不下发），而不是返回空值。
 */
@Service
@RequiredArgsConstructor
public class AppRuntimeService {

    private final AppRepository appRepository;
    private final AppFieldPermissionRepository fieldPermissionRepository;
    private final DataFieldPermissionRepository dataFieldPermissionRepository;
    private final ErpFieldPermissionRepository erpFieldPermissionRepository;
    private final DataConnectionRepository connectionRepository;
    private final PklService pklService;
    private final SourceTableEnsureService ensureService;
    private final UserSyncService userSyncService;
    private final AppManifestService manifestService;
    private final AppAuthService authService;
    private final ObjectMapper objectMapper;

    @Value("${anyvcentrallink.publish.base-url}")
    private String publishBaseUrl;

    public AppEntity requirePublished(String route, String appId) {
        AppEntity app = appRepository.findById(appId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "应用不存在: " + appId));
        if (!"published".equalsIgnoreCase(app.getStatus())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "应用未发布，无法访问");
        }
        if (route != null && !route.isBlank() && !route.equalsIgnoreCase(app.getRouteName())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "发布路由不匹配");
        }
        return app;
    }

    /**
     * 只强制用户名：只要 UserName 有值，Name / Department / Role 为空或缺省都按空值处理，
     * 不再因为少传参数直接报错；身份字段缺失时由运行时按「无角色=最宽」放开数据范围。
     */
    public void validateParams(String userName, String name, String department, String role) {
        if (userName == null || userName.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "缺少必要参数：UserName 必须携带（Name、Department、Role 可以为空）");
        }
    }

    /**
     * 对外地址统一规范：/app-publish/{应用ID}?UserName&Name&Department&Role。
     * spec147：发布路由直接用应用ID（app + 时间戳），不再拼 routeName。
     */
    public String buildPublishUrl(AppEntity app) {
        String base = publishBaseUrl == null ? "" : publishBaseUrl.replaceAll("/+$", "");
        return base + "/app-publish/" + app.getId()
                + "?UserName={UserName}&Name={Name}&Department={Department}&Role={Role}&ApiKey={ApiKey}";
    }

    /** spec147：/app-publish/{appKey} 入口，appKey 兼容应用ID与旧发布路由。 */
    public AppEntity requirePublishedByKey(String appKey) {
        AppEntity app = appRepository.findById(appKey)
                .or(() -> appRepository.findByRouteName(appKey))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "应用不存在: " + appKey));
        if (!"published".equalsIgnoreCase(app.getStatus())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "应用未发布，无法访问");
        }
        return app;
    }

    /**
     * spec176：来源数据库下拉只列「数据库连接」里的库，口径与数据库连接页一致：
     * 排除平台自建库（category=internal）与没有库名的连接，不再混入无主的 pkl 目录。
     */
    public List<String> availableDatabases() {
        Set<String> databases = new LinkedHashSet<>();
        for (DataConnectionEntity connection : connectionRepository.findAll()) {
            if ("internal".equalsIgnoreCase(connection.getCategory())) {
                continue;
            }
            if (connection.getDatabase() != null && !connection.getDatabase().isBlank()) {
                databases.add(connection.getDatabase().trim());
            }
        }
        List<String> list = new ArrayList<>(databases);
        Collections.sort(list);
        return list;
    }

    public List<String> availableTables(String database) {
        return pklService.listTables(database);
    }

    /**
     * spec181：应用引用的是数据库连接（connectionId），运行时按连接当前配置取库名，
     * 连接里改了库名，应用无需重存也能跟着走；没有连接ID时退回应用上存的库名。
     */
    private String databaseOf(AppEntity app) {
        if (app.getConnectionId() != null && !app.getConnectionId().isBlank()) {
            DataConnectionEntity connection = connectionRepository.findById(app.getConnectionId()).orElse(null);
            if (connection != null && connection.getDatabase() != null && !connection.getDatabase().isBlank()) {
                return connection.getDatabase().trim();
            }
        }
        return app.getDatabaseName() == null ? "" : app.getDatabaseName();
    }

    public RuntimeData loadData(AppEntity app, String database, String table, String fields,
                                String userName, String name, String department, String role) {
        String db = database == null || database.isBlank() ? databaseOf(app) : database;
        if (db == null || db.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "未指定数据库");
        }
        if (table == null || table.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "未指定数据表");
        }
        userSyncService.sync(userName, name, department, role);
        // 应用取全量数据时自动接入源表：无 pkl 触发首次全量（插队），有 pkl 直接复用
        ensureService.ensure(db, table);
        PklService.PklData data = pklService.read(db, table, resolveLimit(app));
        Map<String, Set<String>> rules = permissionRules(app, db, table);
        Set<String> roles = new LinkedHashSet<>(UserSyncService.splitRoles(role));
        List<String> requested = splitFields(fields);

        List<PklService.PklColumn> visibleColumns = new ArrayList<>();
        List<String> hidden = new ArrayList<>();
        for (PklService.PklColumn column : data.columns()) {
            if (!requested.isEmpty() && requested.stream().noneMatch(f -> f.equalsIgnoreCase(column.name()))) {
                continue;
            }
            Set<String> allowed = ruleFor(rules, column.name());
            if (allowed != null && !allowed.isEmpty() && Collections.disjoint(allowed, roles)) {
                hidden.add(column.name());
                continue;
            }
            visibleColumns.add(column);
        }
        List<String> names = visibleColumns.stream().map(PklService.PklColumn::name).toList();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> row : data.rows()) {
            Map<String, Object> filtered = new LinkedHashMap<>();
            for (String column : names) {
                filtered.put(column, row.get(column));
            }
            rows.add(filtered);
        }
        return new RuntimeData(app.getId(), db, table, visibleColumns, rows, hidden, data.total(), data.missing());
    }

    /** 生成运行时 HTML：替换占位符并注入应用上下文。 */
    public String renderHtml(AppEntity app, String userName, String name, String department, String role) {
        com.anyvcentrallink.server.entity.UserEntity current =
                userSyncService.sync(userName, name, department, role);
        String html = app.getHtmlContent();
        if (html == null || html.isBlank()) {
            html = "<!doctype html><html><head><meta charset=\"utf-8\"><title>"
                    + escape(app.getName()) + "</title></head><body>"
                    + "<div style=\"padding:40px;font-family:system-ui\">应用「"
                    + escape(app.getName()) + "」尚未配置页面内容。</div></body></html>";
        }
        String database = databaseOf(app);
        String apiBase = "/api/apps/" + app.getId();
        Map<String, String> values = new LinkedHashMap<>();
        values.put("appId", app.getId());
        values.put("appName", app.getName() == null ? "" : app.getName());
        values.put("database", database);
        values.put("apiBase", apiBase);
        values.put("pageSizeMax", String.valueOf(resolveLimit(app)));
        values.put("userName", userName == null ? "" : userName);
        values.put("name", name == null ? "" : name);
        values.put("department", department == null ? "" : department);
        values.put("role", role == null ? "" : role);
        values.put("serverTime", com.anyvcentrallink.server.common.TimeUtil.now());
        html = replacePlaceholders(html, values);

        Map<String, Object> context = new LinkedHashMap<>();
        context.put("appId", app.getId());
        context.put("appName", app.getName());
        context.put("database", database);
        context.put("apiBase", apiBase);
        context.put("pageSizeMax", resolveLimit(app));
        context.put("previewRows", resolveLimit(app));
        context.put("dataApi", apiBase + "/data");
        context.put("preview", !"published".equalsIgnoreCase(app.getStatus()));
        Map<String, Object> user = new LinkedHashMap<>();
        user.put("UserName", userName);
        user.put("Name", name);
        user.put("Department", department);
        user.put("Role", role);
        user.put("Roles", current == null || current.getRoles() == null ? List.of() : current.getRoles());
        user.put("IsAdmin", authService.isAdmin(current));
        context.put("user", user);
        context.put("permissions", permissionsOf(app, current));
        context.put("scope", scopeOf(app, current));
        context.put("resources", resourcesOf(app, current));
        String bootstrap;
        try {
            bootstrap = "<script>window.__ANYVCENTRALLINK_APP__ = " + objectMapper.writeValueAsString(context)
                    + ";</script>";
        } catch (Exception e) {
            bootstrap = "<script>window.__ANYVCENTRALLINK_APP__ = {};</script>";
        }
        if (html.toLowerCase(Locale.ROOT).contains("<body")) {
            // 注入到 body 之后：SDK 与页面脚本都在其后，保证上下文先就绪
            html = html.replaceFirst("(?is)(<body[^>]*>)", "$1" + java.util.regex.Matcher.quoteReplacement(bootstrap));
        } else if (html.toLowerCase(Locale.ROOT).contains("</head>")) {
            html = html.replaceFirst("(?i)</head>", java.util.regex.Matcher.quoteReplacement(bootstrap) + "</head>");
        } else {
            html = bootstrap + html;
        }
        return html;
    }

    /** 单次替换，避免应用名等值里再含占位符被二次替换。 */
    private String replacePlaceholders(String html, Map<String, String> values) {
        java.util.regex.Pattern pattern = java.util.regex.Pattern.compile(
                "\\{(appId|appName|database|apiBase|pageSizeMax|userName|name|department|role|serverTime)\\}");
        java.util.regex.Matcher matcher = pattern.matcher(html);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String value = values.getOrDefault(matcher.group(1), "");
            matcher.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(escape(value)));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    /** 当前用户在每个资源上允许的动作，页面据此显隐按钮。 */
    private Map<String, Object> permissionsOf(AppEntity app, com.anyvcentrallink.server.entity.UserEntity user) {
        Map<String, Object> result = new LinkedHashMap<>();
        JsonNode manifest = manifestService.load(app, "published".equalsIgnoreCase(app.getStatus()));
        manifest.path("resources").fields().forEachRemaining(entry -> {
            Map<String, Object> actions = new LinkedHashMap<>();
            for (String action : AppManifestService.ACTIONS) {
                actions.put(action, user == null || authService.can(entry.getValue(), action, user));
            }
            result.put(entry.getKey(), actions);
        });
        return result;
    }

    private String scopeOf(AppEntity app, com.anyvcentrallink.server.entity.UserEntity user) {
        JsonNode manifest = manifestService.load(app, "published".equalsIgnoreCase(app.getStatus()));
        java.util.Iterator<Map.Entry<String, JsonNode>> iterator = manifest.path("resources").fields();
        return iterator.hasNext() && user != null ? authService.scope(iterator.next().getValue(), user) : "all";
    }

    private Map<String, Object> resourcesOf(AppEntity app, com.anyvcentrallink.server.entity.UserEntity user) {
        Map<String, Object> result = new LinkedHashMap<>();
        JsonNode manifest = manifestService.load(app, "published".equalsIgnoreCase(app.getStatus()));
        manifest.path("resources").fields().forEachRemaining(entry -> {
            JsonNode resource = entry.getValue();
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("label", resource.path("label").asText(entry.getKey()));
            List<Map<String, String>> fields = new ArrayList<>();
            for (String field : manifestService.listOf(resource, "listFields")) {
                if (user != null && !authService.visible(resource, field, user)) {
                    continue;
                }
                Map<String, String> column = new LinkedHashMap<>();
                column.put("name", field);
                column.put("label", manifestService.labelOf(resource, field));
                column.put("type", manifestService.typeOf(resource, field));
                fields.add(column);
            }
            item.put("fields", fields);
            result.put(entry.getKey(), item);
        });
        return result;
    }

    private int resolveLimit(AppEntity app) {
        Integer rows = app.getPreviewRows();
        if (rows == null || rows <= 0) {
            return 500;
        }
        return Math.min(rows, 5000);
    }

    /**
     * spec168：字段权限取数顺序
     * 1）业务库自带权限表（已增量同步到只读镜像）→ 只读，平台不改写；
     * 2）平台「系统管理 → 字段权限」本地配置 → 保存在平台库，不回写业务库；
     * 3）兼容旧的应用级字段权限。
     */
    private Map<String, Set<String>> permissionRules(AppEntity app, String database, String table) {
        Map<String, Set<String>> rules = new LinkedHashMap<>();
        List<ErpFieldPermissionEntity> external = erpFieldPermissionRepository.findBySourceDatabase(database).stream()
                .filter(item -> equalsIgnoreCase(item.getObjectType(), table) || equalsIgnoreCase(item.getPlanName(), table))
                .toList();
        if (!external.isEmpty()) {
            for (ErpFieldPermissionEntity item : external) {
                if (item.getFieldKey() == null || item.getFieldKey().isBlank()) {
                    continue;
                }
                String key = item.getFieldKey().toLowerCase(Locale.ROOT);
                rules.computeIfAbsent(key, k -> new LinkedHashSet<>());
                if (truthy(item.getCanView()) && item.getRoleName() != null && !item.getRoleName().isBlank()) {
                    rules.get(key).add(item.getRoleName().trim());
                }
            }
            return rules;
        }
        List<DataFieldPermissionEntity> local =
                dataFieldPermissionRepository.findByDatabaseNameAndTableNameOrderByFieldNameAsc(database, table);
        if (!local.isEmpty()) {
            for (DataFieldPermissionEntity item : local) {
                if (item.getFieldName() == null || item.getFieldName().isBlank()) {
                    continue;
                }
                rules.put(item.getFieldName().toLowerCase(Locale.ROOT), parseRoles(item.getAllowedRoles()));
            }
            return rules;
        }
        for (AppFieldPermissionEntity item : fieldPermissionRepository.findByAppIdOrderByTableNameAscFieldNameAsc(app.getId())) {
            if (item.getTableName() != null && !item.getTableName().isBlank()
                    && !item.getTableName().equalsIgnoreCase(table)) {
                continue;
            }
            rules.put(item.getFieldName().toLowerCase(Locale.ROOT), parseRoles(item.getAllowedRoles()));
        }
        return rules;
    }

    private boolean equalsIgnoreCase(String value, String other) {
        return value != null && other != null && value.trim().equalsIgnoreCase(other.trim());
    }

    private boolean truthy(String value) {
        if (value == null) {
            return false;
        }
        String v = value.trim().toUpperCase(Locale.ROOT);
        return "1".equals(v) || "Y".equals(v) || "YES".equals(v) || "TRUE".equals(v) || "是".equals(v) || "可".equals(v);
    }

    private Set<String> ruleFor(Map<String, Set<String>> rules, String column) {
        return rules.get(column.toLowerCase(Locale.ROOT));
    }

    private Set<String> parseRoles(String value) {
        return new LinkedHashSet<>(UserSyncService.splitRoles(value));
    }

    private List<String> splitFields(String fields) {
        List<String> list = new ArrayList<>();
        if (fields == null || fields.isBlank()) {
            return list;
        }
        for (String item : fields.split(",")) {
            String value = item.trim();
            if (!value.isEmpty()) {
                list.add(value);
            }
        }
        return list;
    }

    private String urlEncode(String value) {
        try {
            return java.net.URLEncoder.encode(value == null ? "" : value, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    private String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    public record RuntimeData(String appId, String database, String table,
                              List<PklService.PklColumn> columns, List<Map<String, Object>> rows,
                              List<String> hiddenFields, long total, boolean missing) {
    }
}
