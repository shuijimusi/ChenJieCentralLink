package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.common.UserCodes;
import com.anyvcentrallink.server.entity.DataFieldPermissionEntity;
import com.anyvcentrallink.server.entity.DataPermissionSourceEntity;
import com.anyvcentrallink.server.entity.DataTablePermissionEntity;
import com.anyvcentrallink.server.entity.UserEntity;
import com.anyvcentrallink.server.repository.DataFieldPermissionRepository;
import com.anyvcentrallink.server.repository.DataPermissionSourceRepository;
import com.anyvcentrallink.server.repository.DataTablePermissionRepository;
import com.anyvcentrallink.server.repository.UserRepository;
import lombok.RequiredArgsConstructor;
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
import java.util.concurrent.ConcurrentHashMap;

/**
 * 统一数据权限（表级 + 操作级 + 字段级）：
 * <ul>
 *   <li>表在 data_table_permissions 里没有任何记录 → 四个动作全开放（无来源品牌默认全开放）；</li>
 *   <li>有记录 → 逐动作取并集，用户任一角色命中的行该动作为 Y 才放行；</li>
 *   <li>字段同理：无记录即可见可写，有记录按 allowed_roles 可见、can_edit=Y 可写；</li>
 *   <li>无角色用户视为最宽权限；用户名带 ERP 去重后缀（0000_2）时按工号 0000 归一。</li>
 * </ul>
 * 加工表可通过 data_permission_sources 关联原始表，按原始表规则过滤。
 */
@Service
@RequiredArgsConstructor
public class DataPermissionService {

    private static final long CACHE_TTL_MS = 5_000L;

    public enum Action {
        VIEW, CREATE, UPDATE, DELETE;

        public static Action of(String value) {
            if (value == null) {
                return VIEW;
            }
            return switch (value.trim().toLowerCase(Locale.ROOT)) {
                case "create", "insert", "add", "new" -> CREATE;
                case "update", "edit", "modify" -> UPDATE;
                case "delete", "remove" -> DELETE;
                default -> VIEW;
            };
        }

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public record TableRule(Set<String> roles, boolean view, boolean create, boolean update,
                            boolean delete, String source) {
    }

    public record FieldRule(Set<String> roles, boolean canView, boolean canEdit, String source) {
    }

    private record CachedRules(List<TableRule> tables, Map<String, FieldRule> fields, long at) {
        boolean fresh() {
            return System.currentTimeMillis() - at < CACHE_TTL_MS;
        }
    }

    private final DataFieldPermissionRepository fieldPermissionRepository;
    private final DataTablePermissionRepository tablePermissionRepository;
    private final DataPermissionSourceRepository permissionSourceRepository;
    private final UserRepository userRepository;

    private final Map<String, CachedRules> cache = new ConcurrentHashMap<>();

    /* ------------------------------ 身份 ------------------------------ */

    public Set<String> codesOf(String username) {
        return UserCodes.candidates(username);
    }

    /**
     * 用户角色：先按原用户名，再按 ERP 工号（0000_2 → 0000）合并，
     * 保证入口加了去重后缀也能命中 ERP 同步下来的角色。
     */
    public Set<String> resolveRoles(String username) {
        Set<String> roles = new LinkedHashSet<>();
        for (String code : UserCodes.candidates(username)) {
            UserEntity user = userRepository.findFirstByUsername(code).orElse(null);
            if (user == null || user.getRoles() == null) {
                continue;
            }
            roles.addAll(user.getRoles());
        }
        return roles;
    }

    /* ------------------------------ 规则读取 ------------------------------ */

    private String mappedDatabase(String database, String table) {
        DataPermissionSourceEntity mapping = permissionSourceRepository
                .findFirstByTargetDatabaseAndTargetTable(database, table).orElse(null);
        return mapping == null ? database : mapping.getSourceDatabase();
    }

    private String mappedTable(String database, String table) {
        DataPermissionSourceEntity mapping = permissionSourceRepository
                .findFirstByTargetDatabaseAndTargetTable(database, table).orElse(null);
        return mapping == null ? table : mapping.getSourceTable();
    }

