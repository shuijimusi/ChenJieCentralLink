package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.common.HashIds;
import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.DataConnectionEntity;
import com.anyvcentrallink.server.entity.PermissionProfileEntity;
import com.anyvcentrallink.server.repository.DataConnectionRepository;
import com.anyvcentrallink.server.repository.PermissionProfileRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 权限来源探测：只靠字典（表结构 + 数据分布）推断「角色表 / 权限表 / 对象列 / 值语义」，
 * 产出候选与待确认清单。高置信度可直接同步，模糊项（如自定义 DENY 词、操作代号）人工确认一次，
 * 结果存 permission_profiles，同品牌其它账套直接复用。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PermissionProfilerService {

    public static final String STATUS_DETECTED = "DETECTED";
    public static final String STATUS_CONFIRMED = "CONFIRMED";
    public static final String STATUS_FAILED = "FAILED";

    private static final List<String> TABLE_HINTS = List.of(
            "PERM", "PRIV", "AUTH", "RIGHT", "ROLE", "RLE", "GROUP", "DENY", "ALLOW", "ACL", "SEC");
    private static final List<String> ROLE_HINTS = List.of(
            "ROLE", "RLE", "GROUP", "STAFF", "USER", "EMP", "GRP", "ROLEERI");
    private static final List<String> OBJECT_HINTS = List.of(
            "PROCID", "OBJECT", "FORM", "MODULE", "MENU", "TABLE", "TBNAME", "BONAME", "FUNC", "RES");
    private static final List<String> VALUE_HINTS = List.of(
            "DENY", "ALLOW", "FORBID", "ENABLE", "VIEW", "EDIT", "RIGHT", "PERM");
    private static final List<String> FIELD_HINTS = List.of(
            "FD", "FIELD", "FLD", "FIELDKEY", "FDNAME", "COLUMN");

    private final DataConnectionRepository connectionRepository;
    private final PermissionProfileRepository profileRepository;
    private final JdbcSupport jdbc;
    private final ObjectMapper objectMapper;

    /* ------------------------------ 模板读取 ------------------------------ */

    public record RoleMapping(String table, String idColumn, String nameColumn, Map<String, String> nameMap) {
    }

    public record TablePermissionMapping(String table, String roleColumn, String objectColumn,
                                         String denyColumn, boolean denySemantics,
                                         Map<String, String> objectMap) {
    }

    public record FieldPermissionMapping(String table, String roleColumn, String tableColumn,
                                         String fieldColumn, String denyColumn, boolean denySemantics) {
    }

    public record Mapping(String brand, String family, String status, double confidence,
                          RoleMapping role, TablePermissionMapping tablePermission,
                          FieldPermissionMapping fieldPermission) {
        public boolean hasTablePermission() {
            return tablePermission != null && permissionMappingReady(tablePermission);
        }

        private static boolean permissionMappingReady(TablePermissionMapping mapping) {
            return mapping.table() != null && !mapping.table().isBlank()
                    && mapping.roleColumn() != null && !mapping.roleColumn().isBlank()
                    && mapping.objectColumn() != null && !mapping.objectColumn().isBlank();
        }

        public boolean hasFieldPermission() {
            return fieldPermission != null && fieldPermission.table() != null
                    && !fieldPermission.table().isBlank() && fieldPermission.tableColumn() != null
                    && !fieldPermission.tableColumn().isBlank() && fieldPermission.fieldColumn() != null
                    && !fieldPermission.fieldColumn().isBlank();
        }
    }

    /** 高格 / 同源 MES、PLM 系列的默认模板（RLE 权限族）。 */
    public Mapping gaogeDefault() {
        return new Mapping("GAOGE", "gaoge-rle", STATUS_DETECTED, 0.9,
                new RoleMapping("RLE", "ERI", "NAME", Map.of()),
                new TablePermissionMapping("RLEPERM", "ROLEERI", "PROCID", "DENYFOR", true, Map.of()),
                new FieldPermissionMapping("RLEFDPERM", "ROLEERI", "TBNAME", "FDNAME", "DENYFOR", true));
    }

    public List<PermissionProfileEntity> list() {
        return profileRepository.findAllByOrderByUpdatedAtDesc();
    }

    public PermissionProfileEntity find(String brand, String database) {
        return profileRepository.findFirstByBrandAndDatabaseName(brand, database).orElse(null);
    }

    /** 同步时取模板：人工确认优先；没有模板时按库里的已知表形态兜底识别。 */
    public Mapping mappingFor(DataConnectionEntity conn, String database, Set<String> tables) {
        String brand = brandOf(conn);
        PermissionProfileEntity saved = find(brand, database);
        if (saved != null && STATUS_CONFIRMED.equalsIgnoreCase(saved.getStatus())
                && saved.getMappingJson() != null && !saved.getMappingJson().isBlank()) {
            return parse(saved.getMappingJson(), brand);
        }
        if (tables.contains("RLEPERM") || (tables.contains("RLE") && tables.contains("RLEFDPERM"))) {
            return gaogeDefault();
        }
        return null;
    }

    public String brandOf(DataConnectionEntity conn) {
        if (conn == null) {
            return "UNKNOWN";
        }
        String text = (conn.getCategory() == null ? "" : conn.getCategory()) + " "
                + (conn.getName() == null ? "" : conn.getName()) + " "
                + (conn.getType() == null ? "" : conn.getType());
        String upper = text.toUpperCase(Locale.ROOT);
        if (upper.contains("KINGDEE") || upper.contains("金蝶") || upper.contains("K3")) {
            return "KINGDEE";
        }
        if (upper.contains("GAOGE") || upper.contains("高格") || upper.contains("ALWAY")
                || upper.contains("VE")) {
            return "GAOGE";
        }
        if (upper.contains("MES")) {
            return "MES";
        }
        if (upper.contains("PLM")) {
            return "PLM";
        }
        return "GENERIC";
    }

    /* ------------------------------ 探测 ------------------------------ */

    public Map<String, Object> detect(String connectionId) {
        DataConnectionEntity conn = jdbc.findConnection(connectionId);
        String database = conn.getDatabase();
        String brand = brandOf(conn);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("connectionId", conn.getId());
        result.put("connectionName", conn.getName());
        result.put("database", database);
        result.put("brand", brand);

        Map<String, String> columnsByName = new LinkedHashMap<>();
        Map<String, Long> rowsByTable = new LinkedHashMap<>();
        Map<String, List<String>> columnsByTable = new LinkedHashMap<>();
        try (Connection c = jdbc.open(conn, database)) {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT o.name AS table_name, c.name AS column_name, TYPE_NAME(c.user_type_id) AS ty"
                            + " FROM sys.columns c JOIN sys.objects o ON o.object_id = c.object_id"
                            + " WHERE o.type = 'U' ORDER BY o.name, c.column_id");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String table = rs.getString("table_name");
                    columnsByTable.computeIfAbsent(table, key -> new ArrayList<>()).add(rs.getString("column_name"));
                }
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT t.name, SUM(p.rows) AS row_count FROM sys.tables t"
                            + " JOIN sys.partitions p ON p.object_id = t.object_id AND p.index_id IN (0,1)"
                            + " GROUP BY t.name");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rowsByTable.put(rs.getString(1), rs.getLong(2));
                }
            }
        } catch (Exception e) {
            PermissionProfileEntity failed = upsert(brand, database, conn.getId(), STATUS_FAILED,
                    0, null, objectMapper.createArrayNode().toString(),
                    "源库不可读：" + e.getMessage());
            result.put("status", STATUS_FAILED);
            result.put("message", "源库不可读，无法探测权限表：" + e.getMessage());
            result.put("profileId", failed.getId());
            return result;
        }

        Set<String> tables = new LinkedHashSet<>(columnsByTable.keySet());
        ObjectNode mapping = objectMapper.createObjectNode();
        ArrayNode findings = objectMapper.createArrayNode();
        double confidence;
        String status;

        if (tables.contains("T_SEC_FUNCPERMISSION")) {
            brand = "KINGDEE";
            mapping.put("brand", brand);
            mapping.put("family", "kingdee");
            mapping.put("strategy", "NATIVE");
            confidence = 0.98;
            status = STATUS_CONFIRMED;
            findings.add("已识别金蝶云星空权限表（T_SEC_FUNCPERMISSION），使用内置映射，无需确认");
        } else if (tables.contains("RLEPERM") || (tables.contains("RLE") && tables.contains("RLEFDPERM"))) {
            brand = "GAOGE";
            Mapping mapping0 = gaogeDefault();
            mapping.put("brand", brand);
            mapping.put("family", mapping0.family());
            mapping.set("role", objectMapper.valueToTree(mapping0.role()));
            mapping.set("tablePermission", objectMapper.valueToTree(mapping0.tablePermission()));
            mapping.set("fieldPermission", objectMapper.valueToTree(mapping0.fieldPermission()));
            confidence = 0.88;
            status = STATUS_DETECTED;
            findings.add("识别为高格 RLE 权限族：角色 RLE，表级 RLEPERM，字段级 RLEFDPERM");
            findings.add("请确认 RLEPERM.PROCID（操作代号）与表名的对照；未对照的操作无法映射到表，将保持全开放");
            findings.add("请确认 DENYFOR 取值语义：按「禁止」处理（默认），若为授权请改为 ALLOW");
        } else {
            mapping.put("brand", brand);
            mapping.put("family", "generic");
            List<Map<String, Object>> candidates = new ArrayList<>();
            for (Map.Entry<String, List<String>> entry : columnsByTable.entrySet()) {
                String table = entry.getKey();
                List<String> columns = entry.getValue();
                int score = 0;
                List<String> reasons = new ArrayList<>();
                String upper = table.toUpperCase(Locale.ROOT);
                for (String hint : TABLE_HINTS) {
                    if (upper.contains(hint)) {
                        score += 3;
                        reasons.add("表名含 " + hint);
                        break;
                    }
                }
                for (String column : columns) {
                    String col = column.toUpperCase(Locale.ROOT);
                    for (String hint : ROLE_HINTS) {
                        if (col.contains(hint)) {
                            score += 3;
                            reasons.add(column + " 像角色列");
                            break;
                        }
                    }
                    for (String hint : OBJECT_HINTS) {
                        if (col.contains(hint)) {
                            score += 2;
                            reasons.add(column + " 像对象列");
                            break;
                        }
                    }
                    for (String hint : VALUE_HINTS) {
                        if (col.contains(hint)) {
                            score += 2;
                            reasons.add(column + " 像权限值列");
                            break;
                        }
                    }
                    for (String hint : FIELD_HINTS) {
                        if (col.contains(hint)) {
                            score += 1;
                            reasons.add(column + " 像字段列");
                            break;
                        }
                    }
                }
                long rows = rowsByTable.getOrDefault(table, 0L);
                if (score >= 5 && rows > 0) {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("table", table);
                    item.put("score", Math.min(score, 20));
                    item.put("rows", rows);
                    item.put("columns", columns);
                    item.put("reasons", reasons);
                    item.put("roleColumn", guess(columns, ROLE_HINTS));
                    item.put("objectColumn", guess(columns, OBJECT_HINTS));
                    item.put("valueColumn", guess(columns, VALUE_HINTS));
                    item.put("fieldColumn", guess(columns, FIELD_HINTS));
                    candidates.add(item);
                }
            }
            candidates.sort((a, b) -> Integer.compare((int) b.get("score"), (int) a.get("score")));
            mapping.set("candidates", objectMapper.valueToTree(candidates));
            confidence = candidates.isEmpty() ? 0 : 0.5;
            status = STATUS_DETECTED;
            if (candidates.isEmpty()) {
                findings.add("没有找到明显的权限表：该品牌按「无来源，全开放」处理；如需收敛，请手工配置表权限");
            } else {
                findings.add("发现 " + candidates.size() + " 张候选权限表，请确认角色列、对象列与值语义后保存模板");
                findings.add("值语义（DENY/ALLOW）无法只靠结构判断，必须人工确认一次");
            }
        }

        mapping.put("status", status);
        mapping.put("confidence", confidence);
        PermissionProfileEntity saved = upsert(brand, database, conn.getId(), status, confidence,
                mapping.toString(), findings.toString(), "自动探测");

        result.put("status", status);
        result.put("brand", brand);
        result.put("confidence", confidence);
        result.put("mapping", objectMapper.convertValue(mapping, Map.class));
        result.put("findings", objectMapper.convertValue(findings, List.class));
        result.put("profileId", saved.getId());
        result.put("note", STATUS_DETECTED.equals(status)
                ? "探测结果需人工确认一次；确认后同品牌账套可直接复用"
                : "探测完成，可直接同步");
        return result;
    }

    private String guess(List<String> columns, List<String> hints) {
        for (String hint : hints) {
            for (String column : columns) {
                if (column.toUpperCase(Locale.ROOT).contains(hint)) {
                    return column;
                }
            }
        }
        return "";
    }

    /* ------------------------------ 保存 / 确认 ------------------------------ */

    public PermissionProfileEntity save(Map<String, Object> body) {
        String brand = text(body.get("brand"));
        String database = text(body.get("databaseName"));
        String connectionId = text(body.get("connectionId"));
        String mappingJson = body.get("mappingJson") == null ? "" : String.valueOf(body.get("mappingJson"));
        String status = text(body.get("status"));
        if (brand.isEmpty() || database.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "brand 与 databaseName 不能为空");
        }
        if (mappingJson.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "mappingJson 不能为空");
        }
        double confidence = body.get("confidence") == null ? 1.0
                : Double.parseDouble(String.valueOf(body.get("confidence")));
        String finalStatus = status.isEmpty() ? STATUS_CONFIRMED : status.toUpperCase(Locale.ROOT);
        return upsert(brand, database, connectionId, finalStatus, confidence, mappingJson,
                body.get("findingsJson") == null ? null : String.valueOf(body.get("findingsJson")),
                text(body.get("note")));
    }

    private PermissionProfileEntity upsert(String brand, String database, String connectionId,
                                           String status, double confidence, String mappingJson,
                                           String findingsJson, String note) {
        PermissionProfileEntity entity = find(brand, database);
        if (entity == null) {
            entity = new PermissionProfileEntity();
            entity.setId(HashIds.of("pp_", brand, database));
        }
        entity.setBrand(brand);
        entity.setDatabaseName(database);
        entity.setConnectionId(connectionId);
        entity.setStatus(status);
        entity.setConfidence(confidence);
        entity.setMappingJson(mappingJson);
        entity.setFindingsJson(findingsJson);
        entity.setNote(note);
        entity.setUpdatedAt(TimeUtil.now());
        return profileRepository.save(entity);
    }

    /** 解析模板 JSON；缺字段时用高格默认值补齐。 */
    public Mapping parse(String json, String brand) {
        try {
            JsonNode node = objectMapper.readTree(json);
            JsonNode role = node.path("role");
            JsonNode table = node.path("tablePermission");
            JsonNode field = node.path("fieldPermission");
            Mapping defaults = gaogeDefault();
            return new Mapping(
                    brand,
                    node.path("family").asText(defaults.family()),
                    node.path("status").asText(STATUS_DETECTED),
                    node.path("confidence").asDouble(defaults.confidence()),
                    new RoleMapping(
                            role.path("table").asText(defaults.role().table()),
                            role.path("idColumn").asText(defaults.role().idColumn()),
                            role.path("nameColumn").asText(defaults.role().nameColumn()),
                            textMap(role.path("nameMap"))),
                    new TablePermissionMapping(
                            table.path("table").asText(defaults.tablePermission().table()),
                            table.path("roleColumn").asText(defaults.tablePermission().roleColumn()),
                            table.path("objectColumn").asText(defaults.tablePermission().objectColumn()),
                            table.path("denyColumn").asText(defaults.tablePermission().denyColumn()),
                            !"ALLOW".equalsIgnoreCase(table.path("semantics").asText("DENY")),
                            textMap(table.path("objectMap"))),
                    new FieldPermissionMapping(
                            field.path("table").asText(defaults.fieldPermission().table()),
                            field.path("roleColumn").asText(defaults.fieldPermission().roleColumn()),
                            field.path("tableColumn").asText(defaults.fieldPermission().tableColumn()),
                            field.path("fieldColumn").asText(defaults.fieldPermission().fieldColumn()),
                            field.path("denyColumn").asText(defaults.fieldPermission().denyColumn()),
                            !"ALLOW".equalsIgnoreCase(field.path("semantics").asText("DENY"))));
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "权限模板不是合法 JSON: " + e.getMessage());
        }
    }

    private Map<String, String> textMap(JsonNode node) {
        Map<String, String> result = new LinkedHashMap<>();
        if (node != null && node.isObject()) {
            node.fieldNames().forEachRemaining(name -> result.put(name, node.path(name).asText("")));
        }
        return result;
    }

    private String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }
}
