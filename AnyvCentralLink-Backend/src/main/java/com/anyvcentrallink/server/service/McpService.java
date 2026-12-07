package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.McpCallLogEntity;
import com.anyvcentrallink.server.entity.McpToolEntity;
import com.anyvcentrallink.server.entity.SystemSettingEntity;
import com.anyvcentrallink.server.repository.McpCallLogRepository;
import com.anyvcentrallink.server.repository.McpToolRepository;
import com.anyvcentrallink.server.repository.SystemSettingRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * MCP 管理：工具脚本发布、调用与自进化。
 * 调用地址：/mcp/{toolName}?UserName=&Name=，两个参数必须出现（可为空），仅已发布工具可访问。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class McpService {

    private final McpToolRepository toolRepository;
    private final SystemSettingRepository settingRepository;
    private final McpCallLogRepository callLogRepository;
    private final SystemToolService systemToolService;
    private final UserSyncService userSyncService;
    private final DataPermissionService permissionService;
    private final ObjectMapper objectMapper;

    @Value("${anyvcentrallink.publish.base-url}")
    private String publishBaseUrl;

    @Value("${anyvcentrallink.mcp.script-dir}")
    private String defaultScriptDir;

    @Value("${anyvcentrallink.pkl.python:python}")
    private String python;

    @Value("${anyvcentrallink.pkl.root}")
    private String pklRoot;

    @PostConstruct
    public void init() {
        seedSetting("mcp.preview_rows", "20", "MCP 查询默认返回预览行数");
        seedSetting("mcp.cell_max_chars", "100", "MCP 返回单元格最大字符数");
        seedSetting("mcp.script_dir", defaultScriptDir, "MCP 工具脚本目录（可被页面参数覆盖）");
        seedSetting("mcp.cleanup_minutes", "1440", "临时脚本/会话文件定时清理间隔（分钟）");
        seedSetting("mcp.session_ttl_minutes", "60", "会话有效时长（分钟）");
        seedSetting("mcp.timeout_seconds", "60", "工具执行超时时间（秒）");
        seedSetting("mcp.self_evolution_enabled", "1", "是否开启调用自进化（常用查询沉淀）");
        seedSetting("mcp.portal.base_url", "", "企业门户地址（纯 IP:端口，不带路由）");
        seedSetting("mcp.portal.username", "", "企业门户登录账号");
        seedSetting("mcp.portal.password", "", "企业门户登录密码（只写不读，留空表示不修改）");
        seedSetting("mcp.portal.publish_base_url", "", "应用发布外网地址（门户可访问的域名，不带 /app-publish）");
        seedSetting("mcp.portal.folder_id", "1", "企业门户外链默认目录 ID（根目录为 1）");
        seedSetting("mcp.portal.timeout_seconds", "15", "企业门户接口超时时间（秒）");
        seedSystemTool("resolve_skill", "技能表解析", "工具一：按账套 + 技能名命中历史在用表；未命中按关键词在账套库内搜索候选表。",
                "[{\"name\":\"accountSet\",\"type\":\"string\",\"required\":false,\"description\":\"账套编码（如 JHYH/LST/THYH）；多账套时必填，也可在 MCP 地址上用 AccountSet= 传默认值\"},"
                        + "{\"name\":\"skillName\",\"type\":\"string\",\"required\":false,\"description\":\"技能名称（智能体所选技能）\"},"
                        + "{\"name\":\"keyword\",\"type\":\"string\",\"required\":false,\"description\":\"技能未命中时的关键词\"}]");
        seedSystemTool("query_pkl", "查询数据源", "工具二：按账套 + 表查询 pkl 并返回数据；无权限字段整列不下发。",
                "[{\"name\":\"accountSet\",\"type\":\"string\",\"required\":false,\"description\":\"账套编码；多账套时必填，传了就不需要 database\"},"
                        + "{\"name\":\"database\",\"type\":\"string\",\"required\":false,\"description\":\"数据库名，仅在未传 accountSet 时使用\"},"
                        + "{\"name\":\"table\",\"type\":\"string\",\"required\":true,\"description\":\"数据表名，支持原名、字典别名或连接名+别名（如 mi / 米 / 高mi / 高米）\"},"
                        + "{\"name\":\"fields\",\"type\":\"string\",\"required\":false,\"description\":\"需要的字段，逗号分隔，支持原字段名或字典字段别名\"},"
                        + "{\"name\":\"limit\",\"type\":\"number\",\"required\":false,\"description\":\"返回行数，默认取系统设置\"},"
                        + "{\"name\":\"reason\",\"type\":\"string\",\"required\":false,"
                        + "\"description\":\"查询技能表之外的表时必填，说明原因，用于修正技能所需的表\"}]");
        seedSystemTool("save_pkl", "落盘数据", "把数据写入数据源 pkl（库名.表名.pkl），写入前剔除无权限字段。",
                "[{\"name\":\"database\",\"type\":\"string\",\"required\":true,\"description\":\"数据库名\"},"
                        + "{\"name\":\"table\",\"type\":\"string\",\"required\":true,\"description\":\"数据表名，支持原名、字典别名或连接名+别名（如 mi / 米 / 高mi / 高米）\"},"
                        + "{\"name\":\"rows\",\"type\":\"array\",\"required\":true,\"description\":\"待写入数据行，键支持原字段名或字典字段别名\"},"
                        + "{\"name\":\"mode\",\"type\":\"string\",\"required\":false,\"description\":\"append 或 overwrite\"},"
                        + "{\"name\":\"primaryKey\",\"type\":\"string\",\"required\":false,\"description\":\"追加时用于去重的主键字段\"}]");
        seedSystemTool("table_relations", "表关系网络", "工具三：给一张表返回它的关系网络（引用了谁、谁引用它），只读平台元数据（ER 图同源），不直连源库。",
                "[{\"name\":\"accountSet\",\"type\":\"string\",\"required\":false,\"description\":\"账套编码；多账套时必填\"},"
                        + "{\"name\":\"database\",\"type\":\"string\",\"required\":false,\"description\":\"数据库名，仅在未传 accountSet 时使用\"},"
                        + "{\"name\":\"table\",\"type\":\"string\",\"required\":true,\"description\":\"表名，支持原名、字典别名或连接名+别名\"},"
                        + "{\"name\":\"depth\",\"type\":\"number\",\"required\":false,\"description\":\"向外展开的跳数，默认 1，最大 3\"}]");
        seedSystemTool("app_page_builder", "AI 应用发布",
                "工具四：AI 应用发布。context 返回标准数据 HTML 骨架与资源/字段/样例；"
                        + "build 把 AI 产出的单文件 HTML 改造成平台应用页（注入占位符/SDK/权限标记、剥离预览数据）；"
                        + "validate 只做发布前校验；publish 读取本机 HTML 绝对路径，构建并发布应用（刷新 ApiKey），"
                        + "再同步企业门户外链：已有则更新 ApiKey 与链接，没有则根目录新建，永不删除。",
                "[{\"name\":\"mode\",\"type\":\"string\",\"required\":true,"
                        + "\"description\":\"context（取上下文）| build（改造 HTML）| validate（只校验）| publish（发布并同步门户）\"},"
                        + "{\"name\":\"appId\",\"type\":\"string\",\"required\":false,"
                        + "\"description\":\"应用 ID；publish 时为空则用 appName + templateAppId 新建\"},"
                        + "{\"name\":\"html\",\"type\":\"string\",\"required\":false,\"description\":\"单文件 HTML，mode=build/validate 时使用\"},"
                        + "{\"name\":\"htmlPath\",\"type\":\"string\",\"required\":false,"
                        + "\"description\":\"本机 HTML 文件绝对路径（mode=publish 必填），后端直接读磁盘，不做上传\"},"
                        + "{\"name\":\"appName\",\"type\":\"string\",\"required\":false,\"description\":\"应用名称 / 门户外链名称\"},"
                        + "{\"name\":\"templateAppId\",\"type\":\"string\",\"required\":false,"
                        + "\"description\":\"新建应用时复用该应用的数据配置（连接、资源清单）\"},"
                        + "{\"name\":\"resourceKey\",\"type\":\"string\",\"required\":false,\"description\":\"要绑定的资源配置 key，默认第一个资源\"},"
                        + "{\"name\":\"syncPortal\",\"type\":\"boolean\",\"required\":false,\"description\":\"是否同步企业门户，默认 true\"},"
                        + "{\"name\":\"dryRun\",\"type\":\"boolean\",\"required\":false,"
                        + "\"description\":\"只预览发布结果与门户 payload，不写应用、不写门户（需传已存在的 appId）\"},"
                        + "{\"name\":\"keepPreviewData\",\"type\":\"boolean\",\"required\":false,\"description\":\"是否保留内嵌样例数据，默认 false（发布版会剥离）\"}]");
        try {
            Files.createDirectories(Paths.get(getSetting("mcp.script_dir", defaultScriptDir)));
        } catch (Exception e) {
            log.warn("初始化 MCP 脚本目录失败: {}", e.getMessage());
        }
    }

    private void seedSetting(String key, String value, String description) {
        if (settingRepository.existsById(key)) {
            return;
        }
        SystemSettingEntity entity = new SystemSettingEntity();
        entity.setKey(key);
        entity.setValue(value);
        entity.setDescription(description);
        entity.setUpdatedAt(TimeUtil.now());
        settingRepository.save(entity);
    }

    private void seedSystemTool(String toolName, String name, String description, String inputSchema) {
        McpToolEntity existing = toolRepository.findByToolName(toolName).orElse(null);
        if (existing != null) {
            // 系统工具契约随版本升级：描述与入参 Schema 每次启动对齐到最新
            if (Boolean.TRUE.equals(existing.getSystemTool())) {
                boolean changed = !description.equals(existing.getDescription())
                        || !inputSchema.equals(existing.getInputSchema())
                        || !name.equals(existing.getName());
                if (changed) {
                    existing.setName(name);
                    existing.setDescription(description);
                    existing.setInputSchema(inputSchema);
                    existing.setUpdatedAt(TimeUtil.now());
                    toolRepository.save(existing);
                }
            }
            return;
        }
        McpToolEntity tool = new McpToolEntity();
        tool.setId("mcp_" + toolName);
        tool.setName(name);
        tool.setToolName(toolName);
        tool.setDescription(description);
        tool.setInputSchema(inputSchema);
        tool.setOutputDesc("返回 JSON 结构，包含 columns / rows / total 等字段");
        tool.setToolType("system");
        tool.setScriptLanguage("builtin");
        tool.setStatus("published");
        tool.setSystemTool(true);
        tool.setPermanent(true);
        tool.setVersion("v1.0.0");
        tool.setPreviewRows(20);
        tool.setCellMaxChars(100);
        tool.setTimeoutSeconds(60);
        tool.setSessionTtlMinutes(60);
        tool.setSelfEvolution(true);
        tool.setOwner("system");
        tool.setCreatedAt(TimeUtil.now());
        tool.setUpdatedAt(TimeUtil.now());
        tool.setPublishedAt(TimeUtil.now());
        toolRepository.save(tool);
    }

    public McpToolEntity fillEndpoint(McpToolEntity tool) {
        String base = publishBaseUrl == null ? "" : publishBaseUrl.replaceAll("/+$", "");
        // 全平台只有一个 MCP 服务入口，工具是否可见/可调用由发布状态决定
        tool.setEndpoint(base + "/mcp?UserName={UserName}&Name={Name}");
        return tool;
    }

    public McpToolEntity publish(McpToolEntity tool) {
        if (tool.getToolName() == null || tool.getToolName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "工具标识不能为空");
        }
        if (!"system".equalsIgnoreCase(tool.getToolType())
                && (tool.getScriptContent() == null || tool.getScriptContent().isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "发布前请先编写工具脚本");
        }
        materializeScript(tool);
        tool.setStatus("published");
        tool.setPublishedAt(TimeUtil.now());
        tool.setUpdatedAt(TimeUtil.now());
        return toolRepository.save(tool);
    }

    public void materializeScript(McpToolEntity tool) {
        if (!"python".equalsIgnoreCase(tool.getToolType())) {
            return;
        }
        try {
            Path dir = Paths.get(getSetting("mcp.script_dir", defaultScriptDir)).toAbsolutePath().normalize();
            Files.createDirectories(dir);
            Path file = dir.resolve(tool.getToolName() + ".py").normalize();
            if (!file.startsWith(dir)) {
                throw new IllegalArgumentException("非法的工具标识");
            }
            Files.writeString(file, tool.getScriptContent() == null ? "" : tool.getScriptContent(),
                    StandardCharsets.UTF_8);
            tool.setScriptPath(file.toString());
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "脚本落盘失败: " + e.getMessage());
        }
    }

    public void validateUserParams(String userName, String name) {
        if (userName == null || name == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "缺少必要参数：UserName、Name 必须全部携带（可以为空）");
        }
    }

    public Object invoke(String toolName, Map<String, Object> params, String userName, String name, String sessionId) {
        McpToolEntity tool = toolRepository.findByToolName(toolName)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "MCP 工具不存在: " + toolName));
        if (!"published".equalsIgnoreCase(tool.getStatus())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "工具未发布，无法访问");
        }
        userSyncService.sync(userName, name, "", "");
        long start = System.currentTimeMillis();
        McpCallLogEntity logEntity = new McpCallLogEntity();
        logEntity.setId("call" + System.nanoTime());
        logEntity.setToolName(toolName);
        logEntity.setUserName(userName);
        logEntity.setSessionId(sessionId);
        logEntity.setCreatedAt(TimeUtil.now());
        try {
            logEntity.setParamsJson(objectMapper.writeValueAsString(params));
        } catch (Exception ignored) {
            logEntity.setParamsJson("{}");
        }
        try {
            Object result;
            if ("system".equalsIgnoreCase(tool.getToolType())) {
                result = systemToolService.execute(toolName, params, userName, sessionId);
            } else {
                result = runPython(tool, params, userName, sessionId);
            }
            logEntity.setStatus("success");
            logEntity.setDurationMs((int) (System.currentTimeMillis() - start));
            if (result instanceof Map<?, ?> map && map.get("returned") instanceof Number number) {
                logEntity.setResultRows(number.intValue());
            }
            callLogRepository.save(logEntity);
            return result;
        } catch (ResponseStatusException e) {
            logEntity.setStatus("failed");
            logEntity.setMessage(e.getReason());
            logEntity.setDurationMs((int) (System.currentTimeMillis() - start));
            callLogRepository.save(logEntity);
            throw e;
        } catch (Exception e) {
            logEntity.setStatus("failed");
            logEntity.setMessage(truncate(e.getMessage(), 500));
            logEntity.setDurationMs((int) (System.currentTimeMillis() - start));
            callLogRepository.save(logEntity);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private Object runPython(McpToolEntity tool, Map<String, Object> params, String userName, String sessionId) throws Exception {
        Path script = Paths.get(getSetting("mcp.script_dir", defaultScriptDir))
                .toAbsolutePath().normalize().resolve(tool.getToolName() + ".py");
        if (!Files.exists(script)) {
            materializeScript(tool);
            script = Paths.get(getSetting("mcp.script_dir", defaultScriptDir))
                    .toAbsolutePath().normalize().resolve(tool.getToolName() + ".py");
        }
        Path paramsFile = Files.createTempFile("mcp-params-", ".json");
        try {
            objectMapper.writeValue(paramsFile.toFile(), params);
            int timeout = tool.getTimeoutSeconds() == null || tool.getTimeoutSeconds() <= 0
                    ? intSetting("mcp.timeout_seconds", 60) : tool.getTimeoutSeconds();
            ProcessBuilder pb = new ProcessBuilder(python, script.toString(), paramsFile.toString());
            pb.environment().put("PYTHONIOENCODING", "utf-8");
            pb.environment().put("MCP_PKL_ROOT", pklRoot);
            pb.environment().put("MCP_USER_NAME", userName == null ? "" : userName);
            pb.environment().put("MCP_SESSION_ID", sessionId == null ? "" : sessionId);
            pb.environment().put("MCP_USER_ROLES", String.join(",", permissionService.resolveRoles(userName)));
            Process process = pb.start();
            String stdout;
            String stderr;
            try (var out = process.getInputStream(); var err = process.getErrorStream()) {
                stdout = new String(out.readAllBytes(), StandardCharsets.UTF_8);
                stderr = new String(err.readAllBytes(), StandardCharsets.UTF_8);
            }
            if (!process.waitFor(timeout, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IllegalStateException("工具执行超时");
            }
            if (process.exitValue() != 0) {
                throw new IllegalStateException(stderr.isBlank() ? "工具执行失败" : stderr.trim());
            }
            try {
                return objectMapper.readValue(stdout, new TypeReference<Object>() {
                });
            } catch (Exception e) {
                Map<String, Object> result = new LinkedHashMap<>();
                result.put("output", stdout);
                return result;
            }
        } finally {
            Files.deleteIfExists(paramsFile);
        }
    }

    public String getSetting(String key, String fallback) {
        return settingRepository.findById(key).map(SystemSettingEntity::getValue).orElse(fallback);
    }

    public int intSetting(String key, int fallback) {
        try {
            return Integer.parseInt(getSetting(key, String.valueOf(fallback)));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public List<SystemSettingEntity> settings() {
        // spec109：这里只列 MCP 自身参数；org.*（企业初始化）、app-download.*（归应用下载管理）、
        // mcp.api.key（已移到工具管理页展示）都不再出现在 MCP 参数配置里。
        return settingRepository.findAll().stream()
                .filter(item -> item.getKey() != null && item.getKey().startsWith("mcp."))
                .filter(item -> !"mcp.api.key".equals(item.getKey()))
                .sorted(java.util.Comparator.comparing(SystemSettingEntity::getKey))
                .map(this::maskedSetting)
                .toList();
    }

    /** 只写不读的参数：接口永不回传明文，保存时留空表示保持原值。 */
    private static final java.util.Set<String> SECRET_SETTINGS = java.util.Set.of("mcp.portal.password");

    public boolean isSecretSetting(String key) {
        return key != null && SECRET_SETTINGS.contains(key);
    }

    /** 回传前端前脱敏：密文类参数值一律置空，前端只显示「已设置 / 留空不修改」。 */
    private SystemSettingEntity maskedSetting(SystemSettingEntity item) {
        if (item == null || !isSecretSetting(item.getKey())) {
            return item;
        }
        SystemSettingEntity copy = new SystemSettingEntity();
        copy.setKey(item.getKey());
        copy.setValue("");
        copy.setDescription(item.getDescription());
        copy.setUpdatedAt(item.getUpdatedAt());
        return copy;
    }

    public SystemSettingEntity saveSetting(String key, String value) {
        if (isSecretSetting(key) && (value == null || value.isBlank())) {
            // 密码留空 = 不修改，避免前端用掩码覆盖真实口令
            return maskedSetting(settingRepository.findById(key).orElseGet(() -> {
                SystemSettingEntity created = new SystemSettingEntity();
                created.setKey(key);
                created.setValue("");
                created.setDescription("");
                created.setUpdatedAt(TimeUtil.now());
                return created;
            }));
        }
        SystemSettingEntity entity = settingRepository.findById(key).orElseGet(() -> {
            SystemSettingEntity created = new SystemSettingEntity();
            created.setKey(key);
            created.setDescription("");
            return created;
        });
        entity.setValue(value);
        entity.setUpdatedAt(TimeUtil.now());
        return maskedSetting(settingRepository.save(entity));
    }

    /** 自进化：把高频调用参数沉淀为建议模板。 */
    public List<Map<String, Object>> suggestions(String toolName) {
        List<McpCallLogEntity> logs = toolName == null || toolName.isBlank()
                ? callLogRepository.findTop100ByOrderByCreatedAtDesc()
                : callLogRepository.findTop100ByToolNameOrderByCreatedAtDesc(toolName);
        Map<String, Map<String, Object>> grouped = new LinkedHashMap<>();
        for (McpCallLogEntity log : logs) {
            if (!"success".equalsIgnoreCase(log.getStatus()) || log.getParamsJson() == null) {
                continue;
            }
            Map<String, Object> item = grouped.computeIfAbsent(log.getParamsJson(), key -> {
                Map<String, Object> created = new LinkedHashMap<>();
                created.put("params", key);
                created.put("count", 0);
                created.put("lastUsedAt", log.getCreatedAt());
                return created;
            });
            item.put("count", ((Number) item.get("count")).intValue() + 1);
        }
        return new ArrayList<>(grouped.values()).stream()
                .sorted((a, b) -> Integer.compare((Integer) b.get("count"), (Integer) a.get("count")))
                .limit(10)
                .toList();
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    public File scriptDir() {
        return Paths.get(getSetting("mcp.script_dir", defaultScriptDir)).toFile();
    }
}
