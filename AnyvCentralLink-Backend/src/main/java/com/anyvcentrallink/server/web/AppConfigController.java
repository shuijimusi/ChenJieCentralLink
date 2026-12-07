package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.entity.AppEntity;
import com.anyvcentrallink.server.repository.AppRepository;
import com.anyvcentrallink.server.service.AppManifestService;
import com.anyvcentrallink.server.common.TimeUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 应用管理页的配置接口：清单读写、自建表元数据、占位符目录、配置校验。 */
@RestController
@RequestMapping("/api/apps/{appId}/config")
@RequiredArgsConstructor
public class AppConfigController {

    private final AppRepository appRepository;
    private final AppManifestService manifestService;
    private final ObjectMapper objectMapper;

    @GetMapping
    public Map<String, Object> load(@PathVariable String appId) {
        AppEntity app = find(appId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("appId", app.getId());
        result.put("appName", app.getName());
        result.put("manifest", manifestService.parse(app.getManifestJson()));
        result.put("tables", manifestService.describeTables());
        result.put("placeholders", placeholders());
        result.put("actions", AppManifestService.ACTIONS);
        return result;
    }

    @PutMapping
    public Map<String, Object> save(@PathVariable String appId, @RequestBody Map<String, Object> body) {
        AppEntity app = find(appId);
        if ("published".equalsIgnoreCase(app.getStatus())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "应用已发布，请先下线后再修改配置");
        }
        Object manifest = body.get("manifest");
        String json;
        try {
            json = manifest instanceof String text ? text : objectMapper.writeValueAsString(manifest == null ? Map.of() : manifest);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "配置不是合法 JSON");
        }
        manifestService.validate(app, json);
        app.setManifestJson(json);
        app.setUpdatedAt(TimeUtil.now());
        appRepository.save(app);
        return Map.of("ok", true, "manifest", manifestService.parse(json));
    }

    private List<Map<String, Object>> placeholders() {
        return List.of(
                Map.of("group", "HTML 文本", "items", List.of(
                        "{appId}", "{appName}", "{database}", "{apiBase}", "{pageSizeMax}",
                        "{userName}", "{name}", "{department}", "{role}", "{serverTime}")),
                Map.of("group", "SQL 模板", "items", List.of(
                        ":page", ":pageSize", ":offset", ":keyword", ":userName", ":name",
                        ":dept", ":roles", ":appId", ":scope")),
                Map.of("group", "JS 上下文", "items", List.of(
                        "ANYV.user", "ANYV.permissions", "ANYV.scope", "ANYV.resources", "ANYV.api"))
        );
    }

    private AppEntity find(String id) {
        return appRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "应用不存在：" + id));
    }
}
