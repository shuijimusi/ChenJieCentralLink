package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.Filters;
import com.anyvcentrallink.server.common.MergeUtil;
import com.anyvcentrallink.server.common.PageResult;
import com.anyvcentrallink.server.common.PageableUtil;
import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.DataConnectionEntity;
import com.anyvcentrallink.server.repository.DataConnectionRepository;
import com.anyvcentrallink.server.service.JdbcSupport;
import lombok.RequiredArgsConstructor;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
@RequestMapping("/api/connections")
@RequiredArgsConstructor
public class ConnectionController {

    private final DataConnectionRepository repo;
    private final JdbcSupport jdbc;
    private final com.anyvcentrallink.server.service.SchemaMetadataService schemaMetadataService;
    /** spec176：删连接时连带清理它引入的 pkl、数据源数据与企业数据。 */
    private final com.anyvcentrallink.server.service.ConnectionCleanupService cleanupService;
    private final com.anyvcentrallink.server.service.KingdeeClient kingdeeClient;

    /** 保存连接后立刻在后台拉取该库的元数据（表名/列名/别名），首轮全量、之后增量。 */
    private void syncMetadataAsync(String connectionId) {
        if (connectionId == null || connectionId.isBlank()) {
            return;
        }
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            try {
                DataConnectionEntity conn = repo.findById(connectionId).orElse(null);
                // 金蝶走 WebAPI，没有可读的物理表结构，跳过 JDBC 元数据同步
                if (jdbc.isKingdee(conn)) {
                    return;
                }
                schemaMetadataService.sync(connectionId);
            } catch (Exception ignored) {
                // 源库暂时不可达时不阻塞连接保存，定时任务会继续增量重试
            }
        });
    }

    @GetMapping
    public PageResult<DataConnectionEntity> list(@RequestParam(defaultValue = "1") int page,
                                                 @RequestParam(defaultValue = "10") int pageSize,
                                                 @RequestParam(required = false) String keyword,
                                                 @RequestParam(required = false) String type,
                                                 @RequestParam(required = false) String category) {
        Specification<DataConnectionEntity> spec = (root, query, cb) -> cb.conjunction();
        if (Filters.present(keyword)) {
            spec = spec.and(Filters.keyword(keyword, "name", "type", "host", "database"));
        }
        if (Filters.present(type)) {
            String prefix = type.trim() + "%";
            spec = spec.and((root, query, cb) -> cb.like(cb.lower(root.<String>get("type")), prefix.toLowerCase()));
        }
        if (Filters.present(category)) {
            String value = category.trim();
            spec = spec.and((root, query, cb) -> cb.equal(root.get("category"), value));
        } else {
            // 平台自建数据库连接仅内部使用，不在数据库连接列表展示
            spec = spec.and((root, query, cb) -> cb.or(
                    cb.isNull(root.get("category")),
                    cb.notEqual(root.get("category"), "internal")));
        }
        Page<DataConnectionEntity> result = repo.findAll(spec,
                PageableUtil.of(page, pageSize, Sort.by(Sort.Direction.DESC, "updatedAt")));
        return new PageResult<>(result.getContent(), result.getTotalElements());
    }

    @PostMapping
    public DataConnectionEntity create(@RequestBody DataConnectionEntity body) {
        body.setId(null);
        body.setId("c" + System.currentTimeMillis());
        if (body.getName() == null || body.getName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请输入连接名称");
        }
        body.setName(body.getName().trim());
        ensureUniqueName(body.getName(), null);
        if (body.getType() == null || body.getType().isBlank()) {
            body.setType("SQL Server");
        }
        if (body.getHost() == null) {
            body.setHost("");
        }
        if (body.getPort() == null || body.getPort().isBlank()) {
            body.setPort("1433");
        }
        if (body.getDatabase() == null) {
            body.setDatabase("");
        }
        if (body.getUsername() == null) {
            body.setUsername("");
        }
        if (body.getStatus() == null) {
            body.setStatus("ok");
        }
        if (body.getCategory() == null || body.getCategory().isBlank()) {
            body.setCategory(body.getType() != null && body.getType().toLowerCase().contains("金蝶")
                    ? "kingdee" : "database");
        }
        if ("kingdee".equalsIgnoreCase(body.getCategory())) {
            body.setType("金蝶云星空");
            body.setPort("");
        }
        body.setSyncMode("kingdee".equalsIgnoreCase(body.getCategory())
                ? com.anyvcentrallink.server.common.SyncMode.WATERMARK
                : com.anyvcentrallink.server.common.SyncMode.CDC);
        // SQL 类型：SELECT 写死开启，其余按勾选；没选过时按仅 SELECT 处理
        body.setSqlTypes(com.anyvcentrallink.server.common.SqlTypes.normalize(body.getSqlTypes()));
        if (body.getCreator() == null) {
            body.setCreator("开发人员");
        }
        body.setUpdatedAt(TimeUtil.now());
        DataConnectionEntity saved = repo.save(body);
        syncMetadataAsync(saved.getId());
        return saved;
    }

    @PutMapping
    public DataConnectionEntity update(@RequestBody DataConnectionEntity body) {
        if (body.getId() == null || body.getId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "id 不能为空");
        }
        return updateById(body.getId(), body);
    }

    @PutMapping("/{id}")
    public DataConnectionEntity updateById(@PathVariable String id, @RequestBody DataConnectionEntity body) {
        DataConnectionEntity existing = find(id);
        // 编辑时密码留空表示不修改，避免前端不回传明文导致密码被清空
        if (body.getPassword() == null || body.getPassword().isBlank()) {
            body.setPassword(null);
        }
        MergeUtil.copyNonNull(body, existing);
        if (existing.getName() == null || existing.getName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请输入连接名称");
        }
        existing.setName(existing.getName().trim());
        ensureUniqueName(existing.getName(), existing.getId());
        // 历史连接保存时一律归一到 CDC；金蝶连接按表单水位增量，不进 CDC
        if (jdbc.isKingdee(existing)) {
            existing.setCategory("kingdee");
            existing.setSyncMode(com.anyvcentrallink.server.common.SyncMode.WATERMARK);
        } else {
            existing.setSyncMode(com.anyvcentrallink.server.common.SyncMode.CDC);
        }
        existing.setSqlTypes(com.anyvcentrallink.server.common.SqlTypes.normalize(existing.getSqlTypes()));
        existing.setUpdatedAt(TimeUtil.now());
        DataConnectionEntity saved = repo.save(existing);
        syncMetadataAsync(saved.getId());
        return saved;
    }

    /** 连接名称是数据源数据的表别名来源，必须全局唯一（忽略大小写与首尾空格）。 */
    private void ensureUniqueName(String name, String excludeId) {
        String value = name == null ? "" : name.trim();
        boolean duplicated = repo.findAll().stream()
                .filter(item -> excludeId == null || !excludeId.equals(item.getId()))
                .anyMatch(item -> item.getName() != null && value.equalsIgnoreCase(item.getName().trim()));
        if (duplicated) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "连接名称「" + value + "」已存在，请更换名称");
        }
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        cleanupService.deleteCascade(id);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteByQuery(@RequestParam String id) {
        cleanupService.deleteCascade(id);
    }

    @PostMapping("/{id}/test")
    public boolean test(@PathVariable String id) {
        DataConnectionEntity conn = find(id);
        boolean ok;
        if (jdbc.isKingdee(conn)) {
            try {
                kingdeeClient.test(conn);
                ok = true;
            } catch (Exception e) {
                ok = false;
            }
        } else {
            ok = jdbc.testConnection(id);
        }
        conn.setStatus(ok ? "ok" : "error");
        conn.setUpdatedAt(TimeUtil.now());
        repo.save(conn);
        return ok;
    }

    /** 表单直测：未保存的新连接按当前表单配置测试，成功后不落库。 */
    @PostMapping("/test")
    public boolean testDraft(@RequestBody DataConnectionEntity body) {
        if (jdbc.isKingdee(body)) {
            try {
                kingdeeClient.test(withStoredSecret(body));
                return true;
            } catch (Exception e) {
                return false;
            }
        }
        return jdbc.testConnection(withStoredPassword(body));
    }

    /** 金蝶连接未重输应用密钥时，用库里已保存的密钥做测试。 */
    private DataConnectionEntity withStoredSecret(DataConnectionEntity body) {
        if (body.getId() != null && !body.getId().isBlank()
                && (body.getPassword() == null || body.getPassword().isBlank())) {
            repo.findById(body.getId()).ifPresent(existing -> body.setPassword(existing.getPassword()));
        }
        return body;
    }

    /** 编辑态未重输密码时，用库里已保存的密码做测试。 */
    private DataConnectionEntity withStoredPassword(DataConnectionEntity body) {
        if (body.getId() != null && !body.getId().isBlank()
                && (body.getPassword() == null || body.getPassword().isBlank())) {
            repo.findById(body.getId()).ifPresent(existing -> body.setPassword(existing.getPassword()));
        }
        return body;
    }

    /** 表单「同步方式测试」：新建连接必须通过后才能保存。 */
    @PostMapping("/test-sync")
    public Map<String, Object> testSync(@RequestBody DataConnectionEntity body) {
        return jdbc.testSyncMode(withStoredPassword(body), body.getSyncMode());
    }

    /** 表单「获取列表」：按当前表单配置读取服务器数据库列表。 */
    @PostMapping("/databases")
    public java.util.List<String> databases(@RequestBody DataConnectionEntity body) {
        return jdbc.listDatabases(withStoredPassword(body));
    }

    private DataConnectionEntity find(String id) {
        return repo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "连接不存在: " + id));
    }
}
