package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.PageResult;
import com.anyvcentrallink.server.entity.CustomFolderEntity;
import com.anyvcentrallink.server.entity.CustomTableEntity;
import com.anyvcentrallink.server.service.CustomTableService;
import com.anyvcentrallink.server.web.dto.CustomTableRequest;
import lombok.RequiredArgsConstructor;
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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 数据空间 - 自建数据：表结构/字段别名为真实数据库操作，数据行只读，自动走 CDC 同步落 pkl。 */
@RestController
@RequestMapping("/api/custom-tables")
@RequiredArgsConstructor
public class CustomTableController {

    private final CustomTableService service;

    @GetMapping
    public PageResult<CustomTableEntity> list(@RequestParam(defaultValue = "1") int page,
                                              @RequestParam(defaultValue = "10") int pageSize,
                                              @RequestParam(required = false) String keyword,
                                              @RequestParam(required = false) String folder) {
        return service.list(page, pageSize, keyword, folder);
    }

    @GetMapping("/folders")
    public List<CustomFolderEntity> folders() {
        return service.folders();
    }

    @PostMapping("/folders")
    public List<CustomFolderEntity> addFolder(@RequestBody Map<String, String> body) {
        return service.addFolder(body.get("path"));
    }

    @PutMapping("/folders/rename")
    public List<CustomFolderEntity> renameFolder(@RequestBody Map<String, String> body) {
        return service.renameFolder(body.get("oldPath"), body.get("newName"));
    }

    @DeleteMapping("/folders")
    public List<CustomFolderEntity> removeFolder(@RequestParam String path) {
        return service.removeFolder(path);
    }

    @GetMapping("/{id}")
    public Map<String, Object> detail(@PathVariable String id) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("table", service.find(id));
        result.put("fields", service.fields(id));
        return result;
    }

    @PostMapping
    public CustomTableEntity create(@RequestBody CustomTableRequest body) {
        return service.create(body);
    }

    @PutMapping("/{id}")
    public CustomTableEntity update(@PathVariable String id, @RequestBody CustomTableRequest body) {
        return service.update(id, body);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        service.delete(id);
    }

    @PostMapping("/{id}/sync")
    public CustomTableEntity sync(@PathVariable String id) {
        return service.sync(id);
    }

    @GetMapping("/{id}/preview")
    public Map<String, Object> preview(@PathVariable String id,
                                       @RequestParam(defaultValue = "50") int limit) {
        return service.preview(id, limit);
    }
}