    private String cacheKey(String database, String table) {
        return (database == null ? "" : database.trim().toLowerCase(Locale.ROOT)) + "."
                + (table == null ? "" : table.trim().toLowerCase(Locale.ROOT));
    }

    public void invalidate() {
        cache.clear();
    }

    public void invalidate(String database, String table) {
        cache.remove(cacheKey(database, table));
    }

    public List<TableRule> tableRules(String database, String table) {
        return rulesOf(database, table).tables();
    }

    public Map<String, FieldRule> fieldRules(String database, String table) {
        return rulesOf(database, table).fields();
    }

    private CachedRules rulesOf(String database, String table) {
        String key = cacheKey(database, table);
        CachedRules cached = cache.get(key);
        if (cached != null && cached.fresh()) {
            return cached;
        }
        String db = mappedDatabase(database, table);
        String tb = mappedTable(database, table);
        List<TableRule> tableRules = new ArrayList<>();
        for (DataTablePermissionEntity item
                : tablePermissionRepository.findByDatabaseNameAndTableName(db, tb)) {
            tableRules.add(new TableRule(
                    new LinkedHashSet<>(UserSyncService.splitRoles(item.getAllowedRoles())),
                    yes(item.getCanView()), yes(item.getCanCreate()),
                    yes(item.getCanUpdate()), yes(item.getCanDelete()),
                    item.getSource() == null ? "MANUAL" : item.getSource()));
        }
        Map<String, FieldRule> fieldRules = new LinkedHashMap<>();
        for (DataFieldPermissionEntity item
                : fieldPermissionRepository.findByDatabaseNameAndTableNameOrderByFieldNameAsc(db, tb)) {
            if (item.getFieldName() == null || item.getFieldName().isBlank()) {
                continue;
            }
            fieldRules.put(item.getFieldName().toLowerCase(Locale.ROOT), new FieldRule(
                    new LinkedHashSet<>(UserSyncService.splitRoles(item.getAllowedRoles())),
                    item.getCanView() == null || item.getCanView().isBlank() || yes(item.getCanView()),
                    yes(item.getCanEdit()),
                    item.getSource() == null ? "MANUAL" : item.getSource()));
        }
        CachedRules built = new CachedRules(tableRules, fieldRules, System.currentTimeMillis());
        cache.put(key, built);
        return built;
    }

    /** 兼容旧调用：字段 -> 可见角色集合。 */
    public Map<String, Set<String>> rulesFor(String database, String table) {
        Map<String, Set<String>> result = new LinkedHashMap<>();
        for (Map.Entry<String, FieldRule> entry : fieldRules(database, table).entrySet()) {
            result.put(entry.getKey(), entry.getValue().roles());
        }
        return result;
    }

    /* ------------------------------ 判定 ------------------------------ */

    public boolean isUnrestricted(Set<String> roles) {
        return roles == null || roles.isEmpty();
    }

    /** 表 + 动作是否放行；表没有任何规则时视为全开放。 */
    public boolean allowed(Set<String> roles, String database, String table, Action action) {
        if (isUnrestricted(roles)) {
            return true;
        }
        List<TableRule> rules = tableRules(database, table);
        if (rules.isEmpty()) {
            return true;
        }
        for (TableRule rule : rules) {
            if (!matches(rule.roles(), roles)) {
                continue;
            }
            boolean granted = switch (action) {
                case VIEW -> rule.view();
                case CREATE -> rule.create();
                case UPDATE -> rule.update();
                case DELETE -> rule.delete();
            };
            if (granted) {
                return true;
            }
        }
        return false;
    }

    public Map<String, Boolean> tableActions(Set<String> roles, String database, String table) {
        Map<String, Boolean> result = new LinkedHashMap<>();
        for (Action action : Action.values()) {
            result.put(action.key(), allowed(roles, database, table, action));
        }
        return result;
    }

    /** 只读判断表是否受控（有规则）。 */
    public boolean controlled(String database, String table) {
        return !tableRules(database, table).isEmpty();
    }

    /** MIRRORED=ERP 镜像（平台内不可编辑），LOCAL=平台自建，OPEN=无来源全开放。 */
    public String modeOf(String database, String table) {
        List<TableRule> rules = tableRules(database, table);
        if (rules.isEmpty()) {
            return "OPEN";
        }
        for (TableRule rule : rules) {
            if (!"MANUAL".equalsIgnoreCase(rule.source())) {
                return "MIRRORED";
            }
        }
        return "LOCAL";
    }

