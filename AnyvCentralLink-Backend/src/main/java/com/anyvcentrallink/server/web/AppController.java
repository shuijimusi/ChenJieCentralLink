package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.Filters;
import com.anyvcentrallink.server.common.MergeUtil;
import com.anyvcentrallink.server.common.PageResult;
import com.anyvcentrallink.server.common.PageableUtil;
import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.AppEntity;
import com.anyvcentrallink.server.entity.AppFieldPermissionEntity;
import com.anyvcentrallink.server.entity.DataConnectionEntity;
import com.anyvcentrallink.server.repository.AppFieldPermissionRepository;
import com.anyvcentrallink.server.repository.AppRepository;
import com.anyvcentrallink.server.repository.DataConnectionRepository;
import com.anyvcentrallink.server.service.ApiKeyService;
import com.anyvcentrallink.server.service.AppManifestService;
import com.anyvcentrallink.server.service.AppRuntimeService;
import com.anyvcentrallink.server.service.PklService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/apps")
@RequiredArgsConstructor
public class AppController {

    private final AppRepository appRepository;
    private final AppFieldPermissionRepository fieldPermissionRepository;
    private final DataConnectionRepository connectionRepository;
    private final AppRuntimeService runtimeService;
    private final ApiKeyService apiKeyService;
    private final PklService pklService;
    private final AppManifestService manifestService;

