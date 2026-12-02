package com.anyvcentrallink.server.service.connect;

import com.anyvcentrallink.server.common.PageResult;
import com.anyvcentrallink.server.common.TimeUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 中控连接通用数据访问层（spec38）。
 * <p>这批表统一使用 SQL Server 物理表 + 自增 id，且字段全部是简单类型，
 * 因此用 JdbcTemplate 做白名单驱动的通用 CRUD，避免为 18 张表各写一套 JPA 实体。</p>
 */
@Service
@RequiredArgsConstructor
public class ConnectStore {

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public record Module(String table, List<String> columns, List<String> keywordColumns, List<String> filters) {
    }

    private static final Map<String, Module> MODULES = new LinkedHashMap<>();

    private static void module(String key, String table, List<String> columns, List<String> keywords, List<String> filters) {
        MODULES.put(key, new Module(table, columns, keywords, filters));
    }

    static {
        List<String> audit = List.of("create_time", "update_time");
        module("bridges", "connect_bridge_info",
                combine(List.of("name", "type", "describe", "url", "platform", "sub_product", "version", "del_flag", "is_online"), audit),
                List.of("name", "type", "platform", "sub_product"), List.of("type", "platform", "is_online"));
        module("bridge-configs", "connect_bridge_config",
                combine(List.of("bridge_id", "config_type", "config_json"), audit),
                List.of("config_type"), List.of("bridge_id", "config_type"));
        module("connections", "connect_sql_connection",
                combine(List.of("name", "db_type", "host", "port", "username", "password", "database", "charset",
                        "auth_type", "instance", "max_pool_size", "timeout", "status", "description", "del_flag"), audit),
                List.of("name", "db_type", "host", "database"), List.of("db_type"));
        module("properties", "connect_global_properties",
                combine(List.of("name", "prop_key", "value", "type", "del_flag"), audit),
                List.of("name", "prop_key"), List.of("type"));
        module("jobs", "connect_job",
                combine(List.of("name", "type", "describe", "cron_expr", "flow_id", "skill_id", "is_online", "http_url",
                        "http_method", "input_params", "output_params", "mapping_field", "global_properties_id",
                        "http_headers", "remark", "del_flag"), audit),
                List.of("name", "type", "describe", "http_url"), List.of("type", "is_online"));
        module("job-logs", "connect_job_log",
                List.of("job_id", "job_name", "status", "message", "create_time"),
                List.of("job_name", "message"), List.of("job_id", "status"));
        module("streams", "connect_stream",
                combine(List.of("name", "type", "protocol", "describe", "chart_data", "is_online", "del_flag"), audit),
                List.of("name", "type", "protocol", "describe"), List.of("type", "is_online"));
        module("stream-logs", "connect_stream_log",
                List.of("stream_id", "stream_name", "status", "message", "create_time"),
                List.of("stream_name", "message"), List.of("stream_id", "status"));
        module("versions", "connect_bridge_version",
                List.of("bridge_id", "version_no", "version_name", "snapshot", "change_note", "is_current", "create_by", "create_time"),
                List.of("version_name", "change_note"), List.of("bridge_id", "is_current"));
        module("triggers", "connect_trigger",
                combine(List.of("name", "match_type", "keywords", "bot_id", "target_bridge_id", "stream_id", "status", "remark"), audit),
                List.of("name", "keywords", "remark"), List.of("match_type", "status", "bot_id"));
        module("trigger-logs", "connect_trigger_log",
                List.of("trigger_id", "message", "status", "create_time"),
                List.of("message"), List.of("trigger_id", "status"));
        module("bots", "connect_bot_config",
                combine(List.of("name", "bot_type", "webhook", "secret", "enabled", "remark"), audit),
                List.of("name", "bot_type", "webhook", "remark"), List.of("bot_type", "enabled"));
        module("push-logs", "connect_push_log",
                List.of("bot_id", "bot_name", "title", "content", "status", "message", "create_time"),
                List.of("bot_name", "title", "content", "message"), List.of("bot_id", "status"));
        module("platform-apps", "connect_platform_app",
                combine(List.of("name", "app_key", "app_secret", "callback_url", "status", "remark"), audit),
                List.of("name", "app_key", "callback_url"), List.of("status"));
        module("oa-etl", "connect_oa_etl_task",
                combine(List.of("name", "connection_id", "source_sql", "target_table", "cron_expr", "status",
                        "last_run_time", "remark"), audit),
                List.of("name", "target_table", "remark"), List.of("status", "connection_id"));
    }

    private static List<String> combine(List<String> base, List<String> extra) {
        List<String> all = new ArrayList<>(base);
        all.addAll(extra);
        return all;
    }

