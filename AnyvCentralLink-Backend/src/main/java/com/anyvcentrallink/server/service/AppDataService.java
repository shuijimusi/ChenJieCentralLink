package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.common.SqlTypes;
import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.AppEntity;
import com.anyvcentrallink.server.entity.AuditLogEntity;
import com.anyvcentrallink.server.entity.CustomTableEntity;
import com.anyvcentrallink.server.entity.CustomTableFieldEntity;
import com.anyvcentrallink.server.entity.DataConnectionEntity;
import com.anyvcentrallink.server.entity.DataSourceTableEntity;
import com.anyvcentrallink.server.entity.UserEntity;
import com.anyvcentrallink.server.repository.AppRepository;
import com.anyvcentrallink.server.repository.AuditLogRepository;
import com.anyvcentrallink.server.repository.CustomTableFieldRepository;
import com.anyvcentrallink.server.repository.CustomTableRepository;
import com.anyvcentrallink.server.repository.DataConnectionRepository;
import com.anyvcentrallink.server.repository.DataSourceTableRepository;
import com.anyvcentrallink.server.repository.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 应用通用数据引擎：业务表名/字段/动作全部来自 manifest，代码里没有一条业务 SQL。
 * <p>
 * 读取：首次无 pkl 时走 SELECT 全量（由同步管线落 pkl），之后统一读 pkl 增量；
 * 写入：INSERT/UPDATE/DELETE 落到真实自建表，写完立即触发该表 CDC 增量，下一次读取即可见。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AppDataService {

    public static final String SELF_CONNECTION_ID = "conn-platform-self";
    /** 应用数据表的权限键：自建表统一挂在 custom 库下，可用 data_permission_sources 映射到原始 ERP 表。 */
    public static final String CUSTOM_DATABASE = "custom";
    static final int PAGE_SIZE_MAX = 100;
    static final int SNAPSHOT_LIMIT = 5000;

    private static final Pattern IDENT = Pattern.compile("^[\\p{IsHan}A-Za-z_][\\p{IsHan}A-Za-z0-9_]{0,60}$");
    private static final Pattern PARAM = Pattern.compile(":([a-zA-Z][a-zA-Z0-9_]*)");
    private static final Set<String> SYSTEM_PARAMS = Set.of(
            "page", "pageSize", "offset", "keyword", "userName", "name", "dept", "roles", "appId", "scope");

    private final AppRepository appRepository;
    private final AppManifestService manifestService;
    private final AppAuthService authService;
    private final CustomTableRepository customTableRepository;
    private final CustomTableFieldRepository customFieldRepository;
    private final DataSourceTableRepository dataSourceTableRepository;
    private final DataConnectionRepository connectionRepository;
    private final UserRepository userRepository;
    private final PklService pklService;
    private final SourceTableEnsureService ensureService;
    private final SubscriptionSyncService subscriptionSyncService;
    private final CustomTableService customTableService;
    private final AuditLogRepository auditLogRepository;
    private final DataPermissionService permissionService;
    private final JdbcTemplate jdbc;

    /* ------------------------------ 对外 ------------------------------ */

    public AppEntity requireApp(String appId) {
        AppEntity app = appRepository.findById(appId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "应用不存在：" + appId));
        if (!"published".equalsIgnoreCase(app.getStatus())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "应用未发布，无法访问运行时数据");
        }
        return app;
    }

    public AppEntity requireApp(String appId, boolean preview) {
        AppEntity app = appRepository.findById(appId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "应用不存在：" + appId));
        if (!preview && !"published".equalsIgnoreCase(app.getStatus())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "应用未发布，无法访问运行时数据");
        }
        return app;
    }

    public Map<String, Object> list(String appId, String resourceKey, Map<String, String> params, boolean preview) {
        AppEntity app = requireApp(appId, preview);
        JsonNode resource = manifestService.requireResource(app, resourceKey, !preview);
        UserEntity user = requireUser();
        authService.require(resource, "list", user);
        requireTable(user, resource, DataPermissionService.Action.VIEW);

        ReadResult read = readRows(app, resource, user, params);
        int page = Math.max(intParam(params.get("page"), 1), 1);
        int pageSize = Math.min(Math.max(intParam(params.get("pageSize"), 20), 1), PAGE_SIZE_MAX);
        int from = Math.min((page - 1) * pageSize, read.rows.size());
        int to = Math.min(from + pageSize, read.rows.size());
        List<Map<String, Object>> pageRows = new ArrayList<>(read.rows.subList(from, to));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("rows", pageRows);
        result.put("total", read.rows.size());
        result.put("page", page);
        result.put("pageSize", pageSize);
        result.put("columns", read.columns);
        result.put("permissions", permissions(resource, user));
        result.put("scope", authService.scope(resource, user));
        result.put("missing", read.missing);
        return result;
    }

    public Map<String, Object> detail(String appId, String resourceKey, String id, boolean preview) {
        AppEntity app = requireApp(appId, preview);
        JsonNode resource = manifestService.requireResource(app, resourceKey, !preview);
        UserEntity user = requireUser();
        authService.require(resource, "detail", user);
        requireTable(user, resource, DataPermissionService.Action.VIEW);
        ReadResult read = readRows(app, resource, user, Map.of());
        for (Map<String, Object> row : read.rows) {
            if (id.equalsIgnoreCase(String.valueOf(row.get(primaryKey(resource))))) {
                return row;
            }
        }
        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "记录不存在或不在数据范围内");
    }

    public Map<String, Object> create(String appId, String resourceKey, Map<String, Object> body, boolean preview) {
        AppEntity app = requireApp(appId, preview);
        JsonNode resource = manifestService.requireResource(app, resourceKey, !preview);
        UserEntity user = requireUser();
        authService.require(resource, "create", user);
        requireTable(user, resource, DataPermissionService.Action.CREATE);
        guard(app, resource, SqlTypes.INSERT);
        long start = System.currentTimeMillis();

        String table = manifestService.tableOf(resource);
        CustomTableEntity entity = requireCustomTable(table);
        Set<String> actual = actualColumns(entity);
        List<String> editFields = writableFields(resource, user, actual, table);
        Map<String, Object> values = new LinkedHashMap<>();
        for (String field : editFields) {
            if (body.containsKey(field)) {
                values.put(field, body.get(field));
            }
        }
        requireRequired(resource, values);
        putSystem(values, resource, "ownerField", user.getUsername(), actual);
        putSystem(values, resource, "deptField", user.getDepartment(), actual);
        putIfColumn(values, "created_by", user.getUsername(), actual);
        putIfColumn(values, "created_at", TimeUtil.now(), actual);
        putIfColumn(values, "updated_at", TimeUtil.now(), actual);
        putIfColumn(values, "version", 1, actual);
        putIfColumn(values, "deleted", 0, actual);
        if (values.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "没有可写入的字段");
        }

        List<String> columns = new ArrayList<>(values.keySet());
        String sql = "INSERT INTO " + tableRef(table) + " (" + String.join(", ", columns.stream().map(this::quote).toList())
                + ") VALUES (" + String.join(", ", columns.stream().map(item -> "?").toList()) + ")";
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql, new String[]{"id"});
            int index = 1;
            for (String column : columns) {
                statement.setObject(index++, values.get(column));
            }
            return statement;
        }, keyHolder);
        Object id = keyHolder.getKeys() == null ? null : keyHolder.getKeys().get("id");
        if (id == null) {
            id = keyHolder.getKey();
        }
        if (id == null) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "新增成功但未取回主键");
        }
        Map<String, Object> created = selectOne(table, id);
        syncPklRow(resource, table, created);
        audit("新增", app.getId() + "/" + resourceKey + "/" + id, String.valueOf(values), "成功", start);
        return created;
    }

    public Map<String, Object> update(String appId, String resourceKey, String id,
                                      Map<String, Object> body, boolean preview) {
        AppEntity app = requireApp(appId, preview);
        JsonNode resource = manifestService.requireResource(app, resourceKey, !preview);
        UserEntity user = requireUser();
        authService.require(resource, "update", user);
        requireTable(user, resource, DataPermissionService.Action.UPDATE);
        guard(app, resource, SqlTypes.UPDATE);
        long start = System.currentTimeMillis();

        String table = manifestService.tableOf(resource);
        CustomTableEntity entity = requireCustomTable(table);
        Set<String> actual = actualColumns(entity);
        String pk = primaryKey(resource);
        Map<String, Object> existing = selectOne(table, id);
        ensureInScope(resource, user, existing);

        String versionField = resource.path("versionField").asText("").trim();
        Object expected = body.containsKey("version") ? body.get("version") : existing.get(versionField);
        if (!versionField.isBlank() && expected != null) {
            Object current = existing.get(versionField);
            if (current != null && !String.valueOf(current).equals(String.valueOf(expected))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "数据已被他人修改，请刷新后重试");
            }
        }

        List<String> editFields = writableFields(resource, user, actual, table);
        Map<String, Object> values = new LinkedHashMap<>();
        for (String field : editFields) {
            if (body.containsKey(field)) {
                values.put(field, body.get(field));
            }
        }
        if (values.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "没有可修改的字段");
        }
        putIfColumn(values, "updated_at", TimeUtil.now(), actual);

        StringBuilder sql = new StringBuilder("UPDATE " + tableRef(table) + " SET ");
        List<Object> args = new ArrayList<>();
        for (Map.Entry<String, Object> entry : values.entrySet()) {
            sql.append(quote(entry.getKey())).append(" = ?, ");
            args.add(entry.getValue());
        }
        if (!versionField.isBlank() && actual.stream().anyMatch(item -> item.equalsIgnoreCase(versionField))) {
            sql.append(quote(versionField)).append(" = ").append(quote(versionField)).append(" + 1, ");
        }
        sql.setLength(sql.length() - 2);
        sql.append(" WHERE ").append(quote(pk)).append(" = ?");
        args.add(id);
        if (!versionField.isBlank() && expected != null) {
            sql.append(" AND ").append(quote(versionField)).append(" = ?");
            args.add(expected);
        }
        int rows = jdbc.update(sql.toString(), args.toArray());
        if (rows == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "数据已被他人修改，请刷新后重试");
        }
        Map<String, Object> updated = selectOne(table, id);
        syncPklRow(resource, table, updated);
        audit("修改", app.getId() + "/" + resourceKey + "/" + id, String.valueOf(values), "成功", start);
        return updated;
    }

    public void delete(String appId, String resourceKey, String id, boolean preview) {
        AppEntity app = requireApp(appId, preview);
        JsonNode resource = manifestService.requireResource(app, resourceKey, !preview);
        UserEntity user = requireUser();
        authService.require(resource, "delete", user);
        requireTable(user, resource, DataPermissionService.Action.DELETE);
        guard(app, resource, SqlTypes.DELETE);
        long start = System.currentTimeMillis();

        String table = manifestService.tableOf(resource);
        CustomTableEntity entity = requireCustomTable(table);
        Set<String> actual = actualColumns(entity);
        String pk = primaryKey(resource);
        Map<String, Object> existing = selectOne(table, id);
        ensureInScope(resource, user, existing);

        String softDelete = resource.path("softDelete").asText("").trim();
        String versionField = resource.path("versionField").asText("").trim();
        boolean soft = !softDelete.isBlank() && actual.stream().anyMatch(item -> item.equalsIgnoreCase(softDelete));
        if (soft) {
            String sql = "UPDATE " + tableRef(table) + " SET " + quote(softDelete) + " = 1, "
                    + quote("updated_at") + " = ?"
                    + (versionField.isBlank() ? "" : ", " + quote(versionField) + " = " + quote(versionField) + " + 1")
                    + " WHERE " + quote(pk) + " = ?";
            jdbc.update(sql, TimeUtil.now(), id);
            Map<String, Object> deleted = selectOne(table, id);
            syncPklRow(resource, table, deleted);
        } else {
            jdbc.update("DELETE FROM " + tableRef(table) + " WHERE " + quote(pk) + " = ?", id);
            refreshPkl(table);
        }
        audit("删除", app.getId() + "/" + resourceKey + "/" + id, "", "成功", start);
    }

    public String exportCsv(String appId, String resourceKey, Map<String, String> params, boolean preview) {
        AppEntity app = requireApp(appId, preview);
        JsonNode resource = manifestService.requireResource(app, resourceKey, !preview);
        UserEntity user = requireUser();
        authService.require(resource, "export", user);
        requireTable(user, resource, DataPermissionService.Action.VIEW);
        ReadResult read = readRows(app, resource, user, params);
        StringBuilder csv = new StringBuilder("\uFEFF");
        List<String> names = new ArrayList<>();
        for (Map<String, Object> column : read.columns) {
            names.add(String.valueOf(column.get("name")));
            csv.append(csvCell(String.valueOf(column.get("label")))).append(',');
        }
        csv.setLength(csv.length() - 1);
        csv.append("\r\n");
        for (Map<String, Object> row : read.rows) {
            for (String name : names) {
                csv.append(csvCell(row.get(name))).append(',');
            }
            csv.setLength(csv.length() - 1);
            csv.append("\r\n");
        }
        return csv.toString();
    }

    /** 自定义查询：只读 SELECT、参数白名单、行数上限；表级读取仍走 pkl 管线。 */
    public Map<String, Object> query(String appId, String queryKey, Map<String, String> params, boolean preview) {
        AppEntity app = requireApp(appId, preview);
        JsonNode manifest = manifestService.load(app, !preview);
        JsonNode node = manifest.path("queries").path(queryKey);
        if (!node.isObject()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "数据接口未配置：" + queryKey);
        }
        UserEntity user = requireUser();
        JsonNode roles = node.path("roles");
        if (!authService.isUnrestricted(user)) {
            Set<String> allowed = new LinkedHashSet<>();
            roles.forEach(item -> allowed.add(item.asText("").toLowerCase(Locale.ROOT)));
            if (!allowed.contains("*")
                    && java.util.Collections.disjoint(allowed, authService.roles(user))) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "当前角色无权调用：" + queryKey);
            }
        }
        String sql = node.path("sql").asText("").trim();
        validateSelect(sql);

        String resourceKey = node.path("resource").asText("");
        JsonNode resource = resourceKey.isBlank() ? null : manifest.path("resources").path(resourceKey);
        int maxRows = Math.min(Math.max(node.path("maxRows").asInt(1000), 1), 5000);
        List<Object> args = new ArrayList<>();
        StringBuilder bound = new StringBuilder();
        Matcher matcher = PARAM.matcher(sql);
        int last = 0;
        while (matcher.find()) {
            bound.append(sql, last, matcher.start());
            String name = matcher.group(1);
            if ("scope".equals(name)) {
                if (resource == null || !resource.isObject()) {
                    bound.append("1=1");
                } else {
                    ScopePredicate predicate = scopePredicate(resource, user);
                    bound.append(predicate.sql());
                    args.addAll(predicate.args());
                }
            } else {
                if (!SYSTEM_PARAMS.contains(name) && !paramDeclared(node, name)) {
                    throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "未声明的参数：" + name);
                }
                Object value = systemParam(name, params, app, user);
                bound.append('?');
                args.add(value);
            }
            last = matcher.end();
        }
        bound.append(sql.substring(last));

        String finalSql = "SELECT TOP (" + maxRows + ") * FROM (" + bound + ") AS app_query";
        List<Map<String, Object>> rows = jdbc.queryForList(finalSql, args.toArray());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("rows", rows);
        result.put("total", rows.size());
        return result;
    }

    /** 页面需要的元数据：资源、字段、当前用户权限与范围。 */
    public Map<String, Object> meta(String appId, boolean preview) {
        AppEntity app = requireApp(appId, preview);
        JsonNode manifest = manifestService.load(app, !preview);
        UserEntity user = requireUser();
        List<Map<String, Object>> resources = new ArrayList<>();
        manifest.path("resources").fields().forEachRemaining(entry -> {
            JsonNode resource = entry.getValue();
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("key", entry.getKey());
            item.put("table", resource.path("table").asText(""));
            item.put("label", resource.path("label").asText(entry.getKey()));
            List<Map<String, Object>> fields = new ArrayList<>();
            for (String field : manifestService.listOf(resource, "listFields")) {
                if (!authService.visible(resource, field, user)) {
                    continue;
                }
                Map<String, Object> column = new LinkedHashMap<>();
                column.put("name", field);
                column.put("label", manifestService.labelOf(resource, field));
                column.put("type", manifestService.typeOf(resource, field));
                fields.add(column);
            }
            item.put("fields", fields);
            item.put("permissions", permissions(resource, user));
            item.put("scope", authService.scope(resource, user));
            resources.add(item);
        });
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("appId", app.getId());
        result.put("appName", app.getName());
        result.put("apiBase", "/api/apps/" + app.getId());
        result.put("resources", resources);
        result.put("user", userMap(user));
        result.put("placeholders", placeholderCatalog());
        return result;
    }

    /* ------------------------------ 读取 ------------------------------ */

    private record ReadResult(List<Map<String, Object>> rows, List<Map<String, Object>> columns, boolean missing) {
    }

    private ReadResult readRows(AppEntity app, JsonNode resource, UserEntity user, Map<String, String> params) {
        String table = manifestService.tableOf(resource);
        String database = manifestService.databaseOf(resource, app);
        if (database.isBlank()) {
            database = jdbc.queryForObject("SELECT DB_NAME()", String.class);
        }
        PklService.PklData data = readSnapshot(resource, database, table);

        List<String> listFields = manifestService.listOf(resource, "listFields");
        Set<String> roles = permissionService.resolveRoles(user.getUsername());
        List<String> visible = new ArrayList<>();
        List<Map<String, Object>> columns = new ArrayList<>();
        for (String field : listFields) {
            if (!authService.visible(resource, field, user)) {
                continue;
            }
            if (!permissionService.fieldVisible(roles, CUSTOM_DATABASE, table, field)) {
                continue;
            }
            visible.add(field);
            Map<String, Object> column = new LinkedHashMap<>();
            column.put("name", field);
            column.put("label", manifestService.labelOf(resource, field));
            column.put("type", manifestService.typeOf(resource, field));
            columns.add(column);
        }
        String pk = primaryKey(resource);
        if (!visible.contains(pk) && !pk.isBlank()) {
            visible.add(pk);
        }

        String softDelete = resource.path("softDelete").asText("").trim();
        String ownerField = resource.path("ownerField").asText("").trim();
        String deptField = resource.path("deptField").asText("").trim();
        String scope = authService.scope(resource, user);
        String keyword = params.getOrDefault("keyword", "").trim().toLowerCase(Locale.ROOT);
        List<String> searchFields = manifestService.listOf(resource, "searchFields");

        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> source : data.rows()) {
            if (!softDelete.isBlank() && truthy(source.get(softDelete))) {
                continue;
            }
            if (!inScope(scope, user, source, ownerField, deptField)) {
                continue;
            }
            if (!keyword.isEmpty() && !matches(source, searchFields, keyword)) {
                continue;
            }
            boolean matched = true;
            for (String field : manifestService.listOf(resource, "listFields")) {
                String value = params.get(field);
                if (value == null || value.isBlank()) {
                    continue;
                }
                if (!value.equalsIgnoreCase(String.valueOf(source.get(field)))) {
                    matched = false;
                    break;
                }
            }
            if (!matched) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            for (String field : visible) {
                row.put(field, authService.mask(resource, field, source.get(field), user));
            }
            rows.add(row);
        }
        sortRows(rows, resource, params);
        return new ReadResult(rows, columns, data.missing());
    }

    private PklService.PklData readSnapshot(JsonNode resource, String database, String table) {
        try {
            if ("custom".equals(manifestService.storageOf(resource))) {
                CustomTableEntity entity = requireCustomTable(table);
                if (entity.getPklPath() != null && !entity.getPklPath().isBlank()) {
                    Path path = pklService.resolveRelative(entity.getPklPath());
                    if (!Files.exists(path)) {
                        customTableService.registerPipeline(entity, true);
                    }
                    return pklService.read(path, SNAPSHOT_LIMIT);
                }
                if (!ensureService.hasPkl(database, table)) {
                    customTableService.registerPipeline(entity, true);
                }
                return pklService.read(database, table, SNAPSHOT_LIMIT);
            }
            ensureService.ensure(database, table);
            for (DataSourceTableEntity source : dataSourceTableRepository.findByDatabaseName(database)) {
                if (source.getTableName() != null && source.getTableName().equalsIgnoreCase(table)
                        && source.getPklPath() != null && !source.getPklPath().isBlank()) {
                    return pklService.read(pklService.resolveRelative(source.getPklPath()), SNAPSHOT_LIMIT);
                }
            }
            return pklService.read(database, table, SNAPSHOT_LIMIT);
        } catch (Exception e) {
            log.warn("读取快照失败 {}.{}: {}", database, table, e.getMessage());
            return PklService.PklData.empty();
        }
    }

    private boolean inScope(String scope, UserEntity user, Map<String, Object> row,
                            String ownerField, String deptField) {
        if ("all".equals(scope)) {
            return true;
        }
        if ("dept".equals(scope)) {
            if (deptField.isBlank()) {
                return false;
            }
            return user.getDepartment() != null
                    && user.getDepartment().equalsIgnoreCase(String.valueOf(row.get(deptField)));
        }
        if (ownerField.isBlank()) {
            return false;
        }
        return user.getUsername() != null
                && user.getUsername().equalsIgnoreCase(String.valueOf(row.get(ownerField)));
    }

    private void ensureInScope(JsonNode resource, UserEntity user, Map<String, Object> row) {
        String scope = authService.scope(resource, user);
        String ownerField = resource.path("ownerField").asText("").trim();
        String deptField = resource.path("deptField").asText("").trim();
        if (!inScope(scope, user, row, ownerField, deptField)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "该记录不在你的数据范围内");
        }
    }

    private boolean matches(Map<String, Object> row, List<String> fields, String keyword) {
        for (String field : fields) {
            Object value = row.get(field);
            if (value != null && String.valueOf(value).toLowerCase(Locale.ROOT).contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    private void sortRows(List<Map<String, Object>> rows, JsonNode resource, Map<String, String> params) {
        String sort = params.getOrDefault("sort", "").trim();
        List<String> allowed = manifestService.listOf(resource, "sortFields");
        if (sort.isBlank() || !allowed.contains(sort)) {
            sort = manifestService.listOf(resource, "listFields").contains("created_at") ? "created_at" : primaryKey(resource);
        }
        boolean desc = !"asc".equalsIgnoreCase(params.getOrDefault("order", "desc"));
        String field = sort;
        Comparator<Map<String, Object>> comparator = Comparator.comparing(
                row -> String.valueOf(row.get(field) == null ? "" : row.get(field)),
                String.CASE_INSENSITIVE_ORDER);
        rows.sort(desc ? comparator.reversed() : comparator);
    }

    /* ------------------------------ 写入辅助 ------------------------------ */

    private void guard(AppEntity app, JsonNode resource, String operation) {
        String connectionId = "custom".equals(manifestService.storageOf(resource))
                ? SELF_CONNECTION_ID : manifestService.connectionIdOf(app);
        DataConnectionEntity connection = connectionRepository.findById(connectionId).orElse(null);
        if (connection == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "未找到数据连接：" + connectionId);
        }
        if (!SqlTypes.allows(connection.getSqlTypes(), operation)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "连接「" + connection.getName() + "」未开放 " + operation + "，请到数据库连接页勾选");
        }
    }

    private void requireTable(UserEntity user, JsonNode resource, DataPermissionService.Action action) {
        String table = manifestService.tableOf(resource);
        Set<String> roles = permissionService.resolveRoles(user.getUsername());
        permissionService.require(roles, CUSTOM_DATABASE, table, action);
    }

    private List<String> writableFields(JsonNode resource, UserEntity user, Set<String> actual, String table) {
        List<String> result = new ArrayList<>();
        Set<String> roles = permissionService.resolveRoles(user.getUsername());
        for (String field : manifestService.listOf(resource, "editFields")) {
            if (!actual.contains(field) && !containsIgnoreCase(actual, field)) {
                continue;
            }
            if (authService.writable(resource, field, user)
                    && permissionService.fieldEditable(roles, CUSTOM_DATABASE, table, field)) {
                result.add(field);
            }
        }
        return result;
    }

    private void requireRequired(JsonNode resource, Map<String, Object> values) {
        JsonNode required = resource.path("required");
        if (!required.isArray()) {
            return;
        }
        for (JsonNode item : required) {
            String field = item.asText("").trim();
            if (!field.isBlank() && (values.get(field) == null || String.valueOf(values.get(field)).isBlank())) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "必填字段不能为空：" + field);
            }
        }
    }

    private void putSystem(Map<String, Object> values, JsonNode resource, String key, Object value,
                           Set<String> actual) {
        String field = resource.path(key).asText("").trim();
        if (!field.isBlank() && value != null && value instanceof String text && !text.isBlank()
                && containsIgnoreCase(actual, field)) {
            values.putIfAbsent(field, value);
        }
    }

    private void putIfColumn(Map<String, Object> values, String column, Object value, Set<String> actual) {
        if (containsIgnoreCase(actual, column)) {
            values.putIfAbsent(column, value);
        }
    }

    /** 写入后立即把这一行 upsert 进 pkl，保证读走 pkl 也能马上看到；CDC 后续同步幂等覆盖。 */
    private void syncPklRow(JsonNode resource, String table, Map<String, Object> row) {
        try {
            if (row == null || row.isEmpty()) {
                return;
            }
            CustomTableEntity entity = requireCustomTable(table);
            String pklPath = entity.getPklPath();
            if (pklPath == null || pklPath.isBlank()) {
                return;
            }
            Path path = pklService.resolveRelative(pklPath);
            List<String> columns = new ArrayList<>(row.keySet());
            Map<String, Object> normalized = new LinkedHashMap<>();
            for (String column : columns) {
                normalized.put(column, normalizeValue(row.get(column)));
            }
            pklService.append(path, columns, List.of(normalized), primaryKey(resource));
        } catch (Exception e) {
            log.warn("写入 pkl 快照失败 {}: {}", table, e.getMessage());
            refreshPkl(table);
        }
    }

    private Object normalizeValue(Object value) {
        if (value instanceof java.sql.Timestamp timestamp) {
            return timestamp.toLocalDateTime()
                    .format(java.time.format.DateTimeFormatter.ofPattern(TimeUtil.DATETIME_PATTERN));
        }
        if (value instanceof java.time.LocalDateTime dateTime) {
            return dateTime.format(java.time.format.DateTimeFormatter.ofPattern(TimeUtil.DATETIME_PATTERN));
        }
        if (value instanceof java.sql.Date date) {
            return date.toString();
        }
        return value;
    }

    private void refreshPkl(String table) {
        try {
            for (DataSourceTableEntity source : dataSourceTableRepository.findByConnectionId(SELF_CONNECTION_ID)) {
                if (source.getTableName() != null && source.getTableName().equalsIgnoreCase(table)
                        && subscriptionSyncService.isEnabled(source)) {
                    subscriptionSyncService.poll(source);
                    return;
                }
            }
        } catch (Exception e) {
            log.warn("写入后增量同步失败 {}: {}", table, e.getMessage());
        }
    }

    private Map<String, Object> selectOne(String table, Object id) {
        try {
            return jdbc.queryForMap("SELECT * FROM " + tableRef(table) + " WHERE " + quote("id") + " = ?", id);
        } catch (EmptyResultDataAccessException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "记录不存在：" + id);
        }
    }

    private CustomTableEntity requireCustomTable(String table) {
        return customTableRepository.findAll().stream()
                .filter(item -> item.getName() != null && item.getName().equalsIgnoreCase(table))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "自建表不存在：" + table));
    }

    private Set<String> actualColumns(CustomTableEntity entity) {
        Set<String> columns = new LinkedHashSet<>();
        for (CustomTableFieldEntity field : customFieldRepository.findByTableIdOrderByFieldOrderAsc(entity.getId())) {
            columns.add(field.getFieldName());
        }
        columns.add("id");
        return columns;
    }

    /* ------------------------------ 查询辅助 ------------------------------ */

    private void validateSelect(String sql) {
        if (sql.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "SQL 不能为空");
        }
        String lower = sql.toLowerCase(Locale.ROOT).trim();
        if (!lower.startsWith("select")) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "数据接口只允许 SELECT");
        }
        if (sql.contains(";") || sql.contains("--") || sql.contains("/*")) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "SQL 不允许分号或注释");
        }
        for (String blocked : List.of("insert ", "update ", "delete ", "drop ", "alter ", "exec ", "merge ", "truncate ")) {
            if ((" " + lower).contains(blocked)) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "SQL 含非法关键字：" + blocked.trim());
            }
        }
    }

    private boolean paramDeclared(JsonNode node, String name) {
        JsonNode params = node.path("params");
        if (!params.isArray()) {
            return false;
        }
        for (JsonNode item : params) {
            if (name.equalsIgnoreCase(item.asText(""))) {
                return true;
            }
        }
        return false;
    }

    private Object systemParam(String name, Map<String, String> params, AppEntity app, UserEntity user) {
        return switch (name) {
            case "page" -> intParam(params.get("page"), 1);
            case "pageSize" -> Math.min(Math.max(intParam(params.get("pageSize"), 20), 1), PAGE_SIZE_MAX);
            case "offset" -> Math.max(intParam(params.get("offset"), 0), 0);
            case "keyword" -> params.getOrDefault("keyword", "");
            case "userName" -> user.getUsername();
            case "name" -> user.getRealname();
            case "dept" -> user.getDepartment();
            case "roles" -> String.join(",", user.getRoles() == null ? List.of() : user.getRoles());
            case "appId" -> app.getId();
            default -> params.getOrDefault(name, "");
        };
    }

    private record ScopePredicate(String sql, List<Object> args) {
    }

    private ScopePredicate scopePredicate(JsonNode resource, UserEntity user) {
        String scope = authService.scope(resource, user);
        if ("all".equals(scope)) {
            return new ScopePredicate("1=1", List.of());
        }
        if ("dept".equals(scope)) {
            String deptField = resource.path("deptField").asText("dept");
            return new ScopePredicate(quote(deptField) + " = ?", List.of(user.getDepartment()));
        }
        String ownerField = resource.path("ownerField").asText("created_by");
        return new ScopePredicate(quote(ownerField) + " = ?", List.of(user.getUsername()));
    }

    /* ------------------------------ 其他 ------------------------------ */

    private UserEntity requireUser() {
        UserEntity user = authService.currentUser();
        if (user == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "未登录或登录已过期");
        }
        return user;
    }

    private Map<String, Object> permissions(JsonNode resource, UserEntity user) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (String action : AppManifestService.ACTIONS) {
            result.put(action, authService.can(resource, action, user));
        }
        return result;
    }

    private Map<String, Object> userMap(UserEntity user) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("UserName", user.getUsername());
        map.put("Name", user.getRealname());
        map.put("Department", user.getDepartment());
        map.put("Roles", user.getRoles() == null ? List.of() : user.getRoles());
        map.put("IsAdmin", authService.isAdmin(user));
        return map;
    }

    private Map<String, Object> placeholderCatalog() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("text", List.of("{appId}", "{appName}", "{database}", "{apiBase}", "{pageSizeMax}",
                "{userName}", "{name}", "{department}", "{role}", "{serverTime}"));
        map.put("sql", List.of(":page", ":pageSize", ":offset", ":keyword", ":userName", ":name",
                ":dept", ":roles", ":appId", ":scope"));
        return map;
    }

    private void audit(String action, String target, String detail, String result, long start) {
        try {
            UserEntity user = authService.currentUser();
            AuditLogEntity entity = new AuditLogEntity();
            entity.setId(UUID.randomUUID().toString());
            entity.setTime(TimeUtil.now());
            entity.setUser(user == null ? "" : user.getUsername());
            entity.setModule("应用数据");
            entity.setAction(action);
            entity.setTarget(target);
            entity.setResult(result);
            entity.setDuration((int) (System.currentTimeMillis() - start));
            entity.setDetail(detail == null ? "" : (detail.length() > 1000 ? detail.substring(0, 1000) : detail));
            entity.setOrgName(user == null ? "" : user.getDepartment());
            auditLogRepository.save(entity);
        } catch (Exception e) {
            log.warn("写入操作日志失败: {}", e.getMessage());
        }
    }

    private String primaryKey(JsonNode resource) {
        String pk = resource.path("primaryKey").asText("").trim();
        return pk.isBlank() ? "id" : pk;
    }

    private String tableRef(String table) {
        if (!IDENT.matcher(table).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "非法表名");
        }
        return quote("custom") + "." + quote(table);
    }

    private String quote(String identifier) {
        if (!IDENT.matcher(identifier).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "非法标识符：" + identifier);
        }
        return "[" + identifier.replace("]", "]]") + "]";
    }

    private boolean containsIgnoreCase(Set<String> values, String target) {
        return values.stream().anyMatch(value -> value.equalsIgnoreCase(target));
    }

    private boolean truthy(Object value) {
        if (value == null) {
            return false;
        }
        String text = String.valueOf(value).trim().toLowerCase(Locale.ROOT);
        return "1".equals(text) || "true".equals(text) || "yes".equals(text);
    }

    private int intParam(String value, int fallback) {
        try {
            return value == null || value.isBlank() ? fallback : Integer.parseInt(value.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private String csvCell(Object value) {
        String text = value == null ? "" : String.valueOf(value);
        if (text.contains(",") || text.contains("\"") || text.contains("\n")) {
            return "\"" + text.replace("\"", "\"\"") + "\"";
        }
        return text;
    }
}
