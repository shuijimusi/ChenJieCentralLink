package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.entity.DataConnectionEntity;
import com.anyvcentrallink.server.entity.SourceSchemaColumnEntity;
import com.anyvcentrallink.server.entity.SourceSchemaTableEntity;
import com.anyvcentrallink.server.repository.DataConnectionRepository;
import com.anyvcentrallink.server.repository.SourceSchemaColumnRepository;
import com.anyvcentrallink.server.repository.SourceSchemaTableRepository;
import com.anyvcentrallink.server.service.JdbcSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 代码生成（对齐若依 ruoyi-generator 的用途）：读取库表元数据，
 * 生成后端实体/仓储/控制器与前端页面源码，支持在线预览与下载。
 * 优先读已同步的库结构（source_schema_*），没有时实时读数据连接。
 */
@RestController
@RequestMapping("/api/system/codegen")
@RequiredArgsConstructor
public class CodegenController {

    private final JdbcTemplate jdbcTemplate;
    private final SourceSchemaTableRepository tableRepository;
    private final SourceSchemaColumnRepository columnRepository;
    private final DataConnectionRepository connectionRepository;
    private final JdbcSupport jdbcSupport;

    public record PreviewRequest(String database, String schema, String table, String moduleName, String businessName) {
    }

    private record ColumnDef(String name, String type, boolean pk) {
    }

    @GetMapping("/databases")
    public List<String> databases() {
        Set<String> names = new LinkedHashSet<>(jdbcTemplate.queryForList(
                "SELECT DISTINCT database_name FROM source_schema_tables WHERE database_name IS NOT NULL ORDER BY database_name",
                String.class));
        connectionRepository.findAll().forEach(conn -> {
            if (conn.getDatabase() != null && !conn.getDatabase().isBlank()) {
                names.add(conn.getDatabase());
            }
        });
        return new ArrayList<>(names);
    }

