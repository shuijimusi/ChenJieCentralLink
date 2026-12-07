package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.DataConnectionEntity;
import com.anyvcentrallink.server.repository.DataConnectionRepository;
import com.anyvcentrallink.server.service.KingdeeCatalogService;
import com.anyvcentrallink.server.service.KingdeeClient;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 第三方数据连接 - 金蝶云星空：连接配置、连通性测试、表单（业务对象）目录。
 * 取数全部走 WebAPI，不同步物理表；表单 FormId 直接作为数据源表名。
 */
@RestController
@RequestMapping("/api/kingdee")
@RequiredArgsConstructor
public class KingdeeController {

    private final DataConnectionRepository connectionRepository;
    private final KingdeeClient client;
    private final KingdeeCatalogService catalog;

    /** 支持的产品版本：只有星空走同一套 WebAPI，其他产品明确提示不做。 */
    @GetMapping("/versions")
    public List<Map<String, Object>> versions() {
        List<Map<String, Object>> result = new ArrayList<>();
        result.add(version("k3cloud", "金蝶云星空（V7/V8/V9，公有云与私有云）", true,
                "同一套 WebAPI，可直接接入业务表单"));
        result.add(version("kis", "金蝶 KIS 专业版/旗舰版", false,
                "本地库结构不同，暂不接入"));
        result.add(version("star", "金蝶云星辰", false,
                "开放接口与星空不同，暂不接入"));
        result.add(version("eas", "金蝶 EAS", false,
                "协议不同，暂不接入"));
        return result;
    }

    @GetMapping("/connections/{id}/config")
    public Map<String, Object> config(@PathVariable String id) {
        DataConnectionEntity conn = find(id);
        KingdeeClient.Config cfg = client.config(conn);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("product", cfg.product());
        result.put("serverUrl", cfg.serverUrl());
        result.put("acctId", cfg.acctId());
        result.put("username", cfg.username());
        result.put("appId", cfg.appId());
        // 密钥只写不读：已保存就回掩码，前端留空提交表示不修改
        result.put("appSecretMask", cfg.appSecret().isBlank() ? "" : "********");
        result.put("lcid", cfg.lcid());
        result.put("orgNum", cfg.orgNum());
        result.put("accountSetName", conn.getAccountSetName());
        result.put("database", conn.getDatabase());
        return result;
    }

    @PutMapping("/connections/{id}/config")
    public Map<String, Object> saveConfig(@PathVariable String id, @RequestBody Map<String, Object> body) {
        DataConnectionEntity conn = find(id);
        client.saveConfig(conn, body);
        KingdeeClient.Config cfg = client.config(conn);
        conn.setCategory("kingdee");
        conn.setType("金蝶云星空");
        conn.setHost(cfg.serverUrl());
        conn.setAccountSetCode(cfg.acctId());
        conn.setUsername(cfg.username());
        if (body.get("accountSetName") != null) {
            conn.setAccountSetName(String.valueOf(body.get("accountSetName")));
        }
        if (body.get("database") != null && !String.valueOf(body.get("database")).isBlank()) {
            conn.setDatabase(String.valueOf(body.get("database")).trim());
        } else if (conn.getDatabase() == null || conn.getDatabase().isBlank()) {
            conn.setDatabase(conn.getAccountSetCode());
        }
        conn.setUpdatedAt(TimeUtil.now());
        connectionRepository.save(conn);
        client.invalidate(id);
        return config(id);
    }

    @PostMapping("/connections/{id}/test")
    public Map<String, Object> test(@PathVariable String id) {
        DataConnectionEntity conn = find(id);
        Map<String, Object> result = new LinkedHashMap<>();
        try {
            client.test(conn);
            conn.setStatus("ok");
            result.put("ok", true);
            result.put("message", "金蝶连接成功（WebAPI 登录通过）");
        } catch (Exception e) {
            conn.setStatus("error");
            result.put("ok", false);
            result.put("message", e.getMessage() == null ? "金蝶连接失败" : e.getMessage());
        }
        conn.setUpdatedAt(TimeUtil.now());
        connectionRepository.save(conn);
        return result;
    }

    /** 拉取业务表单目录（FormId + 名称），只落元数据，不产生物理表。 */
    @PostMapping("/connections/{id}/forms/sync")
    public Map<String, Object> syncForms(@PathVariable String id,
                                         @RequestParam(defaultValue = "20000") int maxRows) {
        DataConnectionEntity conn = find(id);
        return catalog.syncForms(conn, maxRows);
    }

    @GetMapping("/connections/{id}/forms")
    public List<Map<String, Object>> forms(@PathVariable String id,
                                           @RequestParam(required = false) String keyword) {
        return catalog.forms(id, keyword);
    }

    /** 表单字段与逻辑外键：编辑表结构时按需拉取一次。 */
    @GetMapping("/connections/{id}/forms/{formId}/fields")
    public List<Map<String, Object>> fields(@PathVariable String id, @PathVariable String formId,
                                            @RequestParam(defaultValue = "false") boolean force) {
        DataConnectionEntity conn = find(id);
        return catalog.ensureMeta(conn, formId, force);
    }

    private DataConnectionEntity find(String id) {
        DataConnectionEntity conn = connectionRepository.findById(id).orElse(null);
        if (conn == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "连接不存在：" + id);
        }
        return conn;
    }

    private Map<String, Object> version(String code, String label, boolean supported, String note) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("code", code);
        item.put("label", label);
        item.put("supported", supported);
        item.put("note", note);
        return item;
    }
}
