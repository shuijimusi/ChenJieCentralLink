package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.repository.SystemSettingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 平台内置系统工具（永久发布）：
 * resolve_skill：工具一，按技能名命中历史在用表，未命中走关键词搜索；
 * query_pkl：工具二，按 pkl 查询数据源数据，字段权限在返回前过滤；越出技能表需带 reason 修正；
 * save_pkl：把数据落盘为 pkl，写入前会剔除当前用户无权访问的字段。
 */
@Service
@RequiredArgsConstructor
public class SystemToolService {

    private final PklService pklService;
    private final DataPermissionService permissionService;
    private final SystemSettingRepository settingRepository;
    private final SkillResolveService skillResolveService;
    private final AccountSetService accountSetService;
    private final TableAliasService tableAliasService;
    private final SourceTableEnsureService ensureService;
    private final SchemaMetadataService schemaMetadataService;
    private final AppPageBuilderService pageBuilderService;
    private final AppPortalPublishService portalPublishService;

    public Map<String, Object> execute(String toolName, Map<String, Object> params,
                                       String userName, String sessionId) {
        if ("resolve_skill".equals(toolName)) {
            return resolveSkill(params, userName, sessionId);
        }
        if ("query_pkl".equals(toolName)) {
            return query(params, userName, sessionId);
        }
        if ("save_pkl".equals(toolName)) {
            return save(params, userName);
        }
        if ("table_relations".equals(toolName)) {
            return tableRelations(params, userName);
        }
        if ("app_page_builder".equals(toolName)) {
            String mode = firstText(params.get("mode"));
            if (mode.isEmpty()) {
                mode = "context";
            }
            if ("publish".equalsIgnoreCase(mode)) {
                // AI 应用发布：读取本机 HTML、发布应用、同步企业门户外链（有则更新、无则新建）
                return portalPublishService.publish(params);
            }
            String appId = firstText(params.get("appId"), params.get("app_id"));
            if (appId.isEmpty()) {
                throw new IllegalArgumentException("缺少 appId");
            }
            String html = firstText(params.get("html"));
            String resourceKey = firstText(params.get("resourceKey"), params.get("resource_key"));
            boolean keep = "true".equalsIgnoreCase(firstText(params.get("keepPreviewData"), params.get("keep_preview_data")));
            return pageBuilderService.execute(appId, mode, html, resourceKey, keep);
        }
        throw new IllegalArgumentException("未知系统工具: " + toolName);
    }

    private Map<String, Object> resolveSkill(Map<String, Object> params, String userName, String sessionId) {
        String requested = firstText(params.get("accountSet"), params.get("account_set"));
        String skillName = firstText(params.get("skillName"), params.get("skill_name"));
        String keyword = firstText(params.get("keyword"), params.get("keywords"));
        List<Map<String, Object>> all = accountSetService.catalog();
        if (all.isEmpty()) {
            return message("尚未配置账套：请先在「数据库连接」中接入各账套库并填写账套编码/名称。");
        }
        AccountSetService.AccountSet account = null;
        if (requested.isEmpty()) {
            if (all.size() > 1) {
                return needAccountSet("检测到多个账套，请先指定 accountSet", all);
            }
            account = accountSetService.find(String.valueOf(all.get(0).get("code")));
        } else {
            account = accountSetService.find(requested);
            if (account == null) {
                return unknownAccountSet(requested, all);
            }
        }
        Map<String, Object> result = skillResolveService.resolve(account.code(), account.database(),
                skillName, keyword, userName, sessionId);
        result.put("accountSetName", account.name());
        return result;
    }