    @GetMapping
    public PageResult<AppEntity> list(@RequestParam(defaultValue = "1") int page,
                                      @RequestParam(defaultValue = "10") int pageSize,
                                      @RequestParam(required = false) String keyword,
                                      @RequestParam(required = false) String status,
                                      @RequestParam(required = false) String folder) {
        Specification<AppEntity> spec = (root, query, cb) -> cb.conjunction();
        if (Filters.present(keyword)) {
            spec = spec.and(Filters.keyword(keyword, "name", "code", "description", "routeName", "databaseName"));
        }
        if (Filters.present(status)) {
            String value = status.trim();
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), value));
        }
        if (Filters.present(folder)) {
            spec = spec.and(Filters.folderScope(folder));
        }
        Page<AppEntity> result = appRepository.findAll(spec,
                PageableUtil.of(page, pageSize, Sort.by(Sort.Direction.DESC, "updatedAt")));
        result.getContent().forEach(this::decorate);
        return new PageResult<>(result.getContent(), result.getTotalElements());
    }

    @GetMapping("/{id}")
    public AppEntity get(@PathVariable String id) {
        return decorate(find(id));
    }

    @PostMapping
    public AppEntity create(@RequestBody AppEntity body) {
        body.setId("app" + System.currentTimeMillis());
        // spec168：发布路由固定为「app + 应用ID」，不可由前端编辑
        body.setRouteName(body.getId());
        if (body.getName() == null || body.getName().isBlank()) {
            body.setName("未命名应用");
        }
        // spec170：应用编码自动等于应用ID，不再单独生成
        body.setCode(body.getId());
        if (body.getDescription() == null) {
            body.setDescription("");
        }
        if (body.getPreviewRows() == null || body.getPreviewRows() <= 0) {
            body.setPreviewRows(100);
        }
        if (body.getOwner() == null || body.getOwner().isBlank()) {
            body.setOwner("开发人员");
        }
        body.setStatus("draft");
        body.setCreatedAt(TimeUtil.now());
        body.setUpdatedAt(TimeUtil.now());
        body.setPublishedAt(null);
        // spec181：来源数据库按连接ID落库，库名由连接解析后回填
        applyConnection(body);
        return decorate(appRepository.save(body));
    }

    @PutMapping("/{id}")
    public AppEntity update(@PathVariable String id, @RequestBody AppEntity body) {
        AppEntity existing = find(id);
        if ("published".equalsIgnoreCase(existing.getStatus())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "应用已发布，请先下线后再修改代码");
        }
        body.setId(null);
        body.setStatus(null);
        body.setPublishedAt(null);
        body.setCreatedAt(null);
        // spec168/170：发布路由固定为「app + 应用ID」，应用编码同步为应用ID，忽略前端传入值
        body.setRouteName(null);
        MergeUtil.copyNonNull(body, existing);
        existing.setRouteName(existing.getId());
        existing.setCode(existing.getId());
        existing.setUpdatedAt(TimeUtil.now());
        // spec181：连接ID优先，库名由连接解析后回填（连接改名不影响引用）
        applyConnection(existing);
        return decorate(appRepository.save(existing));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        fieldPermissionRepository.deleteByAppId(id);
        appRepository.deleteById(id);
    }

    @PostMapping("/{id}/publish")
    public AppEntity publish(@PathVariable String id) {
        AppEntity app = find(id);
        if (app.getDatabaseName() == null || app.getDatabaseName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "发布前请先选择数据库");
        }
        if (app.getHtmlContent() == null || app.getHtmlContent().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "发布前请先编辑页面内容");
        }
        // 有配置清单的应用，发布前先校验并生成快照；老应用没有清单时保持原行为
        if (app.getManifestJson() != null && !app.getManifestJson().isBlank()) {
            manifestService.validate(app, app.getManifestJson());
            app.setPublishedManifestJson(app.getManifestJson());
        }
        app.setStatus("published");
        app.setPublishedAt(TimeUtil.now());
        // 每次发布刷新 ApiKey，客户端请求头必须带这个值
        app.setApiKey(apiKeyService.generate());
        app.setApiKeyUpdatedAt(TimeUtil.now());
        app.setUpdatedAt(TimeUtil.now());
        return decorate(appRepository.save(app));
    }

    @PostMapping("/{id}/unpublish")
    public AppEntity unpublish(@PathVariable String id) {
        AppEntity app = find(id);
        app.setStatus("offline");
        app.setUpdatedAt(TimeUtil.now());
        return decorate(appRepository.save(app));
    }

    @GetMapping("/template")
    public ResponseEntity<byte[]> template() {
        try {
            ClassPathResource resource = new ClassPathResource("templates/app-template.html");
            String html = new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            String filename = java.net.URLEncoder.encode("数据应用模板.html", StandardCharsets.UTF_8).replace("+", "%20");
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + filename)
                    .contentType(MediaType.TEXT_HTML)
                    .body(html.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "模板读取失败");
        }
    }

    @GetMapping("/databases")
    public List<String> databases() {
        return runtimeService.availableDatabases();
    }

    /**
     * spec181：来源数据库下拉改用「数据库连接」——只返回连接ID与连接名称，
     * 界面按连接名称展示（不显示原库名），连接改名后这里自然跟着变。
     */
    @GetMapping("/connections")
    public List<Map<String, Object>> connections() {
        List<Map<String, Object>> list = new ArrayList<>();
        for (DataConnectionEntity connection : connectionRepository.findAll()) {
            if ("internal".equalsIgnoreCase(connection.getCategory())) {
                continue;
            }
            if (connection.getDatabase() == null || connection.getDatabase().isBlank()) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", connection.getId());
            item.put("name", connection.getName());
            item.put("database", connection.getDatabase());
            list.add(item);
        }
        list.sort((a, b) -> String.valueOf(a.get("name")).compareToIgnoreCase(String.valueOf(b.get("name"))));
        return list;
    }

    @GetMapping("/databases/{database}/tables")
    public List<String> tables(@PathVariable String database) {
        return runtimeService.availableTables(database);
    }

    @GetMapping("/table-columns")
    public Map<String, Object> tableColumns(@RequestParam String database, @RequestParam String table) {
        PklService.PklData data = pklService.meta(pklService.resolve(database, table));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("database", database);
        result.put("table", table);
        result.put("columns", data.columns());
        result.put("total", data.total());
        result.put("missing", data.missing());
        return result;
    }

    @GetMapping("/{id}/field-permissions")
    public List<AppFieldPermissionEntity> fieldPermissions(@PathVariable String id) {
        find(id);
        return fieldPermissionRepository.findByAppIdOrderByTableNameAscFieldNameAsc(id);
    }

    @PostMapping("/{id}/field-permissions")
    public List<AppFieldPermissionEntity> saveFieldPermissions(@PathVariable String id,
                                                               @RequestBody List<AppFieldPermissionEntity> items) {
        find(id);
        fieldPermissionRepository.deleteByAppId(id);
        List<AppFieldPermissionEntity> saved = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        for (AppFieldPermissionEntity item : items) {
            if (item.getFieldName() == null || item.getFieldName().isBlank()) {
                continue;
            }
            String key = (item.getTableName() == null ? "" : item.getTableName().toLowerCase())
                    + "|" + item.getFieldName().toLowerCase();
            if (seen.contains(key)) {
                continue;
            }
            seen.add(key);
            item.setId("fp" + System.currentTimeMillis() + "_" + saved.size());
            item.setAppId(id);
            item.setUpdatedAt(TimeUtil.now());
            saved.add(fieldPermissionRepository.save(item));
        }
        return saved;
    }

    @GetMapping("/runtime-data")
    public AppRuntimeService.RuntimeData runtimeData(@RequestParam String appId,
                                                     @RequestParam(required = false) String database,
                                                     @RequestParam(required = false) String table,
                                                     @RequestParam(required = false) String fields,
                                                     @RequestParam(name = "UserName", required = false) String userName,
                                                     @RequestParam(name = "Name", required = false) String name,
                                                     @RequestParam(name = "Department", required = false) String department,
                                                     @RequestParam(name = "Role", required = false) String role) {
        runtimeService.validateParams(userName, name, department, role);
        AppEntity app = runtimeService.requirePublished(null, appId);
        return runtimeService.loadData(app, database, table, fields, userName, name, department, role);
    }

    @PostMapping("/preview")
    public ResponseEntity<String> preview(@RequestBody PreviewRequest body) {
        AppEntity app;
        if (body.appId() != null && !body.appId().isBlank()) {
            app = appRepository.findById(body.appId()).orElseGet(AppEntity::new);
            app.setId(body.appId());
        } else {
            app = new AppEntity();
            app.setId("preview");
        }
        app.setName(body.name() == null ? "应用预览" : body.name());
        if (body.databaseName() != null) {
            app.setDatabaseName(body.databaseName());
        }
        if (body.htmlContent() != null) {
            app.setHtmlContent(body.htmlContent());
        }
        app.setPreviewRows(body.previewRows() == null ? 100 : body.previewRows());
        String html = runtimeService.renderHtml(app, "", "", "", "");
        // 预览不要求应用已发布：把运行数据地址换成预览数据接口，便于直接看到图表效果
        if (body.appId() != null && !body.appId().isBlank()) {
            html = html.replace("/api/apps/runtime-data?", "/api/apps/" + app.getId() + "/preview-data?");
        }
        return ResponseEntity.ok().contentType(MediaType.TEXT_HTML).body(html);
    }

    /** 编辑态预览数据：不校验发布状态，字段权限照常生效。 */
    @GetMapping("/{id}/preview-data")
    public AppRuntimeService.RuntimeData previewData(@PathVariable String id,
                                                     @RequestParam(required = false) String database,
                                                     @RequestParam(required = false) String table,
                                                     @RequestParam(required = false) String fields) {
        return runtimeService.loadData(find(id), database, table, fields, "", "", "", "");
    }

    private AppEntity find(String id) {
        return appRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "应用不存在: " + id));
    }

    /** 返回前统一补齐展示字段：连接名称（按连接ID解析）与发布地址。 */
    private AppEntity decorate(AppEntity app) {
        fillConnectionName(app);
        app.setPublishUrl(runtimeService.buildPublishUrl(app));
        return app;
    }

    /** spec181：连接名称实时解析，连接改名后应用侧显示自动跟着变。 */
    private void fillConnectionName(AppEntity app) {
        DataConnectionEntity connection = resolveConnection(app);
        if (connection == null) {
            app.setConnectionName(null);
            return;
        }
        app.setConnectionName(connection.getName());
        if (app.getConnectionId() == null || app.getConnectionId().isBlank()) {
            app.setConnectionId(connection.getId());
        }
        if (app.getDatabaseName() == null || app.getDatabaseName().isBlank()) {
            app.setDatabaseName(connection.getDatabase());
        }
    }

    /** 保存时把「连接ID → 连接名称/库名」落到应用上，保证运行时仍能按库名读 pkl。 */
    private void applyConnection(AppEntity app) {
        DataConnectionEntity connection = resolveConnection(app);
        if (connection == null) {
            return;
        }
        app.setConnectionId(connection.getId());
        app.setDatabaseName(connection.getDatabase());
    }

    /** 连接ID优先；历史数据只有库名时按库名反查一次（排除平台自建库连接）。 */
    private DataConnectionEntity resolveConnection(AppEntity app) {
        if (app.getConnectionId() != null && !app.getConnectionId().isBlank()) {
            DataConnectionEntity byId = connectionRepository.findById(app.getConnectionId()).orElse(null);
            if (byId != null) {
                return byId;
            }
        }
        String database = app.getDatabaseName() == null ? "" : app.getDatabaseName().trim();
        if (database.isEmpty()) {
            return null;
        }
        return connectionRepository.findAll().stream()
                .filter(item -> !"internal".equalsIgnoreCase(item.getCategory()))
                .filter(item -> database.equalsIgnoreCase(item.getDatabase() == null ? "" : item.getDatabase().trim()))
                .findFirst()
                .orElse(null);
    }

    private String uniqueRoute(String base, String id) {
        String route = normalizeRoute(base, id);
        if (appRepository.existsByRouteName(route)) {
            route = route + "-" + id;
        }
        return route;
    }

    private String normalizeRoute(String value, String id) {
        String route = value == null ? "" : value.trim().replaceAll("[^A-Za-z0-9_-]", "-");
        if (route.isBlank()) {
            route = "app-" + id;
        }
        return route;
    }

    public record PreviewRequest(String appId, String name, String databaseName, String htmlContent, Integer previewRows) {
    }
}