    public boolean fieldVisible(Set<String> roles, String database, String table, String field) {
        if (isUnrestricted(roles) || field == null) {
            return true;
        }
        FieldRule rule = fieldRules(database, table).get(field.toLowerCase(Locale.ROOT));
        return rule == null || (rule.canView() && matches(rule.roles(), roles));
    }

    public boolean fieldEditable(Set<String> roles, String database, String table, String field) {
        if (isUnrestricted(roles) || field == null) {
            return true;
        }
        FieldRule rule = fieldRules(database, table).get(field.toLowerCase(Locale.ROOT));
        return rule == null || (rule.canEdit() && matches(rule.roles(), roles));
    }

    /** 批量算隐藏字段（小写名），供目录/取数过滤使用。 */
    public Set<String> hiddenFields(String database, String table, Set<String> roles,
                                    java.util.Collection<String> fields) {
        Set<String> hidden = new LinkedHashSet<>();
        if (isUnrestricted(roles) || fields == null || fields.isEmpty()) {
            return hidden;
        }
        Map<String, FieldRule> rules = fieldRules(database, table);
        if (rules.isEmpty()) {
            return hidden;
        }
        for (String field : fields) {
            if (field == null) {
                continue;
            }
            FieldRule rule = rules.get(field.toLowerCase(Locale.ROOT));
            if (rule != null && (!rule.canView() || !matches(rule.roles(), roles))) {
                hidden.add(field.toLowerCase(Locale.ROOT));
            }
        }
        return hidden;
    }

    /** 表级动作校验：不通过直接 403，提示里带表名与缺失的动作。 */
    public void require(Set<String> roles, String database, String table, Action action) {
        if (!allowed(roles, database, table, action)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "无权对表 " + database + "." + table + " 执行「" + actionLabel(action) + "」操作");
        }
    }

    public void requireView(Set<String> roles, String database, String table) {
        require(roles, database, table, Action.VIEW);
    }

    public String actionLabel(Action action) {
        return switch (action) {
            case VIEW -> "查看";
            case CREATE -> "新增";
            case UPDATE -> "修改";
            case DELETE -> "删除";
        };
    }

    private boolean matches(Set<String> ruleRoles, Set<String> userRoles) {
        if (ruleRoles == null || ruleRoles.isEmpty()) {
            return true;
        }
        return !Collections.disjoint(ruleRoles, userRoles);
    }

    public static boolean yes(String value) {
        return "Y".equalsIgnoreCase(value) || "1".equalsIgnoreCase(value)
                || "true".equalsIgnoreCase(value);
    }

    /* ------------------------------ 上下文过滤 ------------------------------ */

    public Filtered filter(PklService.PklData data, String database, String table,
                           List<String> requestedFields, Set<String> roles) {
        Map<String, FieldRule> rules = isUnrestricted(roles) ? Map.of() : fieldRules(database, table);
        List<PklService.PklColumn> columns = new ArrayList<>();
        List<String> hidden = new ArrayList<>();
        for (PklService.PklColumn column : data.columns()) {
            if (!requestedFields.isEmpty()
                    && requestedFields.stream().noneMatch(f -> f.equalsIgnoreCase(column.name()))) {
                continue;
            }
            FieldRule rule = rules.get(column.name().toLowerCase(Locale.ROOT));
            if (rule != null && (!rule.canView() || !matches(rule.roles(), roles))) {
                hidden.add(column.name());
                continue;
            }
            columns.add(column);
        }
        List<String> names = columns.stream().map(PklService.PklColumn::name).toList();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> row : data.rows()) {
            Map<String, Object> filtered = new LinkedHashMap<>();
            for (String name : names) {
                filtered.put(name, row.get(name));
            }
            rows.add(filtered);
        }
        return new Filtered(columns, rows, hidden, data.total(), data.missing());
    }

    public record Filtered(List<PklService.PklColumn> columns, List<Map<String, Object>> rows,
                           List<String> hiddenFields, long total, boolean missing) {
    }
}