    private Map<String, Object> query(Map<String, Object> params, String userName, String sessionId) {
        String requested = firstText(params.get("accountSet"), params.get("account_set"));
        String database = firstText(params.get("database"));
        List<Map<String, Object>> all = accountSetService.catalog();
        AccountSetService.AccountSet account;
        if (!requested.isEmpty()) {
            account = accountSetService.find(requested);
            if (account == null) {
                return unknownAccountSet(requested, all);
            }
            if (database.isEmpty()) {
                database = account.database();
            } else if (!database.equalsIgnoreCase(account.database())) {
                return message("账套 " + account.code() + "（" + account.name() + "）对应库为 "
                        + account.database() + "，与入参 database=" + database + " 不一致，请只传 accountSet。");
            }
        } else if (!database.isEmpty()) {
            // 兼容旧调用：只传 database 时按库反查账套
            account = accountSetService.findByDatabase(database);
        } else {
            if (all.isEmpty()) {
                return message("尚未配置账套：请先在「数据库连接」中接入各账套库并填写账套编码/名称。");
            }
            if (all.size() > 1) {
                return needAccountSet("检测到多个账套，请先指定 accountSet 或 database", all);
            }
            account = accountSetService.find(String.valueOf(all.get(0).get("code")));
            database = account.database();
        }
        if (database.isEmpty()) {
            return message("未能确定数据库名，请传 accountSet 或 database。");
        }
        String table = required(params, "table");
        TableAliasService.Resolved alias = tableAliasService.resolve(database, table);
        String rawTable = alias.rawTable().isEmpty() ? table : alias.rawTable();
        List<String> fields = split(params.get("fields")).stream()
                .map(field -> tableAliasService.toOriginalField(alias, field))
                .toList();
        int limit = intValue(params.get("limit"), intSetting("mcp.preview_rows", 20));
        limit = Math.min(Math.max(limit, 1), 500);

        Set<String> roles = permissionService.resolveRoles(userName);
        int readLimit = Math.min(Math.max(limit * 20, 200), 5000);
        // MCP 查询取全量数据时自动接入源表：无 pkl 触发首次全量（插队），有 pkl 直接复用
        SourceTableEnsureService.EnsureResult ensured = ensureService.ensure(database, rawTable);
        PklService.PklData data = pklService.read(database, rawTable, readLimit);
        DataPermissionService.Filtered filtered = permissionService.filter(data, database, rawTable, fields, roles);

        List<Map<String, Object>> rows = new ArrayList<>();
        int cellMax = intSetting("mcp.cell_max_chars", 100);
        for (Map<String, Object> row : filtered.rows()) {
            Map<String, Object> value = truncateRow(row, cellMax);
            Map<String, Object> renamed = new LinkedHashMap<>();
            for (Map.Entry<String, Object> entry : value.entrySet()) {
                renamed.put(tableAliasService.toAliasField(alias, entry.getKey()), entry.getValue());
            }
            rows.add(renamed);
            if (rows.size() >= limit) {
                break;
            }
        }
        List<String> columns = filtered.columns().stream()
                .map(column -> tableAliasService.toAliasField(alias, column.name()))
                .toList();
        List<String> hiddenFields = filtered.hiddenFields().stream()
                .map(field -> tableAliasService.toAliasField(alias, field))
                .toList();
        boolean missing = filtered.missing();
        String accountCode = account == null ? "" : account.code();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("tool", "query_pkl");
        result.put("accountSet", accountCode);
        result.put("accountSetName", account == null ? "" : account.name());
        result.put("database", database);
        result.put("table", alias.displayTable().isEmpty() ? rawTable : alias.displayTable());
        result.put("tableName", rawTable);
        result.put("connectionName", alias.connectionName());
        result.put("columns", columns);
        result.put("rows", rows);
        result.put("total", filtered.total());
        result.put("returned", rows.size());
        result.put("hiddenFields", hiddenFields);
        result.put("missing", missing);
        result.put("autoJoined", ensured.autoJoined());
        result.put("syncing", ensured.syncing());
        if (missing) {
            result.put("hint", ensured.message());
        }
        result.put("skill", skillResolveService.noteQuery(accountCode, database, rawTable,
                params.get("reason"), userName, sessionId));
        result.put("sessionId", sessionId);
        return result;
    }

