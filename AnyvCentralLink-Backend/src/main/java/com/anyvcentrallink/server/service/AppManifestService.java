package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.entity.AppEntity;
import com.anyvcentrallink.server.entity.CustomTableEntity;
import com.anyvcentrallink.server.entity.CustomTableFieldEntity;
import com.anyvcentrallink.server.entity.DataSourceTableEntity;
import com.anyvcentrallink.server.repository.CustomTableFieldRepository;
import com.anyvcentrallink.server.repository.CustomTableRepository;
import com.anyvcentrallink.server.repository.DataConnectionRepository;
import com.anyvcentrallink.server.repository.DataSourceTableRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 应用配置清单（manifest）解析与校验。
 * <p>
 * 应用管理页面把「资源 / 字段 / 动作 / 数据范围 / 字段规则 / 自定义查询」存成一份 JSON，
 * 后端通用引擎只认清单里的 key，不认任何业务表名——业务全部由页面配置出来。
 * 发布时把编辑态清单复制成快照，保证已发布应用配置稳定。
 */
@Service
@RequiredArgsConstructor
public class AppManifestService {

    public static final List<String> ACTIONS = List.of("list", "detail", "create", "update", "delete", "export");

    private final ObjectMapper objectMapper;
    private final CustomTableRepository customTableRepository;
    private final CustomTableFieldRepository customFieldRepository;
    private final DataSourceTableRepository dataSourceTableRepository;
    private final DataConnectionRepository connectionRepository;