    public Module module(String key) {
        Module module = MODULES.get(key);
        if (module == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "未知的中控连接模块: " + key);
        }
        return module;
    }

    public PageResult<Map<String, Object>> list(String key, int page, int pageSize, String keyword, Map<String, String> params) {
        Module module = module(key);
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> args = new ArrayList<>();
        applyFilters(module, params, where, args);
        applyKeyword(module, keyword, where, args);
        Long total = jdbc.queryForObject("SELECT COUNT(1) FROM dbo." + module.table() + where,
                Long.class, args.toArray());
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(pageSize, 1), 500);
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add((safePage - 1) * safeSize);
        pageArgs.add(safeSize);
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM dbo." + module.table() + where + " ORDER BY id DESC OFFSET ? ROWS FETCH NEXT ? ROWS ONLY",
                pageArgs.toArray());
        return new PageResult<>(rows, total == null ? 0 : total);
    }

    private void applyFilters(Module module, Map<String, String> params, StringBuilder where, List<Object> args) {
        if (params == null) {
            return;
        }
        params.forEach((rawKey, value) -> {
            String column = rawKey.indexOf('_') >= 0 ? rawKey : camelToSnake(rawKey);
            if (value == null || value.isBlank() || "all".equalsIgnoreCase(value)) {
                return;
            }
            if (!module.filters().contains(column)) {
                return;
            }
            where.append(" AND ").append(q(column)).append(" = ?");
            args.add(value.trim());
        });
    }

    private void applyKeyword(Module module, String keyword, StringBuilder where, List<Object> args) {
        if (keyword == null || keyword.isBlank() || module.keywordColumns().isEmpty()) {
            return;
        }
        String pattern = "%" + keyword.trim().toLowerCase(Locale.ROOT) + "%";
        where.append(" AND (");
        for (int i = 0; i < module.keywordColumns().size(); i++) {
            if (i > 0) {
                where.append(" OR ");
            }
            where.append("LOWER(CAST(").append(q(module.keywordColumns().get(i))).append(" AS NVARCHAR(MAX))) LIKE ?");
            args.add(pattern);
        }
        where.append(")");
    }

    public Map<String, Object> get(String key, long id) {
        Module module = module(key);
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM dbo." + module.table() + " WHERE id = ?", id);
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "记录不存在: " + id);
        }
        return rows.get(0);
    }

    public Map<String, Object> findFirst(String key, Map<String, Object> filters) {
        Module module = module(key);
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> args = new ArrayList<>();
        filters.forEach((column, value) -> {
            if (module.columns().contains(column)) {
                where.append(" AND ").append(q(column)).append(" = ?");
                args.add(value);
            }
        });
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM dbo." + module.table() + where + " ORDER BY id DESC", args.toArray());
        return rows.isEmpty() ? null : rows.get(0);
    }

    public Map<String, Object> create(String key, Map<String, Object> body) {
        Module module = module(key);
        Map<String, Object> values = sanitize(module, body);
        String now = TimeUtil.now();
        if (module.columns().contains("create_time")) {
            values.put("create_time", now);
        }
        if (module.columns().contains("update_time")) {
            values.put("update_time", now);
        }
        List<String> columns = new ArrayList<>(values.keySet());
        String columnSql = String.join(", ", columns.stream().map(ConnectStore::q).toList());
        String placeholders = String.join(", ", java.util.Collections.nCopies(columns.size(), "?"));
        Long id = jdbc.queryForObject(
                "INSERT INTO dbo." + module.table() + " (" + columnSql + ") OUTPUT INSERTED.id VALUES (" + placeholders + ")",
                Long.class, values.values().toArray());
        return get(key, id == null ? 0 : id);
    }

    public Map<String, Object> update(String key, long id, Map<String, Object> body) {
        Module module = module(key);
        Map<String, Object> values = sanitize(module, body);
        values.remove("create_time");
        if (module.columns().contains("update_time")) {
            values.put("update_time", TimeUtil.now());
        }
        if (values.isEmpty()) {
            return get(key, id);
        }
        String setSql = values.keySet().stream()
                .map(column -> q(column) + " = ?")
                .reduce((a, b) -> a + ", " + b)
                .orElseThrow();
        List<Object> args = new ArrayList<>(values.values());
        args.add(id);
        int updated = jdbc.update("UPDATE dbo." + module.table() + " SET " + setSql + " WHERE id = ?", args.toArray());
        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "记录不存在: " + id);
        }
        return get(key, id);
    }

    public void delete(String key, long id) {
        Module module = module(key);
        jdbc.update("DELETE FROM dbo." + module.table() + " WHERE id = ?", id);
    }

    /** 按条件批量更新（如把同一连接器的历史版本 is_current 置 0）。 */
    public void updateByFilter(String key, Map<String, Object> filters, Map<String, Object> values) {
        Module module = module(key);
        Map<String, Object> updates = new LinkedHashMap<>();
        values.forEach((column, value) -> {
            if (module.columns().contains(column) && !"id".equals(column)) {
                updates.put(column, value);
            }
        });
        if (updates.isEmpty() || filters.isEmpty()) {
            return;
        }
        String setSql = updates.keySet().stream()
                .map(column -> q(column) + " = ?")
                .reduce((a, b) -> a + ", " + b)
                .orElseThrow();
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> args = new ArrayList<>(updates.values());
        filters.forEach((column, value) -> {
            where.append(" AND ").append(q(column)).append(" = ?");
            args.add(value);
        });
        jdbc.update("UPDATE dbo." + module.table() + " SET " + setSql + where, args.toArray());
    }

    private Map<String, Object> sanitize(Module module, Map<String, Object> body) {
        Map<String, Object> values = new LinkedHashMap<>();
        if (body == null) {
            return values;
        }
        body.forEach((column, value) -> {
            if ("id".equals(column) || !module.columns().contains(column)) {
                return;
            }
            if (value instanceof Map<?, ?> || value instanceof List<?>) {
                try {
                    values.put(column, objectMapper.writeValueAsString(value));
                } catch (Exception ignored) {
                    values.put(column, String.valueOf(value));
                }
                return;
            }
            if (value instanceof String text && text.isBlank()) {
                values.put(column, null);
                return;
            }
            values.put(column, value);
        });
        return values;
    }

    /** 字段名统一方括号，规避 type/describe/database/version 等关键字冲突。 */
    public static String q(String column) {
        return "[" + column + "]";
    }

    private static String camelToSnake(String key) {
        StringBuilder sb = new StringBuilder();
        for (char c : key.toCharArray()) {
            if (Character.isUpperCase(c)) {
                sb.append('_').append(Character.toLowerCase(c));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