    /** 工具三：取某张表的关系网络（引用了谁、谁引用它），只读平台元数据，不连源库。 */
    @SuppressWarnings("unchecked")
    private Map<String, Object> tableRelations(Map<String, Object> params, String userName) {
        String requested = firstText(params.get("accountSet"), params.get("account_set"));
        String database = firstText(params.get("database"));
        String table = firstText(params.get("table"));
        if (table.isEmpty()) {
            return message("table 不能为空");
        }
        List<Map<String, Object>> all = accountSetService.catalog();
        AccountSetService.AccountSet account;
        if (!requested.isEmpty()) {
            account = accountSetService.find(requested);
            if (account == null) {
                return unknownAccountSet(requested, all);
            }
            database = account.database();
        } else if (!database.isEmpty()) {
            account = accountSetService.findByDatabase(database);
        } else {
            if (all.isEmpty()) {
                return message("尚未配置账套：请先在「数据库连接」中接入各账套库并填写账套编码/名称。");
            }
            if (all.size() > 1) {
                return needAccountSet("检测到多个账套，请先指定 accountSet 或 database", all);
            }
            account = accountSetService.find(String.valueOf(all.get(0).get("code")));
            database = account.database();
        }
        int depth = intValue(params.get("depth"), 1);
        Map<String, Object> result = new LinkedHashMap<>(
                schemaMetadataService.relations(database, table, depth));
        result.put("tool", "table_relations");
        result.put("accountSet", account == null ? "" : account.code());
        result.put("accountSetName", account == null ? "" : account.name());

        // 字段权限：不可见字段整列从节点里剔除，与 query_pkl 同口径
        Set<String> roles = permissionService.resolveRoles(userName);
        Object rawNodes = result.get("nodes");
        List<String> hidden = new ArrayList<>();
        if (rawNodes instanceof List<?> list) {
            for (Object rawNode : list) {
                if (!(rawNode instanceof Map<?, ?> node)) {
                    continue;
                }
                String nodeTable = String.valueOf(node.get("table"));
                Map<String, Set<String>> rules = permissionService.rulesFor(database, nodeTable);
                List<Map<String, Object>> visible = new ArrayList<>();
                Object rawColumns = node.get("columns");
                if (rawColumns instanceof List<?> columns) {
                    for (Object rawColumn : columns) {
                        if (!(rawColumn instanceof Map<?, ?> column)) {
                            continue;
                        }
                        String name = String.valueOf(column.get("name"));
                        Set<String> allowed = rules.get(name.toLowerCase(Locale.ROOT));
                        if (allowed != null && !allowed.isEmpty() && java.util.Collections.disjoint(allowed, roles)) {
                            hidden.add(nodeTable + "." + name);
                            continue;
                        }
                        visible.add((Map<String, Object>) column);
                    }
                }
                ((Map<String, Object>) node).put("columns", visible);
            }
        }
        result.put("hiddenFields", hidden);
        return result;
    }

    /** 多账套未指定时的统一返回：列出可选账套，让智能体下一轮带上 accountSet。 */    private Map<String, Object> needAccountSet(String hint, List<Map<String, Object>> all) {
        Map<String, Object> result = message(hint + "；可选账套：" + accountListText(all));
        result.put("needAccountSet", true);
        result.put("accountSets", all);
        return result;
    }

    private Map<String, Object> unknownAccountSet(String requested, List<Map<String, Object>> all) {
        Map<String, Object> result = message("未知账套「" + requested + "」；可选账套：" + accountListText(all));
        result.put("needAccountSet", true);
        result.put("accountSets", all);
        return result;
    }

