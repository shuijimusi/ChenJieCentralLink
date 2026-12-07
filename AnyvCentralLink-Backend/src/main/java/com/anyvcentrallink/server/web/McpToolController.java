package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.Filters;
import com.anyvcentrallink.server.common.MergeUtil;
import com.anyvcentrallink.server.common.PageResult;
import com.anyvcentrallink.server.common.PageableUtil;
import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.McpCallLogEntity;
import com.anyvcentrallink.server.entity.McpToolEntity;
import com.anyvcentrallink.server.entity.SystemSettingEntity;
import com.anyvcentrallink.server.repository.McpCallLogRepository;
import com.anyvcentrallink.server.repository.McpToolRepository;
import com.anyvcentrallink.server.service.McpApiKeyService;
import com.anyvcentrallink.server.service.McpService;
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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/mcp-tools")
@RequiredArgsConstructor
public class McpToolController {

    private final McpToolRepository repo;
    private final McpCallLogRepository callLogRepository;
    private final McpService mcpService;
    private final com.anyvcentrallink.server.service.SkillResolveService skillResolveService;
    private final McpApiKeyService mcpApiKeyService;

    @GetMapping
    public PageResult<McpToolEntity> list(@RequestParam(defaultValue = "1") int page,
                                          @RequestParam(defaultValue = "10") int pageSize,
                                          @RequestParam(required = false) String keyword,
                                          @RequestParam(required = false) String status,
                                          @RequestParam(required = false) String toolType,
                                          @RequestParam(required = false) String folder) {
        Specification<McpToolEntity> spec = (root, query, cb) -> cb.conjunction();
        if (Filters.present(keyword)) {
            spec = spec.and(Filters.keyword(keyword, "name", "toolName", "description"));
        }
        if (Filters.present(status)) {
            String value = status.trim();
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), value));
        } else {
            // 已归档的旧系统工具（合并进 search_datasheets / fetch_table_data 后）不在列表展示，调用日志仍可追溯
            spec = spec.and((root, query, cb) -> cb.or(
                    cb.isNull(root.get("status")),
                    cb.notEqual(root.get("status"), "archived")));
        }
        if (Filters.present(toolType)) {
            String value = toolType.trim();
            spec = spec.and((root, query, cb) -> cb.equal(root.get("toolType"), value));
        }
        if (Filters.present(folder)) {
            spec = spec.and(Filters.folderScope(folder));
        }
        Page<McpToolEntity> result = repo.findAll(spec,
                PageableUtil.of(page, pageSize, Sort.by(Sort.Direction.DESC, "updatedAt")));
        result.getContent().forEach(mcpService::fillEndpoint);
        return new PageResult<>(result.getContent(), result.getTotalElements());
    }

    @GetMapping("/{id}")
    public McpToolEntity get(@PathVariable String id) {
        return mcpService.fillEndpoint(find(id));
    }

    @PostMapping
    public McpToolEntity create(@RequestBody McpToolEntity body) {
        if (body.getToolName() == null || body.getToolName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "工具标识不能为空");
        }
        String toolName = body.getToolName().trim().replaceAll("[^A-Za-z0-9_-]", "_");
        if (repo.existsByToolName(toolName)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "工具标识已存在: " + toolName);
        }
        body.setId("mt" + System.currentTimeMillis());
        body.setToolName(toolName);
        if (body.getName() == null || body.getName().isBlank()) {
            body.setName(toolName);
        }
        if (body.getDescription() == null) {
            body.setDescription("");
        }
        if (body.getInputSchema() == null) {
            body.setInputSchema("[]");
        }
        if (body.getScriptLanguage() == null || body.getScriptLanguage().isBlank()) {
            body.setScriptLanguage("python");
        }
        if (body.getToolType() == null || body.getToolType().isBlank()) {
            body.setToolType("python");
        }
        if (body.getPreviewRows() == null) {
            body.setPreviewRows(20);
        }
        if (body.getCellMaxChars() == null) {
            body.setCellMaxChars(100);
        }
        if (body.getTimeoutSeconds() == null) {
            body.setTimeoutSeconds(60);
        }
        if (body.getSessionTtlMinutes() == null) {
            body.setSessionTtlMinutes(60);
        }
        if (body.getSelfEvolution() == null) {
            body.setSelfEvolution(true);
        }
        if (body.getVersion() == null) {
            body.setVersion("v1.0.0");
        }
        if (body.getOwner() == null || body.getOwner().isBlank()) {
            body.setOwner("开发人员");
        }
        body.setSystemTool(false);
        body.setPermanent(false);
        body.setStatus("draft");
        body.setCreatedAt(TimeUtil.now());
        body.setUpdatedAt(TimeUtil.now());
        body.setPublishedAt(null);
        McpToolEntity saved = mcpService.fillEndpoint(repo.save(body));
        // 工具发生变化，MCP 服务 ApiKey 立即刷新
        mcpApiKeyService.rotate();
        return saved;
    }

    @PutMapping("/{id}")
    public McpToolEntity update(@PathVariable String id, @RequestBody McpToolEntity body) {
        McpToolEntity existing = find(id);
        if (Boolean.TRUE.equals(existing.getSystemTool())) {
            // 系统工具仅允许调整描述、预览行数等参数，脚本与标识不可改
            body.setToolName(null);
            body.setToolType(null);
            body.setScriptContent(null);
            body.setSystemTool(null);
            body.setPermanent(null);
            body.setStatus(null);
        } else if (body.getToolName() != null) {
            String toolName = body.getToolName().trim().replaceAll("[^A-Za-z0-9_-]", "_");
            if (!toolName.equals(existing.getToolName()) && repo.existsByToolName(toolName)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "工具标识已存在: " + toolName);
            }
            body.setToolName(toolName);
        }
        body.setId(null);
        body.setCreatedAt(null);
        body.setPublishedAt(null);
        MergeUtil.copyNonNull(body, existing);
        existing.setUpdatedAt(TimeUtil.now());
        if ("published".equalsIgnoreCase(existing.getStatus())) {
            mcpService.materializeScript(existing);
        }
        McpToolEntity saved = mcpService.fillEndpoint(repo.save(existing));
        mcpApiKeyService.rotate();
        return saved;
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        McpToolEntity existing = find(id);
        if (Boolean.TRUE.equals(existing.getSystemTool())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "系统工具不允许删除");
        }
        repo.deleteById(id);
        mcpApiKeyService.rotate();
    }

    /** 当前 MCP 连接用的 ApiKey（工具变更后自动刷新，前端据此弹窗展示）。 */
    @GetMapping("/api-key")
    public Map<String, Object> apiKey() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("apiKey", mcpApiKeyService.ensure());
        result.put("header", "ApiKey");
        result.put("updatedAt", TimeUtil.now());
        return result;
    }

    /** 手动刷新 MCP ApiKey。 */
    @PostMapping("/api-key/refresh")
    public Map<String, Object> refreshApiKey() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("apiKey", mcpApiKeyService.rotate());
        result.put("header", "ApiKey");
        result.put("updatedAt", TimeUtil.now());
        return result;
    }

    @PostMapping("/{id}/publish")
    public McpToolEntity publish(@PathVariable String id) {
        McpToolEntity saved = mcpService.fillEndpoint(mcpService.publish(find(id)));
        mcpApiKeyService.rotate();
        return saved;
    }

    @PostMapping("/{id}/unpublish")
    public McpToolEntity unpublish(@PathVariable String id) {
        McpToolEntity tool = find(id);
        if (Boolean.TRUE.equals(tool.getSystemTool()) || Boolean.TRUE.equals(tool.getPermanent())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "系统工具永久发布，不允许下线");
        }
        tool.setStatus("offline");
        tool.setUpdatedAt(TimeUtil.now());
        McpToolEntity saved = mcpService.fillEndpoint(repo.save(tool));
        mcpApiKeyService.rotate();
        return saved;
    }

    @PostMapping("/{id}/test")
    public Object test(@PathVariable String id, @RequestBody(required = false) Map<String, Object> params) {
        McpToolEntity tool = find(id);
        return mcpService.invoke(tool.getToolName(), params == null ? new LinkedHashMap<>() : params,
                "开发人员", "开发人员", "test");
    }

    @GetMapping("/settings")
    public List<SystemSettingEntity> settings() {
        return mcpService.settings();
    }

    @PutMapping("/settings/{key}")
    public SystemSettingEntity saveSetting(@PathVariable String key, @RequestBody Map<String, String> body) {
        String value = body.getOrDefault("value", "");
        return mcpService.saveSetting(key, value);
    }

    @GetMapping("/logs")
    public List<McpCallLogEntity> logs(@RequestParam(required = false) String toolName) {
        return toolName == null || toolName.isBlank()
                ? callLogRepository.findTop100ByOrderByCreatedAtDesc()
                : callLogRepository.findTop100ByToolNameOrderByCreatedAtDesc(toolName);
    }

    @GetMapping("/suggestions")
    public List<Map<String, Object>> suggestions(@RequestParam(required = false) String toolName,
                                                 @RequestParam(required = false) String accountSet) {
        // 自升级改为「技能表命中/修正」沉淀：展示技能名 -> 表映射及修正原因
        List<Map<String, Object>> list = new java.util.ArrayList<>();
        for (com.anyvcentrallink.server.entity.McpSkillTableEntity item
                : skillResolveService.skillTables(accountSet, toolName)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("skillName", item.getSkillName());
            row.put("accountSet", item.getAccountSet());
            row.put("database", item.getDatabaseName());
            row.put("table", item.getTableName());
            row.put("source", item.getSource());
            row.put("reason", item.getReason());
            row.put("hitCount", item.getHitCount() == null ? 0 : item.getHitCount());
            row.put("updatedAt", item.getUpdatedAt());
            list.add(row);
        }
        return list;
    }

    private McpToolEntity find(String id) {
        return repo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "MCP 工具不存在: " + id));
    }
}
