package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.Filters;
import com.anyvcentrallink.server.common.MergeUtil;
import com.anyvcentrallink.server.common.PageResult;
import com.anyvcentrallink.server.common.PageableUtil;
import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.AppDownloadEntity;
import com.anyvcentrallink.server.entity.SystemSettingEntity;
import com.anyvcentrallink.server.repository.AppDownloadRepository;
import com.anyvcentrallink.server.repository.SystemSettingRepository;
import com.anyvcentrallink.server.service.PlatformAdminService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 应用下载管理：安装包维护、发布/下线与下载页配置，权限接入平台 UserName。 */
@RestController
@RequestMapping("/api/app-downloads")
@RequiredArgsConstructor
public class AppDownloadController {

    static final String PORTAL_TITLE_KEY = "app-download.portal-title";
    static final String PORTAL_SCOPE_KEY = "app-download.show-scope";
    static final String DEFAULT_PORTAL_TITLE = "应用下载";

    /** 编辑「应用内地址」需要输入的管理密码。 */
    static final String ADDRESS_PASSWORD = "ANYV";

    private final AppDownloadRepository repository;
    private final SystemSettingRepository settingRepository;
    private final PlatformAdminService adminService;

    @Value("${anyvcentrallink.download.dir:}")
    private String downloadDir;

