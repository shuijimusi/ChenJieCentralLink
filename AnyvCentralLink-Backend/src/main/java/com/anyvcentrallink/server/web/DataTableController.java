package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.Filters;
import com.anyvcentrallink.server.common.MergeUtil;
import com.anyvcentrallink.server.common.PageResult;
import com.anyvcentrallink.server.common.PageableUtil;
import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.DataTableEntity;
import com.anyvcentrallink.server.repository.DataTableRepository;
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
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
@RequestMapping("/api/tables")
@RequiredArgsConstructor
public class DataTableController {

    private final DataTableRepository repo;
    private final com.anyvcentrallink.server.service.TableDataService tableDataService;

    @GetMapping
    public PageResult<DataTableEntity> list(@RequestParam(defaultValue = "1") int page,
                                            @RequestParam(defaultValue = "10") int pageSize,
                                            @RequestParam(required = false) String keyword,
                                            @RequestParam(required = false) String folder) {
        Specification<DataTableEntity> spec = (root, query, cb) -> cb.conjunction();
        if (Filters.present(keyword)) {
            spec = spec.and(Filters.keyword(keyword, "name", "code", "description", "folder"));
        }
        if (Filters.present(folder)) {
            String value = folder.trim();
            spec = spec.and((root, query, cb) -> cb.equal(root.get("folder"), value));
        }
        Page<DataTableEntity> result = repo.findAll(spec,
                PageableUtil.of(page, pageSize, Sort.by(Sort.Direction.DESC, "updatedAt")));
        return new PageResult<>(result.getContent(), result.getTotalElements());
    }

    @PostMapping
    public DataTableEntity create(@RequestBody DataTableEntity body) {
        body.setId(null);
        body.setId("t" + System.currentTimeMillis());
        if (body.getName() == null || body.getName().isBlank()) {
            body.setName("未命名数据表");
        }
        if (body.getCode() == null || body.getCode().isBlank()) {
            body.setCode("table_" + System.currentTimeMillis());
        }
        if (body.getFolder() == null || body.getFolder().isBlank()) {
            body.setFolder("企业数据");
        }
        if (body.getDescription() == null) {
            body.setDescription("");
        }
        if (body.getFieldCount() == null) {
            body.setFieldCount(0);
        }
        if (body.getRowCount() == null) {
            body.setRowCount(0);
        }
        if (body.getOwner() == null) {
            body.setOwner("开发人员");
        }
        body.setUpdatedAt(TimeUtil.now());
        if (body.getCreatedAt() == null) {
            body.setCreatedAt(TimeUtil.today());
        }
        if (body.getStatus() == null) {
            body.setStatus("draft");
        }
        if (body.getDataType() == null) {
            body.setDataType("SQL数据表");
        }
        if (body.getLocation() == null) {
            body.setLocation("全部企业数据/" + body.getFolder());
        }
        if (body.getUpdateMode() == null) {
            // spec168：数据表统一按增量同步，不再提供直连/抽取与策略选择
            body.setUpdateMode("同步增量");
        }
        if (body.getCreatorLabel() == null) {
            body.setCreatorLabel("开发人员");
        }
        return repo.save(body);
    }

    /** 企业数据预览：SQL 数据表真实执行 SQL，EXCEL 数据表读取上传后解析的数据。 */
    @GetMapping("/{id}/preview")
    public Map<String, Object> preview(@PathVariable String id,
                                       @RequestParam(defaultValue = "50") int limit) {
        return tableDataService.preview(find(id), limit);
    }

    /** 编辑器里「执行SQL」：真实连接来源库执行查询，不落库。 */
    @PostMapping("/preview-sql")
    public Map<String, Object> previewSql(@RequestBody Map<String, Object> body) {
        Object connectionId = body.get("connectionId");
        if (connectionId == null || String.valueOf(connectionId).isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请选择来源数据库");
        }
        Object sql = body.get("sql");
        int limit = body.get("limit") == null ? 100 : Integer.parseInt(String.valueOf(body.get("limit")));
        return tableDataService.previewSql(String.valueOf(connectionId), sql == null ? "" : String.valueOf(sql), limit);
    }

    /** EXCEL 数据表上传：解析真实文件内容并落盘，返回列与预览行。 */
    @PostMapping("/import-excel")
    public Map<String, Object> importExcel(@RequestParam("file") MultipartFile file) {
        return tableDataService.importExcel(file);
    }

    @PutMapping
    public DataTableEntity update(@RequestBody DataTableEntity body) {        if (body.getId() == null || body.getId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "id 不能为空");
        }
        return updateById(body.getId(), body);
    }

    @PutMapping("/{id}")
    public DataTableEntity updateById(@PathVariable String id, @RequestBody DataTableEntity body) {
        DataTableEntity existing = find(id);
        MergeUtil.copyNonNull(body, existing);
        existing.setUpdatedAt(TimeUtil.now());
        return repo.save(existing);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        repo.findById(id).ifPresent(tableDataService::deleteStorage);
        repo.deleteById(id);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteByQuery(@RequestParam String id) {
        repo.deleteById(id);
    }

    private DataTableEntity find(String id) {
        return repo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "数据表不存在: " + id));
    }
}