    private Map<String, Object> message(String hint) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("matched", false);
        result.put("hint", hint);
        return result;
    }

    private String accountListText(List<Map<String, Object>> all) {
        List<String> items = new ArrayList<>();
        for (Map<String, Object> item : all) {
            items.add(item.get("code") + "(" + item.get("name") + " → " + item.get("database") + ")");
        }
        return String.join("、", items);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> save(Map<String, Object> params, String userName) {
        String database = required(params, "database");
        String table = required(params, "table");
        Object rawRows = params.get("rows");
        if (!(rawRows instanceof List<?> list) || list.isEmpty()) {
            throw new IllegalArgumentException("rows 不能为空");
        }
        String mode = params.get("mode") == null ? "append" : String.valueOf(params.get("mode"));
        String primaryKey = params.get("primaryKey") == null ? null : String.valueOf(params.get("primaryKey"));
        TableAliasService.Resolved alias = tableAliasService.resolve(database, table);
        String rawTable = alias.rawTable().isEmpty() ? table : alias.rawTable();

        Set<String> roles = permissionService.resolveRoles(userName);
        Map<String, Set<String>> rules = permissionService.rulesFor(database, rawTable);
        List<String> stripped = new ArrayList<>();
        List<Map<String, Object>> rows = new ArrayList<>();
        List<String> columns = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> map)) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String key = tableAliasService.toOriginalField(alias, String.valueOf(entry.getKey()));
                Set<String> allowed = rules.get(key.toLowerCase(Locale.ROOT));
                if (allowed != null && !allowed.isEmpty() && java.util.Collections.disjoint(allowed, roles)) {
                    if (!stripped.contains(key)) {
                        stripped.add(key);
                    }
                    continue;
                }
                row.put(key, entry.getValue());
                if (!columns.contains(key)) {
                    columns.add(key);
                }
            }
            rows.add(row);
        }
        long total;
        if ("overwrite".equalsIgnoreCase(mode)) {
            total = pklService.write(database, rawTable, columns, rows);
        } else {
            total = pklService.append(pklService.resolve(database, rawTable), columns, rows, primaryKey);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("tool", "save_pkl");
        result.put("ok", true);
        result.put("database", database);
        result.put("table", alias.displayTable().isEmpty() ? rawTable : alias.displayTable());
        result.put("tableName", rawTable);
        result.put("connectionName", alias.connectionName());
        result.put("mode", mode);
        result.put("written", rows.size());
        result.put("total", total);
        result.put("strippedFields", stripped);
        result.put("updatedAt", TimeUtil.now());
        return result;
    }

    private boolean matches(Map<String, Object> row, Map<String, Object> equality) {
        if (equality.isEmpty()) {
            return true;
        }
        for (Map.Entry<String, Object> entry : equality.entrySet()) {
            Object actual = row.get(entry.getKey());
            if (actual == null || !String.valueOf(actual).equals(String.valueOf(entry.getValue()))) {
                return false;
            }
        }
        return true;
    }

    private Map<String, Object> truncateRow(Map<String, Object> row, int cellMax) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            Object value = entry.getValue();
            if (value instanceof String text && text.length() > cellMax) {
                result.put(entry.getKey(), text.substring(0, cellMax) + "...");
            } else {
                result.put(entry.getKey(), value);
            }
        }
        return result;
    }

    private String required(Map<String, Object> params, String key) {
        Object value = params.get(key);
        if (value == null || String.valueOf(value).isBlank()) {
            throw new IllegalArgumentException(key + " 不能为空");
        }
        return String.valueOf(value).trim();
    }

    private List<String> split(Object value) {
        List<String> list = new ArrayList<>();
        if (value == null) {
            return list;
        }
        if (value instanceof List<?> items) {
            for (Object item : items) {
                String text = String.valueOf(item).trim();
                if (!text.isEmpty()) {
                    list.add(text);
                }
            }
            return list;
        }
        for (String item : String.valueOf(value).split(",")) {
            String text = item.trim();
            if (!text.isEmpty()) {
                list.add(text);
            }
        }
        return list;
    }

    private String firstText(Object... values) {
        for (Object value : values) {
            if (value != null && !String.valueOf(value).isBlank()) {
                return String.valueOf(value).trim();
            }
        }
        return "";
    }

    private int intValue(Object value, int fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private int intSetting(String key, int fallback) {
        return settingRepository.findById(key)
                .map(item -> intValue(item.getValue(), fallback))
                .orElse(fallback);
    }
}
