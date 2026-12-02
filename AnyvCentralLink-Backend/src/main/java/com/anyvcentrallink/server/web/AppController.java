package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.Filters;
import com.anyvcentrallink.server.common.MergeUtil;
import com.anyvcentrallink.server.common.PageResult;
import com.anyvcentrallink.server.common.PageableUtil;
import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.AppEntity;
import com.anyvcentrallink.server.entity.AppFieldPermissionEntity;
import com.anyvcentrallink.server.repository.AppFieldPermissionRepository;
import com.anyvcentrallink.server.repository.AppRepository;
import com.anyvcentrallink.server.service.ApiKeyService;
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
    private final AppRuntimeService runtimeService;
    private final ApiKeyService apiKeyService;
    private final PklService pklService;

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
        result.getContent().forEach(this::fillPublishUrl);
        return new PageResult<>(result.getContent(), result.getTotalElements());
    }

    @GetMapping("/{id}")
    public AppEntity get(@PathVariable String id) {
        return fillPublishUrl(find(id));
    }

    @PostMapping
    public AppEntity create(@RequestBody AppEntity body) {
        body.setId("app" + System.currentTimeMillis());
        if (body.getName() == null || body.getName().isBlank()) {
            body.setName("未命名应用");
        }
        if (body.getCode() == null || body.getCode().isBlank()) {
            body.setCode("app_" + System.currentTimeMillis());
        }
        if (body.getDescription() == null) {
            body.setDescription("");
        }
        if (body.getPreviewRows() == null || body.getPreviewRows() <= 0) {
            body.setPreviewRows(100);
        }
        if (body.getRouteName() == null || body.getRouteName().isBlank()) {
            body.setRouteName(uniqueRoute(body.getCode(), body.getId()));
        } else {
            body.setRouteName(normalizeRoute(body.getRouteName(), body.getId()));
        }
        if (body.getOwner() == null || body.getOwner().isBlank()) {
            body.setOwner("开发人员");
        }
        body.setStatus("draft");
        body.setCreatedAt(TimeUtil.now());
        body.setUpdatedAt(TimeUtil.now());
        body.setPublishedAt(null);
        return fillPublishUrl(appRepository.save(body));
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
        if (body.getRouteName() != null) {
            body.setRouteName(normalizeRoute(body.getRouteName(), id));
        }
        MergeUtil.copyNonNull(body, existing);
        existing.setUpdatedAt(TimeUtil.now());
        return fillPublishUrl(appRepository.save(existing));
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
        app.setStatus("published");
        app.setPublishedAt(TimeUtil.now());
        // 每次发布刷新 ApiKey，客户端请求头必须带这个值
        app.setApiKey(apiKeyService.generate());
        app.setApiKeyUpdatedAt(TimeUtil.now());
        app.setUpdatedAt(TimeUtil.now());
        return fillPublishUrl(appRepository.save(app));
    }

    @PostMapping("/{id}/unpublish")
    public AppEntity unpublish(@PathVariable String id) {
        AppEntity app = find(id);
        app.setStatus("offline");
        app.setUpdatedAt(TimeUtil.now());
        return fillPublishUrl(appRepository.save(app));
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

    private AppEntity fillPublishUrl(AppEntity app) {
        app.setPublishUrl(runtimeService.buildPublishUrl(app));
        return app;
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
