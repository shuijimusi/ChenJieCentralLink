package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.McpSkillTableEntity;
import com.anyvcentrallink.server.repository.SystemSettingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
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
@Slf4j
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
    private final SystemCatalogService catalogService;
    private final TableDataService tableDataService;

    @Value("${anyvcentrallink.mcp.script-dir}")
    private String defaultScriptDir;

    public Map<String, Object> execute(String toolName, Map<String, Object> params,
                                       String userName, String sessionId) {
        if ("search_datasheets".equals(toolName)) {
            return searchDatasheets(params, userName, sessionId);
        }
        if ("fetch_table_data".equals(toolName)) {
            return fetchTableData(params, userName, sessionId);
        }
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

    /* ============================ 新工具一：search_datasheets ============================ */

    /**
     * 技能名 + 关键词必传。技能命中直接给该技能的最优表集、一层关系，并把 pkl 批量落到会话目录；
     * 未命中按关键词检索（连接名参与匹配），固定返回前 5 张表的全部字段与逻辑外键。
     */
    private Map<String, Object> searchDatasheets(Map<String, Object> params, String userName, String sessionId) {
        String skillName = required(params, "skillName");
        String keyword = required(params, "keyword");
        String reason = firstText(params.get("reason"));
        Path dir = sessionDir(firstText(params.get("scriptDir")), sessionId);

        Set<String> roles = permissionService.resolveRoles(userName);
        boolean unrestricted = roles.isEmpty();

        List<SystemCatalogService.TableHit> skillHits = new ArrayList<>();
        Set<String> skillKeys = new LinkedHashSet<>();
        for (McpSkillTableEntity entity : skillResolveService.tables(skillName)) {
            SystemCatalogService.TableHit hit = catalogService.findByTable(
                    entity.getDatabaseName(), entity.getTableName());
            if (hit == null) {
                continue;
            }
            if (skillKeys.add((hit.database() + "." + hit.table()).toLowerCase(Locale.ROOT))) {
                skillHits.add(hit);
            }
        }

        List<SystemCatalogService.TableHit> tables = new ArrayList<>();
        List<SystemCatalogService.TableHit> suggested = new ArrayList<>();
        boolean matched = !skillHits.isEmpty();
        String source = matched ? "skill" : "keyword";

        if (matched) {
            List<SystemCatalogService.TableHit> narrowed = new ArrayList<>();
            for (SystemCatalogService.TableHit hit : skillHits) {
                if (catalogService.matchesKeyword(hit, keyword)) {
                    narrowed.add(hit);
                }
            }
            tables = narrowed.isEmpty() ? skillHits : narrowed;
            for (SystemCatalogService.TableHit hit : catalogService.search(keyword, 5)) {
                String key = (hit.database() + "." + hit.table()).toLowerCase(Locale.ROOT);
                if (!skillKeys.contains(key)) {
                    suggested.add(hit);
                }
            }
            skillResolveService.rememberSession(sessionId, skillName, new ArrayList<>(skillKeys));
        } else {
            tables = catalogService.search(keyword, 5);
        }

        // 表级权限：无权查看的表不出现在技能结果/候选里，只回报被拦截的数量
        List<String> blockedTables = new ArrayList<>();
        tables = filterVisibleTables(tables, roles, blockedTables);
        suggested = filterVisibleTables(suggested, roles, blockedTables);

        // 技能返回不完善：关键词搜到技能外的新表 → 明确提示；带 reason 才写回技能（有守卫）
        Map<String, Object> optimized = null;
        if (!suggested.isEmpty() && !reason.isEmpty()) {
            List<Map<String, Object>> records = new ArrayList<>();
            for (SystemCatalogService.TableHit hit : suggested) {
                records.add(skillResolveService.optimize(skillName, "", hit.database(), hit.table(),
                        reason, userName, sessionId));
            }
            optimized = new LinkedHashMap<>();
            optimized.put("reason", reason);
            optimized.put("records", records);
        }

        List<Map<String, Object>> tablePayloads = new ArrayList<>();
        List<String> files = new ArrayList<>();
        List<String> syncing = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        List<String> hiddenReport = new ArrayList<>();
        for (SystemCatalogService.TableHit hit : tables) {
            List<SystemCatalogService.ColumnInfo> columns = visibleColumns(hit, roles, unrestricted);
            tablePayloads.add(tablePayload(hit, columns, warnings));
            hiddenReport.addAll(hiddenOf(hit, roles, unrestricted));
            if (matched) {
                Materialized materialized = materialize(hit, dir, roles, unrestricted);
                if (materialized.ready() && materialized.path() != null) {
                    files.add(materialized.path().toString());
                } else {
                    syncing.add(hit.display());
                }
            }
        }
        List<Map<String, Object>> suggestedPayloads = new ArrayList<>();
        for (SystemCatalogService.TableHit hit : suggested) {
            List<SystemCatalogService.ColumnInfo> columns = visibleColumns(hit, roles, unrestricted);
            suggestedPayloads.add(tablePayload(hit, columns, warnings));
        }

        List<SystemCatalogService.TableHit> relationHits = new ArrayList<>(tables);
        relationHits.addAll(suggested);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("tool", "search_datasheets");
        result.put("matched", matched);
        result.put("source", source);
        result.put("skillName", skillName);
        result.put("keyword", keyword);
        result.put("tables", tablePayloads);
        result.put("suggestedTables", suggestedPayloads);
        result.put("relations", catalogService.relations(relationHits));
        result.put("files", files);
        result.put("syncing", syncing);
        result.put("warnings", warnings);
        result.put("hiddenFields", hiddenReport);
        if (!blockedTables.isEmpty()) {
            result.put("blockedTables", blockedTables);
        }
        if (optimized != null) {
            result.put("skillOptimized", optimized);
        }
        result.put("sessionId", sessionId == null ? "" : sessionId);
        result.put("hint", searchHint(matched, tables, suggested, reason));
        if (tables.isEmpty() && suggested.isEmpty() && !blockedTables.isEmpty()) {
            result.put("hint", "命中 " + blockedTables.size() + " 张表，但当前角色没有查看权限："
                    + String.join("、", blockedTables) + "。如需开通，请联系管理员在「权限管理 → 表权限」里授权。");
        }
        return result;
    }

    private List<SystemCatalogService.TableHit> filterVisibleTables(List<SystemCatalogService.TableHit> hits,
                                                                   Set<String> roles, List<String> blocked) {
        if (hits == null || hits.isEmpty() || roles.isEmpty()) {
            return hits == null ? new ArrayList<>() : hits;
        }
        List<SystemCatalogService.TableHit> visible = new ArrayList<>();
        for (SystemCatalogService.TableHit hit : hits) {
            if (permissionService.allowed(roles, hit.database(), hit.table(), DataPermissionService.Action.VIEW)) {
                visible.add(hit);
            } else {
                blocked.add(hit.display());
            }
        }
        return visible;
    }

    private String searchHint(boolean matched, List<SystemCatalogService.TableHit> tables,
                              List<SystemCatalogService.TableHit> suggested, String reason) {
        if (tables.isEmpty() && suggested.isEmpty()) {
            return "没有命中任何表：请更换关键词（用业务名词或「连接名+别名」），或先在数据源数据里接入该表。";
        }
        if (matched) {
            if (!suggested.isEmpty() && reason.isEmpty()) {
                return "技能已命中，但关键词还搜到技能外的表：" + displayList(suggested)
                        + "。若确属该技能必需，请带 reason 再调用一次，系统会补进技能。";
            }
            return "技能已命中，pkl 已按会话目录落好，直接读文件即可；筛选/汇总请在脚本里用 pandas 处理。";
        }
        return "技能表为空，已按关键词返回候选表。确认后调用 fetch_table_data（table + scriptDir）。";
    }

    private String displayList(List<SystemCatalogService.TableHit> hits) {
        List<String> names = new ArrayList<>();
        for (SystemCatalogService.TableHit hit : hits) {
            names.add(hit.display());
        }
        return String.join("、", names);
    }

    private Map<String, Object> tablePayload(SystemCatalogService.TableHit hit,
                                             List<SystemCatalogService.ColumnInfo> columns, List<String> warnings) {
        List<String> labelled = new ArrayList<>();
        for (SystemCatalogService.ColumnInfo column : columns) {
            labelled.add(column.labelled());
        }
        List<String> conflicts = catalogService.sameNameConflicts(columns);
        warnings.addAll(conflicts);

        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", hit.id());
        item.put("name", hit.table());
        item.put("display", hit.display());
        item.put("sourceType", hit.sourceType());
        item.put("connection", hit.connection());
        item.put("database", hit.database());
        item.put("tableType", hit.tableType());
        item.put("column_count", columns.size());
        item.put("columns", labelled);
        item.put("lookups", catalogService.lookups(hit, columns));
        item.put("warnings", conflicts);
        return item;
    }

    private List<String> hiddenOf(SystemCatalogService.TableHit hit, Set<String> roles, boolean unrestricted) {
        List<String> result = new ArrayList<>();
        Set<String> hidden = hiddenColumnNames(hit, roles, unrestricted);
        if (hidden.isEmpty()) {
            return result;
        }
        for (SystemCatalogService.ColumnInfo column : catalogService.columns(hit)) {
            if (hidden.contains(column.name().toLowerCase(Locale.ROOT))) {
                result.add(hit.display() + "." + column.name());
            }
        }
        return result;
    }

    private List<SystemCatalogService.ColumnInfo> visibleColumns(SystemCatalogService.TableHit hit,
                                                                 Set<String> roles, boolean unrestricted) {
        List<SystemCatalogService.ColumnInfo> columns = catalogService.columns(hit);
        if (unrestricted) {
            return columns;
        }
        List<SystemCatalogService.ColumnInfo> visible = new ArrayList<>();
        for (SystemCatalogService.ColumnInfo column : columns) {
            if (permissionService.fieldVisible(roles, hit.database(), hit.table(), column.name())) {
                visible.add(column);
            }
        }
        return visible;
    }

    private Set<String> hiddenColumnNames(SystemCatalogService.TableHit hit,
                                          Set<String> roles, boolean unrestricted) {
        if (unrestricted) {
            return new LinkedHashSet<>();
        }
        List<String> names = new ArrayList<>();
        for (SystemCatalogService.ColumnInfo column : catalogService.columns(hit)) {
            names.add(column.name());
        }
        return permissionService.hiddenFields(hit.database(), hit.table(), roles, names);
    }

    /* ============================ 新工具二：fetch_table_data ============================ */

    /** 单表整表落盘：scriptDir 内生成「连接名+别名.pkl」，不做条件/列筛选，返回 K3 风格说明块。 */
    private Map<String, Object> fetchTableData(Map<String, Object> params, String userName, String sessionId) {
        String key = required(params, "table");
        String scriptDir = required(params, "scriptDir");
        Path dir = sessionDir(scriptDir, sessionId);

        SystemCatalogService.TableHit hit = catalogService.find(key);
        if (hit == null) {
            List<SystemCatalogService.TableHit> candidates = catalogService.candidates(key);
            if (candidates.isEmpty()) {
                throw new IllegalArgumentException("找不到表「" + key + "」，请先调用 search_datasheets 用关键词确认表名");
            }
            List<String> names = new ArrayList<>();
            for (SystemCatalogService.TableHit item : candidates) {
                names.add(item.display());
            }
            throw new IllegalArgumentException("表名「" + key + "」不唯一，请改用完整展示名："
                    + String.join("、", names));
        }

        Set<String> roles = permissionService.resolveRoles(userName);
        boolean unrestricted = roles.isEmpty();
        if (!permissionService.allowed(roles, hit.database(), hit.table(), DataPermissionService.Action.VIEW)) {
            throw new IllegalArgumentException("当前角色无权查看表「" + hit.display()
                    + "」，请联系管理员在「权限管理 → 表权限」里开通");
        }
        Materialized materialized = materialize(hit, dir, roles, unrestricted);
        if (!materialized.ready() || materialized.path() == null) {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("tool", "fetch_table_data");
            result.put("ok", false);
            result.put("table", hit.table());
            result.put("display", hit.display());
            result.put("syncing", true);
            result.put("hint", "该表首次全量尚未完成，平台正在桥接取数；稍后重试即可（第二次起直接命中缓存）");
            return result;
        }

        Path target = materialized.path();
        int previewRows = Math.max(1, intSetting("mcp.preview_rows", 3));
        PklService.PklData data = pklService.read(target, previewRows);
        List<SystemCatalogService.ColumnInfo> columns = visibleColumns(hit, roles, unrestricted);
        List<String> labels = new ArrayList<>();
        for (SystemCatalogService.ColumnInfo column : columns) {
            labels.add(column.labelled());
        }

        String skill = skillResolveService.sessionSkill(sessionId);
        boolean outsideSkill = !skill.isEmpty() && !skillResolveService.inSession(sessionId, hit.database(), hit.table());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("tool", "fetch_table_data");
        result.put("ok", true);
        result.put("table", hit.table());
        result.put("display", hit.display());
        result.put("sourceType", hit.sourceType());
        result.put("connection", hit.connection());
        result.put("database", hit.database());
        result.put("file", target.toString());
        result.put("rows", data.total());
        result.put("columns", columns.size());
        result.put("bytes", size(target));
        result.put("fetchedAt", TimeUtil.now());
        result.put("columnMap", columnMap(columns));
        result.put("preview", previewText(data, previewRows));
        result.put("block", fetchBlock(hit, target, data, columns, previewRows));
        result.put("skillName", skill);
        result.put("outsideSkill", outsideSkill);
        if (outsideSkill) {
            result.put("nextAction", "该表不在技能「" + skill + "」的表集内。若确属必需，请调用 search_datasheets"
                    + "（skillName + keyword + reason）补充技能表，系统会记录修正；否则请在脚本里说明数据来源。");
        }
        result.put("hint", "整表已落盘，筛选请在自己的脚本里用 pandas 处理；同一会话重复调用会直接命中平台缓存");
        return result;
    }

    private Map<String, String> columnMap(List<SystemCatalogService.ColumnInfo> columns) {
        Map<String, String> map = new LinkedHashMap<>();
        for (SystemCatalogService.ColumnInfo column : columns) {
            if (!column.label().equalsIgnoreCase(column.name())) {
                map.put(column.label(), column.name());
            }
        }
        return map;
    }

    private String fetchBlock(SystemCatalogService.TableHit hit, Path file, PklService.PklData data,
                              List<SystemCatalogService.ColumnInfo> columns, int previewRows) {
        StringBuilder block = new StringBuilder();
        block.append("\n--- 数据表: ").append(hit.display()).append(" ---\n");
        block.append("文件路径: ").append(file).append('\n');
        block.append("数据表描述: ").append(hit.sourceType());
        if (!hit.connection().isBlank()) {
            block.append(" / ").append(hit.connection());
        }
        if (!hit.database().isBlank()) {
            block.append(" / ").append(hit.database()).append('.').append(hit.table());
        }
        block.append('\n');
        block.append("数据形状: ").append(data.total()).append("行 x ").append(columns.size()).append("列\n");
        block.append("列名映射: ").append(columnMapText(columns)).append('\n');
        block.append("前").append(previewRows).append("行预览:\n").append(previewText(data, previewRows)).append('\n');
        block.append("列信息: ").append(columnInfoText(columns)).append('\n');
        block.append("读取方式: pd.read_pickle(r\"").append(file.getFileName()).append("\")");
        List<String> conflicts = catalogService.sameNameConflicts(columns);
        if (!conflicts.isEmpty()) {
            block.append("\n自查提示:\n");
            for (String conflict : conflicts) {
                block.append("  - ").append(conflict).append('\n');
            }
        }
        return block.toString().trim();
    }

    private String columnMapText(List<SystemCatalogService.ColumnInfo> columns) {
        List<String> items = new ArrayList<>();
        for (SystemCatalogService.ColumnInfo column : columns) {
            items.add(column.label().equalsIgnoreCase(column.name())
                    ? column.name() : column.label() + "=" + column.name());
        }
        return String.join(", ", items);
    }

    private String columnInfoText(List<SystemCatalogService.ColumnInfo> columns) {
        List<String> items = new ArrayList<>();
        for (SystemCatalogService.ColumnInfo column : columns) {
            items.add(column.name() + ":" + (column.type().isBlank() ? "text" : column.type())
                    + (column.pk() ? " PK" : ""));
        }
        return "{" + String.join(", ", items) + "}";
    }

    private String previewText(PklService.PklData data, int rows) {
        if (data == null || data.rows() == null || data.rows().isEmpty()) {
            return "（无数据）";
        }
        List<String> names = data.columnNames();
        StringBuilder text = new StringBuilder();
        text.append(String.join(" | ", names)).append('\n');
        int limit = Math.min(rows, data.rows().size());
        for (int i = 0; i < limit; i++) {
            Map<String, Object> row = data.rows().get(i);
            List<String> cells = new ArrayList<>();
            for (String name : names) {
                Object value = row.get(name);
                String cell = value == null ? "" : String.valueOf(value);
                if (cell.length() > 100) {
                    cell = cell.substring(0, 100) + "...";
                }
                cells.add(cell);
            }
            text.append(String.join(" | ", cells)).append('\n');
        }
        return text.toString().trim();
    }

    private record Materialized(Path path, boolean ready) {
    }

    /**
     * 落盘到会话目录：数据库/金蝶表读平台 pkl（首次慢、后续快），SQL/Excel 直接读源；
     * 有字段权限时重写成过滤后的 pkl，无权限直接文件拷贝（不丢精度）。
     */
    private Materialized materialize(SystemCatalogService.TableHit hit, Path dir,
                                     Set<String> roles, boolean unrestricted) {
        String fileName = safeFileName(hit.display()) + ".pkl";
        Path target = dir.resolve(fileName);
        try {
            if ("sql".equals(hit.sourceType()) || "excel".equals(hit.sourceType())) {
                Map<String, Object> payload = catalogService.readAll(hit);
                List<Map<String, Object>> rows = rowsOf(payload);
                List<String> columns = new ArrayList<>();
                if (payload.get("columns") instanceof List<?> list) {
                    for (Object item : list) {
                        Map<?, ?> column = item instanceof Map<?, ?> map ? map : Map.of();
                        Object name = column.get("name");
                        if (name != null && !String.valueOf(name).isBlank()) {
                            columns.add(String.valueOf(name));
                        }
                    }
                }
                Set<String> hidden = hiddenColumnNames(hit, roles, unrestricted);
                List<String> visible = new ArrayList<>();
                for (String column : columns) {
                    if (!hidden.contains(column.toLowerCase(Locale.ROOT))) {
                        visible.add(column);
                    }
                }
                List<Map<String, Object>> stripRows = strip(rows, hidden);
                pklService.write(target, visible, stripRows);
                return new Materialized(target, Files.exists(target));
            }

            ensureService.ensure(hit.database(), hit.table());
            Path source = pklService.resolve(hit.database(), hit.table());
            if (!Files.exists(source)) {
                return new Materialized(target, false);
            }
            Set<String> hidden = hiddenColumnNames(hit, roles, unrestricted);
            if (hidden.isEmpty()) {
                Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
                return new Materialized(target, true);
            }
            PklService.PklData data = pklService.read(source, 0);
            List<String> visible = new ArrayList<>();
            for (String column : data.columnNames()) {
                if (!hidden.contains(column.toLowerCase(Locale.ROOT))) {
                    visible.add(column);
                }
            }
            pklService.write(target, visible, strip(data.rows(), hidden));
            return new Materialized(target, Files.exists(target));
        } catch (Exception e) {
            log.warn("落盘失败 {}: {}", hit.display(), e.getMessage());
            return new Materialized(target, false);
        }
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> rowsOf(Map<String, Object> payload) {
        Object rows = payload == null ? null : payload.get("rows");
        return rows instanceof List<?> list ? (List<Map<String, Object>>) list : new ArrayList<>();
    }

    private List<Map<String, Object>> strip(List<Map<String, Object>> rows, Set<String> hidden) {
        if (hidden.isEmpty()) {
            return rows;
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            for (Map.Entry<String, Object> entry : row.entrySet()) {
                if (!hidden.contains(entry.getKey().toLowerCase(Locale.ROOT))) {
                    item.put(entry.getKey(), entry.getValue());
                }
            }
            result.add(item);
        }
        return result;
    }

    private long size(Path path) {
        try {
            return Files.size(path);
        } catch (IOException e) {
            return 0L;
        }
    }

    private String safeFileName(String value) {
        String name = value == null ? "" : value.trim().replaceAll("[\\\\/:*?\"<>|]", "_");
        return name.isEmpty() ? "table" : name;
    }

    /**
     * 会话目录：scriptDir 必须位于配置的脚本根目录内；不传则用 根/sessionId。
     * 根目录在 MCP 参数配置里维护（mcp.script_root），用于包含校验。
     */
    private Path sessionDir(String scriptDir, String sessionId) {
        String rootValue = firstText(setting("mcp.script_root"), setting("mcp.script_dir"), defaultScriptDir);
        Path root = rootValue.isEmpty() ? null : Paths.get(rootValue).toAbsolutePath().normalize();
        Path dir;
        String raw = firstText(scriptDir);
        if (!raw.isEmpty()) {
            dir = Paths.get(raw).toAbsolutePath().normalize();
        } else if (root != null) {
            String name = firstText(sessionId, "session-" + System.currentTimeMillis());
            dir = root.resolve(name).normalize();
        } else {
            throw new IllegalArgumentException("未配置脚本根目录：请在「MCP参数配置」设置脚本根目录后再调用");
        }
        if (root != null && !dir.startsWith(root)) {
            throw new IllegalArgumentException("scriptDir 必须位于脚本根目录 " + root
                    + " 下，请传 " + root + "<会话目录>");
        }
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            throw new IllegalArgumentException("会话目录不可写：" + dir + "（" + e.getMessage() + "）");
        }
        return dir;
    }

    private String setting(String key) {
        return settingRepository.findById(key).map(item -> item.getValue() == null ? "" : item.getValue()).orElse("");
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
                List<Map<String, Object>> visible = new ArrayList<>();
                Object rawColumns = node.get("columns");
                if (rawColumns instanceof List<?> columns) {
                    for (Object rawColumn : columns) {
                        if (!(rawColumn instanceof Map<?, ?> column)) {
                            continue;
                        }
                        String name = String.valueOf(column.get("name"));
                        if (!permissionService.fieldVisible(roles, database, nodeTable, name)) {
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
        Set<String> roles = permissionService.resolveRoles(userName);
        TableAliasService.Resolved alias = tableAliasService.resolve(database, table);
        String rawTable = alias.rawTable().isEmpty() ? table : alias.rawTable();
        if (!permissionService.allowed(roles, database, rawTable, DataPermissionService.Action.UPDATE)) {
            throw new IllegalArgumentException("当前角色无权写入表「" + table + "」");
        }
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
                if (!permissionService.fieldEditable(roles, database, rawTable, key)) {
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