    @GetMapping("/tables")
    public List<Map<String, Object>> tables(@RequestParam String database,
                                            @RequestParam(required = false) String connectionId) {
        List<Map<String, Object>> result = new ArrayList<>();
        List<SourceSchemaTableEntity> synced =
                tableRepository.findByDatabaseNameOrderBySchemaNameAscTableNameAsc(database);
        if (!synced.isEmpty()) {
            for (SourceSchemaTableEntity table : synced) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("schema", table.getSchemaName());
                item.put("table", table.getTableName());
                item.put("columnCount", table.getColumnCount());
                result.add(item);
            }
            return result;
        }
        DataConnectionEntity conn = resolveConnection(database, connectionId);
        if (conn == null) {
            return result;
        }
        jdbcSupport.listSourceTables(conn.getId()).forEach(item -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("schema", item.get("schema"));
            row.put("table", item.get("table"));
            result.add(row);
        });
        return result;
    }

    @PostMapping("/preview")
    public Map<String, String> preview(@RequestBody PreviewRequest body) {
        if (body.database() == null || body.table() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请先选择库和表");
        }
        String schema = body.schema() == null || body.schema().isBlank() ? "dbo" : body.schema();
        List<ColumnDef> columns = loadColumns(body.database(), schema, body.table());
        if (columns.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "未读取到字段信息，请确认数据连接可用");
        }
        String className = toClassName(body.table());
        String module = body.moduleName() == null || body.moduleName().isBlank() ? "generated" : body.moduleName().trim();
        String business = body.businessName() == null || body.businessName().isBlank() ? className : body.businessName().trim();
        Map<String, String> files = new LinkedHashMap<>();
        files.put("server/entity/" + className + "Entity.java", entity(className, body.table(), columns));
        files.put("server/repository/" + className + "Repository.java", repository(className));
        files.put("server/web/" + className + "Controller.java", controller(className, module, business, columns));
        files.put("frontend/src/pages/" + className + "Page.tsx", page(className, module, business, columns));
        return files;
    }

    private List<ColumnDef> loadColumns(String database, String schema, String table) {
        List<SourceSchemaColumnEntity> synced =
                columnRepository.findByDatabaseNameAndSchemaNameAndTableNameOrderByOrdinalAsc(database, schema, table);
        if (!synced.isEmpty()) {
            List<ColumnDef> defs = new ArrayList<>();
            synced.forEach(column -> defs.add(new ColumnDef(
                    column.getColumnName(), column.getDataType(), Boolean.TRUE.equals(column.getIsPk()))));
            return defs;
        }
        DataConnectionEntity conn = resolveConnection(database, null);
        if (conn == null) {
            return List.of();
        }
        try (Connection c = jdbcSupport.open(conn, database)) {
            String pk = jdbcSupport.detectPrimaryKey(c, schema, table);
            List<ColumnDef> defs = new ArrayList<>();
            jdbcSupport.columns(c, schema, table).forEach(info ->
                    defs.add(new ColumnDef(info.name(), info.type(), info.name().equalsIgnoreCase(pk))));
            return defs;
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "读取表结构失败: " + ex.getMessage());
        }
    }

    private DataConnectionEntity resolveConnection(String database, String connectionId) {
        if (connectionId != null && !connectionId.isBlank()) {
            return jdbcSupport.findConnectionOrNull(connectionId);
        }
        return connectionRepository.findAll().stream()
                .filter(conn -> database.equalsIgnoreCase(conn.getDatabase()))
                .findFirst()
                .orElse(connectionRepository.findAll().stream().findFirst().orElse(null));
    }

    private String entity(String className, String table, List<ColumnDef> columns) {
        StringBuilder sb = new StringBuilder();
        sb.append("package com.anyvcentrallink.server.entity;\n\n")
                .append("import jakarta.persistence.Column;\nimport jakarta.persistence.Entity;\n")
                .append("import jakarta.persistence.Id;\nimport jakarta.persistence.Table;\n")
                .append("import lombok.Getter;\nimport lombok.NoArgsConstructor;\nimport lombok.Setter;\n\n")
                .append("@Entity\n@Table(name = \"").append(table).append("\")\n")
                .append("@Getter\n@Setter\n@NoArgsConstructor\n")
                .append("public class ").append(className).append("Entity {\n\n");
        for (ColumnDef column : columns) {
            if (column.pk()) {
                sb.append("    @Id\n");
            }
            sb.append("    @Column(name = \"").append(column.name()).append("\")\n")
                    .append("    private ").append(javaType(column.type())).append(" ")
                    .append(toField(column.name())).append(";\n\n");
        }
        sb.append("}\n");
        return sb.toString();
    }

    private String repository(String className) {
        return "package com.anyvcentrallink.server.repository;\n\n"
                + "import com.anyvcentrallink.server.entity." + className + "Entity;\n"
                + "import org.springframework.data.jpa.repository.JpaRepository;\n\n"
                + "public interface " + className + "Repository extends JpaRepository<" + className + "Entity, Object> {\n}\n";
    }

    private String controller(String className, String module, String business, List<ColumnDef> columns) {
        String path = "/api/" + module + "/" + className.toLowerCase(Locale.ROOT);
        String idField = toField(idColumn(columns));
        return "package com.anyvcentrallink.server.web;\n\n"
                + "import com.anyvcentrallink.server.entity." + className + "Entity;\n"
                + "import com.anyvcentrallink.server.repository." + className + "Repository;\n"
                + "import lombok.RequiredArgsConstructor;\n"
                + "import org.springframework.web.bind.annotation.*;\n\n"
                + "import java.util.List;\n\n"
                + "@RestController\n@RequestMapping(\"" + path + "\")\n"
                + "@RequiredArgsConstructor\n"
                + "public class " + className + "Controller {\n\n"
                + "    private final " + className + "Repository repo;\n\n"
                + "    @GetMapping\n"
                + "    public List<" + className + "Entity> list() {\n"
                + "        return repo.findAll();\n    }\n\n"
                + "    @PostMapping\n"
                + "    public " + className + "Entity create(@RequestBody " + className + "Entity body) {\n"
                + "        return repo.save(body);\n    }\n\n"
                + "    @PutMapping(\"/{id}\")\n"
                + "    public " + className + "Entity update(@PathVariable Object id, @RequestBody " + className + "Entity body) {\n"
                + "        return repo.save(body);\n    }\n\n"
                + "    @DeleteMapping(\"/{id}\")\n"
                + "    public void delete(@PathVariable Object id) {\n"
                + "        repo.deleteById(id);\n    }\n"
                + "}\n\n"
                + "// 业务名称：" + business + "；主键字段：" + idField + "\n";
    }

    private String page(String className, String module, String business, List<ColumnDef> columns) {
        StringBuilder fields = new StringBuilder();
        StringBuilder cols = new StringBuilder();
        for (ColumnDef column : columns) {
            String field = toField(column.name());
            fields.append("        { name: '").append(field).append("', label: '")
                    .append(escapeJs(column.name())).append("', type: '")
                    .append("Integer".equals(javaType(column.type())) ? "number" : "text").append("' },\n");
            cols.append("  { title: '").append(escapeJs(column.name())).append("', dataIndex: '")
                    .append(field).append("' },\n");
        }
        String idField = toField(idColumn(columns));
        return "import type { ColumnsType } from 'antd/es/table';\n"
                + "import SimpleCrudPage from '../../components/SimpleCrudPage';\n\n"
                + "export interface " + className + "Item {\n"
                + columns.stream().map(c -> "  " + toField(c.name()) + "?: "
                        + ("Integer".equals(javaType(c.type())) ? "number" : "string") + ";")
                        .reduce((a, b) -> a + "\n" + b).orElse("")
                + "\n}\n\n"
                + "const columns: ColumnsType<" + className + "Item> = [\n" + cols + "];\n\n"
                + "export default function " + className + "Page() {\n"
                + "  return (\n"
                + "    <SimpleCrudPage<" + className + "Item>\n"
                + "      title=\"" + escapeJs(business) + "\"\n"
                + "      rowKey=\"" + idField + "\"\n"
                + "      columns={columns}\n"
                + "      load={() => fetch('/api/" + module + "/" + className.toLowerCase(Locale.ROOT) + "').then((r) => r.json())}\n"
                + "      fields={[\n" + fields + "      ]}\n"
                + "    />\n"
                + "  );\n}\n";
    }

    private String idColumn(List<ColumnDef> columns) {
        return columns.stream()
                .filter(ColumnDef::pk)
                .map(ColumnDef::name)
                .findFirst()
                .orElse(columns.get(0).name());
    }

    private String toClassName(String table) {
        String[] parts = table.replaceAll("[^A-Za-z0-9_]", "_").split("_");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1).toLowerCase(Locale.ROOT));
        }
        return sb.length() == 0 ? "Generated" : sb.toString();
    }

    private String toField(String column) {
        String[] parts = column.toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder(parts[0]);
        for (int i = 1; i < parts.length; i++) {
            if (parts[i].isEmpty()) {
                continue;
            }
            sb.append(Character.toUpperCase(parts[i].charAt(0))).append(parts[i].substring(1));
        }
        return sb.toString();
    }

    private String javaType(String dataType) {
        if (dataType == null) {
            return "String";
        }
        String type = dataType.toLowerCase(Locale.ROOT);
        if (type.contains("bigint")) {
            return "Long";
        }
        if (type.contains("int") || type.contains("smallint") || type.contains("tinyint")) {
            return "Integer";
        }
        if (type.contains("decimal") || type.contains("numeric") || type.contains("money")) {
            return "java.math.BigDecimal";
        }
        if (type.contains("bit") || type.contains("bool")) {
            return "Boolean";
        }
        return "String";
    }

    private String escapeJs(String value) {
        return value.replace("\\", "\\\\").replace("'", "\\'").replace("\"", "\\\"");
    }
}
