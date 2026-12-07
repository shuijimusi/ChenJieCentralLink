package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.service.AppDataService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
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
import org.springframework.web.bind.annotation.RestController;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * 应用通用数据接口：资源 key 由应用配置决定，接口本身不认识任何业务表。
 * 供 AI 生成的页面通过 ANYV.api.* 调用。
 */
@RestController
@RequestMapping("/api/apps/{appId}")
@RequiredArgsConstructor
public class AppDataController {

    private final AppDataService service;

    @GetMapping("/meta")
    public Map<String, Object> meta(@PathVariable String appId,
                                    @RequestParam(defaultValue = "false") boolean preview) {
        return service.meta(appId, preview);
    }

    @GetMapping("/data/{resource}")
    public Map<String, Object> list(@PathVariable String appId,
                                    @PathVariable String resource,
                                    @RequestParam(defaultValue = "false") boolean preview,
                                    @RequestParam Map<String, String> params) {
        return service.list(appId, resource, params, preview);
    }

    @GetMapping("/data/{resource}/export")
    public ResponseEntity<String> export(@PathVariable String appId,
                                         @PathVariable String resource,
                                         @RequestParam(defaultValue = "false") boolean preview,
                                         @RequestParam Map<String, String> params) {
        String csv = service.exportCsv(appId, resource, params, preview);
        String filename = URLEncoder.encode(resource + ".csv", StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + filename)
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .body(csv);
    }

    @GetMapping("/data/{resource}/{id}")
    public Map<String, Object> detail(@PathVariable String appId,
                                      @PathVariable String resource,
                                      @PathVariable String id,
                                      @RequestParam(defaultValue = "false") boolean preview) {
        return service.detail(appId, resource, id, preview);
    }

    @PostMapping("/data/{resource}")
    public Map<String, Object> create(@PathVariable String appId,
                                      @PathVariable String resource,
                                      @RequestParam(defaultValue = "false") boolean preview,
                                      @RequestBody Map<String, Object> body) {
        return service.create(appId, resource, body, preview);
    }

    @PutMapping("/data/{resource}/{id}")
    public Map<String, Object> update(@PathVariable String appId,
                                      @PathVariable String resource,
                                      @PathVariable String id,
                                      @RequestParam(defaultValue = "false") boolean preview,
                                      @RequestBody Map<String, Object> body) {
        return service.update(appId, resource, id, body, preview);
    }

    @DeleteMapping("/data/{resource}/{id}")
    public Map<String, Object> delete(@PathVariable String appId,
                                      @PathVariable String resource,
                                      @PathVariable String id,
                                      @RequestParam(defaultValue = "false") boolean preview) {
        service.delete(appId, resource, id, preview);
        return Map.of("ok", true);
    }

    @PostMapping("/query/{key}")
    public Map<String, Object> query(@PathVariable String appId,
                                     @PathVariable String key,
                                     @RequestParam(defaultValue = "false") boolean preview,
                                     @RequestBody(required = false) Map<String, String> body) {
        return service.query(appId, key, body == null ? Map.of() : body, preview);
    }
}