    public JsonNode parse(String json) {
        if (json == null || json.isBlank()) {
            return objectMapper.createObjectNode();
        }
        try {
            JsonNode node = objectMapper.readTree(json);
            return node == null || !node.isObject() ? objectMapper.createObjectNode() : node;
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "应用配置不是合法 JSON：" + e.getMessage());
        }
    }

    /** 运行时优先用发布快照，编辑态用当前清单。 */
    public JsonNode load(AppEntity app, boolean published) {
        String source = published ? app.getPublishedManifestJson() : app.getManifestJson();
        if ((source == null || source.isBlank()) && published) {
            source = app.getManifestJson();
        }
        return parse(source);
    }

    public JsonNode requireResource(AppEntity app, String key, boolean published) {
        if (key == null || key.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "缺少资源标识 resource");
        }
        JsonNode resources = load(app, published).path("resources");
        JsonNode resource = resources.path(key);
        if (!resource.isObject()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "资源未配置：" + key);
        }
        return resource;
    }

    public String tableOf(JsonNode resource) {
        String table = resource.path("table").asText("").trim();
        if (table.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "资源未绑定数据表");
        }
        return table;
    }

    public String storageOf(JsonNode resource) {
        String storage = resource.path("storage").asText("custom").trim();
        return storage.isBlank() ? "custom" : storage.toLowerCase(Locale.ROOT);
    }

    public String databaseOf(JsonNode resource, AppEntity app) {
        String database = resource.path("database").asText("").trim();
        return database.isBlank() ? (app.getDatabaseName() == null ? "" : app.getDatabaseName()) : database;
    }

    public List<String> listOf(JsonNode resource, String key) {
        List<String> result = new ArrayList<>();
        JsonNode node = resource.path(key);
        if (node.isArray()) {
            node.forEach(item -> {
                String value = item.asText("").trim();
                if (!value.isBlank()) {
                    result.add(value);
                }
            });
        }
        return result;
    }

    /** 字段中文名：优先 manifest.fields 里的 label，否则用列名。 */
    public String labelOf(JsonNode resource, String field) {
        JsonNode fields = resource.path("fields");
        if (fields.isArray()) {
            for (JsonNode item : fields) {
                if (field.equalsIgnoreCase(item.path("name").asText(""))) {
                    String label = item.path("label").asText("");
                    return label.isBlank() ? field : label;
                }
            }
        }
        return field;
    }

    /** 字段类型，供页面渲染。 */
    public String typeOf(JsonNode resource, String field) {
        JsonNode fields = resource.path("fields");
        if (fields.isArray()) {
            for (JsonNode item : fields) {
                if (field.equalsIgnoreCase(item.path("name").asText(""))) {
                    return item.path("type").asText("string");
                }
            }
        }
        return "string";
    }

    /** 动作允许的角色：空数组表示不限制；未配置的动作默认只读放行。 */
    public Set<String> rolesForAction(JsonNode resource, String action) {
        Set<String> roles = new LinkedHashSet<>();
        JsonNode node = resource.path("actions").path(action);
        if (node.isArray()) {
            node.forEach(item -> {
                String value = item.asText("").trim();
                if (!value.isBlank()) {
                    roles.add(value.toLowerCase(Locale.ROOT));
                }
            });
            return roles;
        }
        if ("list".equals(action) || "detail".equals(action)) {
            roles.add("*");
        }
        return roles;
    }

    public List<String> actionKeysFor(JsonNode resource) {
        List<String> keys = new ArrayList<>();
        JsonNode actions = resource.path("actions");
        for (String action : ACTIONS) {
            if (actions.path(action).isArray()) {
                keys.add(action);
            }
        }
        return keys;
    }

    public JsonNode fieldRule(JsonNode resource, String field) {
        return resource.path("fieldRules").path(field);
    }

    /** 校验清单：资源必须存在、表必须已登记、字段必须有配置。 */
    public void validate(AppEntity app, String json) {
        JsonNode manifest = parse(json);
        JsonNode resources = manifest.path("resources");
        if (!resources.isObject() || resources.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "至少配置一个数据资源");
        }
        resources.fields().forEachRemaining(entry -> {
            String key = entry.getKey();
            JsonNode resource = entry.getValue();
            String table = resource.path("table").asText("").trim();
            if (table.isBlank()) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "资源 " + key + " 未绑定数据表");
            }
            if (!tableExists(resource, table)) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "资源 " + key + " 的数据表未登记：" + table);
            }
            List<String> fields = listOf(resource, "listFields");
            if (fields.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "资源 " + key + " 未配置列表字段");
            }
            Set<String> actual = actualColumns(resource, table);
            if (!actual.isEmpty()) {
                for (String field : fields) {
                    if (!containsIgnoreCase(actual, field)) {
                        throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                                "资源 " + key + " 的字段不存在：" + field);
                    }
                }
            }
        });
    }

    /** 编辑页「从自建表导入」用：返回表与字段元数据。 */
    public List<Map<String, Object>> describeTables() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (CustomTableEntity table : customTableRepository.findAll()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", table.getId());
            item.put("name", table.getName());
            item.put("description", table.getDescription());
            List<Map<String, Object>> fields = new ArrayList<>();
            for (CustomTableFieldEntity field : customFieldRepository.findByTableIdOrderByFieldOrderAsc(table.getId())) {
                Map<String, Object> column = new LinkedHashMap<>();
                column.put("name", field.getFieldName());
                column.put("label", field.getFieldAlias());
                column.put("type", field.getDataType());
                fields.add(column);
            }
            item.put("fields", fields);
            result.add(item);
        }
        return result;
    }

    public Set<String> actualColumns(JsonNode resource, String table) {
        Set<String> columns = new LinkedHashSet<>();
        for (CustomTableEntity entity : customTableRepository.findAll()) {
            if (!entity.getName().equalsIgnoreCase(table)) {
                continue;
            }
            for (CustomTableFieldEntity field : customFieldRepository.findByTableIdOrderByFieldOrderAsc(entity.getId())) {
                columns.add(field.getFieldName());
            }
        }
        if (columns.isEmpty()) {
            for (DataSourceTableEntity entity : dataSourceTableRepository.findAll()) {
                if (entity.getTableName() != null && entity.getTableName().equalsIgnoreCase(table)) {
                    // 外部源表没有字段明细时不做字段校验，交给数据源同步链路
                    return columns;
                }
            }
        }
        return columns;
    }

    private boolean tableExists(JsonNode resource, String table) {
        if ("custom".equals(storageOf(resource))) {
            return customTableRepository.findAll().stream()
                    .anyMatch(item -> item.getName() != null && item.getName().equalsIgnoreCase(table));
        }
        return dataSourceTableRepository.findAll().stream()
                .anyMatch(item -> item.getTableName() != null && item.getTableName().equalsIgnoreCase(table));
    }

    private boolean containsIgnoreCase(Set<String> values, String target) {
        return values.stream().anyMatch(value -> value.equalsIgnoreCase(target));
    }

    public String connectionIdOf(AppEntity app) {
        if (app.getConnectionId() != null && !app.getConnectionId().isBlank()) {
            return app.getConnectionId();
        }
        return connectionRepository.findAll().stream()
                .filter(item -> "internal".equalsIgnoreCase(item.getCategory()))
                .map(item -> item.getId())
                .findFirst()
                .orElse("");
    }
}