    @GetMapping
    public PageResult<AppDownloadEntity> list(@RequestParam(defaultValue = "1") int page,
                                              @RequestParam(defaultValue = "10") int pageSize,
                                              @RequestParam(required = false) String keyword,
                                              @RequestParam(required = false) String kind,
                                              @RequestParam(required = false) String scope,
                                              @RequestParam(required = false) String status) {
        Specification<AppDownloadEntity> spec = (root, query, cb) -> cb.conjunction();
        if (Filters.present(keyword)) {
            spec = spec.and(Filters.keyword(keyword, "name", "description", "version"));
        }
        if (Filters.present(kind)) {
            String value = kind.trim();
            spec = spec.and((root, query, cb) -> cb.equal(root.get("kind"), value));
        }
        if (Filters.present(scope)) {
            String value = scope.trim();
            spec = spec.and((root, query, cb) -> cb.equal(root.get("scope"), value));
        }
        if (Filters.present(status)) {
            String value = status.trim();
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), value));
        }
        Page<AppDownloadEntity> result = repository.findAll(spec,
                PageableUtil.of(page, pageSize, Sort.by(Sort.Direction.DESC, "updatedAt")));
        result.getContent().forEach(this::fillDownloadUrl);
        return new PageResult<>(result.getContent(), result.getTotalElements());
    }

    @GetMapping("/{id}")
    public AppDownloadEntity get(@PathVariable String id) {
        return fillDownloadUrl(find(id));
    }

    @PostMapping
    public AppDownloadEntity create(@RequestParam(name = "UserName", required = false) String userName,
                                    @RequestBody AppDownloadEntity body) {
        adminService.requireAdmin(userName);
        body.setId("dl" + System.currentTimeMillis());
        if (body.getName() == null || body.getName().isBlank()) {
            body.setName("未命名应用");
        }
        if (body.getKind() == null || body.getKind().isBlank()) {
            body.setKind("pc");
        }
        if (body.getScope() == null || body.getScope().isBlank()) {
            body.setScope("lan");
        }
        if (body.getDescription() == null) {
            body.setDescription("");
        }
        if (body.getVersion() == null) {
            body.setVersion("");
        }
        if (body.getUrl() == null) {
            body.setUrl("");
        }
        body.setStatus("draft");
        body.setOwner(body.getOwner() == null || body.getOwner().isBlank()
                ? PlatformAdminService.normalize(userName) : body.getOwner());
        body.setFileName(null);
        body.setFilePath(null);
        body.setFileSize(null);
        body.setCreatedAt(TimeUtil.now());
        body.setUpdatedAt(TimeUtil.now());
        body.setPublishedAt(null);
        return fillDownloadUrl(repository.save(body));
    }

    @PutMapping("/{id}")
    public AppDownloadEntity update(@PathVariable String id,
                                    @RequestParam(name = "UserName", required = false) String userName,
                                    @RequestParam(name = "password", required = false) String password,
                                    @RequestBody AppDownloadEntity body) {
        adminService.requireAdmin(userName);
        AppDownloadEntity existing = find(id);
        String newUrl = body.getUrl();
        boolean urlChanged = newUrl != null && !newUrl.equals(existing.getUrl() == null ? "" : existing.getUrl());
        if (urlChanged && !ADDRESS_PASSWORD.equalsIgnoreCase(password == null ? "" : password.trim())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "修改应用内地址需要输入管理密码");
        }
        body.setId(null);
        body.setStatus(null);
        body.setCreatedAt(null);
        body.setPublishedAt(null);
        body.setOwner(null);
        body.setFileName(null);
        body.setFilePath(null);
        body.setFileSize(null);
        MergeUtil.copyNonNull(body, existing);
        existing.setUpdatedAt(TimeUtil.now());
        return fillDownloadUrl(repository.save(existing));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id,
                       @RequestParam(name = "UserName", required = false) String userName) {
        adminService.requireAdmin(userName);
        AppDownloadEntity existing = find(id);
        deleteStoredFile(existing);
        repository.deleteById(id);
    }

    @PostMapping("/{id}/publish")
    public AppDownloadEntity publish(@PathVariable String id,
                                     @RequestParam(name = "UserName", required = false) String userName) {
        adminService.requireAdmin(userName);
        AppDownloadEntity item = find(id);
        boolean hasFile = item.getFilePath() != null && !item.getFilePath().isBlank();
        boolean hasUrl = item.getUrl() != null && !item.getUrl().isBlank();
        if (!hasFile && !hasUrl) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "发布前请先上传安装包或填写下载地址");
        }
        item.setStatus("published");
        item.setPublishedAt(TimeUtil.now());
        item.setUpdatedAt(TimeUtil.now());
        return fillDownloadUrl(repository.save(item));
    }

    @PostMapping("/{id}/unpublish")
    public AppDownloadEntity unpublish(@PathVariable String id,
                                       @RequestParam(name = "UserName", required = false) String userName) {
        adminService.requireAdmin(userName);
        AppDownloadEntity item = find(id);
        item.setStatus("offline");
        item.setUpdatedAt(TimeUtil.now());
        return fillDownloadUrl(repository.save(item));
    }

    @PostMapping("/{id}/file")
    public AppDownloadEntity upload(@PathVariable String id,
                                    @RequestParam(name = "UserName", required = false) String userName,
                                    @RequestPart("file") MultipartFile file) {
        adminService.requireAdmin(userName);
        AppDownloadEntity item = find(id);
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请选择要上传的安装包");
        }
        String original = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().trim();
        String extension = extensionOf(original);
        String stored = id + extension;
        Path target = storageDir().resolve(stored);
        try {
            if (item.getFilePath() != null && !item.getFilePath().equals(stored)) {
                deleteStoredFile(item);
            }
            Files.copy(file.getInputStream(), target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "安装包保存失败");
        }
        item.setFileName(original.isBlank() ? stored : original);
        item.setFilePath(stored);
        item.setFileSize(file.getSize());
        item.setUpdatedAt(TimeUtil.now());
        return fillDownloadUrl(repository.save(item));
    }

    @DeleteMapping("/{id}/file")
    public AppDownloadEntity removeFile(@PathVariable String id,
                                        @RequestParam(name = "UserName", required = false) String userName) {
        adminService.requireAdmin(userName);
        AppDownloadEntity item = find(id);
        deleteStoredFile(item);
        item.setFileName(null);
        item.setFilePath(null);
        item.setFileSize(null);
        item.setUpdatedAt(TimeUtil.now());
        return fillDownloadUrl(repository.save(item));
    }

    /** 下载页公开配置：标题、显示范围与已发布的应用。 */
    @GetMapping("/portal")
    public Map<String, Object> portal() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("title", setting(PORTAL_TITLE_KEY, DEFAULT_PORTAL_TITLE));
        result.put("showScope", setting(PORTAL_SCOPE_KEY, "lan"));
        List<AppDownloadEntity> items = new ArrayList<>();
        repository.findByStatusOrderByUpdatedAtDesc("published").forEach(item -> items.add(fillDownloadUrl(item)));
        result.put("items", items);
        return result;
    }

    @PutMapping("/portal")
    public Map<String, Object> savePortal(@RequestParam(name = "UserName", required = false) String userName,
                                          @RequestBody PortalRequest body) {
        adminService.requireAdmin(userName);
        String title = body.title() == null ? "" : body.title().trim();
        if (title.length() > 40) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "应用名字太长（最多 40 字）");
        }
        saveSetting(PORTAL_TITLE_KEY, title.isEmpty() ? DEFAULT_PORTAL_TITLE : title);
        String scope = "all".equalsIgnoreCase(body.showScope()) ? "all" : "lan";
        saveSetting(PORTAL_SCOPE_KEY, scope);
        return portal();
    }

    private AppDownloadEntity find(String id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "下载应用不存在: " + id));
    }

    private AppDownloadEntity fillDownloadUrl(AppDownloadEntity item) {
        item.setDownloadUrl("/download/" + item.getId());
        return item;
    }

    private String setting(String key, String fallback) {
        return settingRepository.findById(key)
                .map(SystemSettingEntity::getValue)
                .filter(value -> value != null && !value.isBlank())
                .orElse(fallback);
    }

    private void saveSetting(String key, String value) {
        SystemSettingEntity entity = settingRepository.findById(key).orElseGet(() -> {
            SystemSettingEntity created = new SystemSettingEntity();
            created.setKey(key);
            return created;
        });
        entity.setValue(value);
        entity.setDescription("应用下载页配置");
        entity.setUpdatedAt(TimeUtil.now());
        settingRepository.save(entity);
    }

    Path storageDir() {
        String configured = downloadDir == null ? "" : downloadDir.trim();
        Path dir = configured.isEmpty()
                ? Paths.get(System.getProperty("user.dir"), "data", "downloads")
                : Paths.get(configured);
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "下载目录不可用");
        }
        return dir;
    }

    private void deleteStoredFile(AppDownloadEntity item) {
        if (item.getFilePath() == null || item.getFilePath().isBlank()) {
            return;
        }
        String name = Paths.get(item.getFilePath()).getFileName().toString();
        try {
            Files.deleteIfExists(storageDir().resolve(name));
        } catch (IOException ignored) {
            // 文件已不存在时忽略
        }
    }

    private static String extensionOf(String name) {
        if (name == null) {
            return "";
        }
        int index = name.lastIndexOf('.');
        if (index < 0 || index == name.length() - 1) {
            return "";
        }
        String ext = name.substring(index).toLowerCase();
        return ext.matches("\\.[a-z0-9]{1,10}") ? ext : "";
    }

    public record PortalRequest(String title, String showScope) {
    }
}
