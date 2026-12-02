package com.anyvcentrallink.server.web.legacy;

import com.anyvcentrallink.server.legacy.AjaxResult;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.net.InetAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * OA 审批同步（钉钉 → SQL Server）旧接口兼容层。
 * <p>对齐 C# 版 /connect/oaEtl/* 接口：配置读写、钉钉连通性探测、出口 IP、
 * 目标库连通与建表、模板查询/校验、后台同步任务、状态与数据预览。</p>
 */
@Slf4j
@RestController
@RequestMapping("/connect/oaEtl")
@RequiredArgsConstructor
public class LegacyOaEtlController {

    private static final String CONFIG_TABLE = "dbo.connect_oa_etl_config";
    private static final String INSTANCE_TABLE = "dbo.oa_etl_instance";
    private static final String SECRET_MASK = "****";

    private static final int PREVIEW_DAYS = 120;
    private static final int PREVIEW_LIMIT = 200;

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter MINUTE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private static final String CREATE_CONFIG_TABLE_SQL = "IF OBJECT_ID(N'" + CONFIG_TABLE + "', N'U') IS NULL\n"
            + "BEGIN\n"
            + "    CREATE TABLE " + CONFIG_TABLE + " (\n"
            + "        id INT NOT NULL PRIMARY KEY,\n"
            + "        config_json NVARCHAR(MAX) NULL,\n"
            + "        update_time NVARCHAR(32) NULL\n"
            + "    )\n"
            + "END";

    private static final String CREATE_INSTANCE_TABLE_SQL = "IF OBJECT_ID(N'" + INSTANCE_TABLE + "', N'U') IS NULL\n"
            + "BEGIN\n"
            + "    CREATE TABLE " + INSTANCE_TABLE + " (\n"
            + "        process_instance_id NVARCHAR(128) NOT NULL PRIMARY KEY,\n"
            + "        title NVARCHAR(500) NULL,\n"
            + "        status NVARCHAR(64) NULL,\n"
            + "        originator NVARCHAR(255) NULL,\n"
            + "        create_time NVARCHAR(32) NULL,\n"
            + "        finished_time NVARCHAR(32) NULL,\n"
            + "        raw_json NVARCHAR(MAX) NULL\n"
            + "    )\n"
            + "END";

    private static final String PREVIEW_FILTER = "WHERE TRY_CONVERT(datetime2, create_time) >= DATEADD(day, -"
            + PREVIEW_DAYS + ", SYSDATETIME()) OR TRY_CONVERT(bigint, create_time) >= ?";

    private static final String PREVIEW_ROWS_SQL = "SELECT TOP (" + PREVIEW_LIMIT + ") "
            + "process_instance_id, title, status, originator, create_time, finished_time, raw_json "
            + "FROM " + INSTANCE_TABLE + " " + PREVIEW_FILTER + " ORDER BY create_time DESC";

    private static final String PREVIEW_COUNT_SQL = "SELECT COUNT(1) FROM " + INSTANCE_TABLE + " " + PREVIEW_FILTER;

    private static final RunStatus RUN_STATUS = new RunStatus();

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    @PostConstruct
    public void initConfigTable() {
        try {
            jdbc.execute(CREATE_CONFIG_TABLE_SQL);
        } catch (Exception error) {
            log.warn("初始化 OA ETL 配置表失败: {}", rootMessage(error));
        }
    }

    /* ============================ 配置 ============================ */

    @GetMapping("/config")
    public AjaxResult getConfig() {
        Map<String, Object> config = loadConfig();
        Map<String, Object> masked = new LinkedHashMap<>(config);
        String secret = str(config.get("appSecret"));
        if (secret != null && !secret.isBlank()) {
            masked.put("appSecret", SECRET_MASK);
        }
        return AjaxResult.success(masked);
    }

    @PostMapping("/config")
    public AjaxResult saveConfig(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> incoming = body == null ? new LinkedHashMap<>() : new LinkedHashMap<>(body);
        incoming.remove("id");
        incoming.remove("updateTime");

        Map<String, Object> config = loadConfig();
        Object secret = incoming.get("appSecret");
        if (secret == null || str(secret).isBlank() || SECRET_MASK.equals(str(secret).trim())) {
            incoming.put("appSecret", config.getOrDefault("appSecret", ""));
        }
        config.putAll(incoming);
        try {
            saveConfigMap(config);
        } catch (Exception error) {
            return AjaxResult.error("保存配置失败：" + rootMessage(error));
        }
        return AjaxResult.success();
    }

    /* ============================ 钉钉连通性 ============================ */

    @PostMapping("/testDingtalk")
    public AjaxResult testDingtalk() {
        Map<String, Object> config = loadConfig();
        String appKey = str(config.get("appKey"));
        String appSecret = str(config.get("appSecret"));
        if (appKey == null || appKey.isBlank() || appSecret == null || appSecret.isBlank()) {
            return AjaxResult.success("钉钉连接失败：未配置 AppKey / AppSecret，请先保存凭证");
        }
        try {
            String token = fetchAccessToken(appKey, appSecret);
            return AjaxResult.success("钉钉连接成功，已获取 accessToken（长度 " + token.length() + "）");
        } catch (Exception error) {
            return AjaxResult.success("钉钉连接失败：" + rootMessage(error));
        }
    }

    @GetMapping("/serverIp")
    public AjaxResult serverIp() {
        try {
            HttpResponse<String> response = getJson("https://api.ipify.org?format=json", Map.of());
            Map<String, Object> body = parseJsonMap(response.body());
            String ip = str(body.get("ip"));
            if (response.statusCode() >= 200 && response.statusCode() < 300 && ip != null && !ip.isBlank()) {
                return AjaxResult.success(ip);
            }
        } catch (Exception error) {
            log.warn("探测公网出口 IP 失败: {}", rootMessage(error));
        }
        try {
            return AjaxResult.success(InetAddress.getLocalHost().getHostAddress());
        } catch (Exception error) {
            return AjaxResult.success("");
        }
    }

    /* ============================ 目标数据库 ============================ */

    @PostMapping("/testDb")
    public AjaxResult testDb() {
        Map<String, Object> config = loadConfig();
        String targetConn = str(config.get("targetConn"));
        try (Connection connection = openTargetConnection(targetConn)) {
            ensureInstanceTable(connection);
            String where = targetConn == null || targetConn.isBlank() ? "系统库" : "目标库";
            return AjaxResult.success("数据库连接成功，ETL 表已就绪（" + where + "）");
        } catch (Exception error) {
            return AjaxResult.success("数据库连接失败：" + rootMessage(error));
        }
    }

    /* ============================ 审批模板 ============================ */

    @GetMapping("/templates")
    public AjaxResult templates() {
        Map<String, Object> config = loadConfig();
        String appKey = str(config.get("appKey"));
        String appSecret = str(config.get("appSecret"));
        if (appKey == null || appKey.isBlank() || appSecret == null || appSecret.isBlank()) {
            return AjaxResult.error("未配置 AppKey / AppSecret，无法查询模板");
        }
        try {
            String token = fetchAccessToken(appKey, appSecret);
            List<Map<String, Object>> templates = new ArrayList<>();
            String fetchError = null;
            try {
                templates = fetchManageableTemplates(token);
            } catch (Exception error) {
                fetchError = rootMessage(error);
                log.warn("查询钉钉可管理模板失败: {}", fetchError);
            }
            if (templates.isEmpty()) {
                templates = resolveConfiguredTemplates(token, toTemplateList(config.get("templates")));
            }
            if (templates.isEmpty() && fetchError != null) {
                return AjaxResult.error("查询模板失败：" + fetchError);
            }
            return AjaxResult.success(templates);
        } catch (Exception error) {
            return AjaxResult.error("查询模板失败：" + rootMessage(error));
        }
    }

    @PostMapping("/verifyTemplates")
    public AjaxResult verifyTemplates() {
        Map<String, Object> config = loadConfig();
        String appKey = str(config.get("appKey"));
        String appSecret = str(config.get("appSecret"));
        if (appKey == null || appKey.isBlank() || appSecret == null || appSecret.isBlank()) {
            return AjaxResult.success("模板验证失败：未配置 AppKey / AppSecret");
        }
        List<String> templates = toTemplateList(config.get("templates"));
        if (templates.isEmpty()) {
            return AjaxResult.success("模板验证失败：未配置任何审批模板");
        }
        try {
            String token = fetchAccessToken(appKey, appSecret);
            Map<String, String> nameToCode = new LinkedHashMap<>();
            try {
                for (Map<String, Object> template : fetchManageableTemplates(token)) {
                    String name = str(template.get("name"));
                    String code = str(template.get("code"));
                    if (name != null && code != null) {
                        nameToCode.put(name, code);
                    }
                }
            } catch (Exception error) {
                log.warn("查询钉钉可管理模板失败，改为逐个解析: {}", rootMessage(error));
            }

            List<String> resolved = new ArrayList<>();
            List<String> failures = new ArrayList<>();
            for (String template : templates) {
                if (isProcessCode(template)) {
                    resolved.add(template);
                    continue;
                }
                String code = nameToCode.get(template);
                if (code == null || code.isBlank()) {
                    try {
                        code = resolveProcessCode(token, template);
                    } catch (Exception error) {
                        code = null;
                        failures.add(template + "（" + rootMessage(error) + "）");
                    }
                }
                if (code != null && !code.isBlank()) {
                    resolved.add(code);
                } else {
                    resolved.add(template);
                    if (failures.stream().noneMatch(item -> item.startsWith(template + "（"))) {
                        failures.add(template);
                    }
                }
            }

            config.put("templates", resolved);
            saveConfigMap(config);

            if (failures.isEmpty()) {
                return AjaxResult.success("模板验证成功，已替换 " + resolved.size() + " 个模板为 processCode");
            }
            if (resolved.size() == failures.size()) {
                return AjaxResult.success("模板验证失败：" + String.join("；", failures));
            }
            return AjaxResult.success("模板验证部分成功，失败：" + String.join("；", failures));
        } catch (Exception error) {
            return AjaxResult.success("模板验证失败：" + rootMessage(error));
        }
    }

    /* ============================ 同步任务 ============================ */

    @PostMapping("/run")
    public AjaxResult run(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> config = loadConfig();
        String mode = str(body == null ? null : body.get("mode"));
        if (mode == null || mode.isBlank()) {
            mode = str(config.get("mode"));
        }
        if (mode == null || mode.isBlank()) {
            mode = "incremental";
        }
        mode = mode.trim().toLowerCase(Locale.ROOT);

        String appKey = str(config.get("appKey"));
        String appSecret = str(config.get("appSecret"));

        if (!RUN_STATUS.startIfIdle(mode)) {
            return AjaxResult.error("同步任务正在运行中，请稍后再试");
        }
        if (appKey == null || appKey.isBlank() || appSecret == null || appSecret.isBlank()) {
            RUN_STATUS.fail("未配置钉钉 AppKey / AppSecret，无法执行同步");
            return AjaxResult.success();
        }

        final String runMode = mode;
        Thread worker = new Thread(() -> executeSync(config, runMode), "oa-etl-sync");
        worker.setDaemon(true);
        worker.start();
        return AjaxResult.success();
    }

    @GetMapping("/status")
    public AjaxResult status() {
        return AjaxResult.success(RUN_STATUS.snapshot());
    }

    /* ============================ 数据预览 ============================ */

    @GetMapping("/preview")
    public AjaxResult preview() {
        Map<String, Object> config = loadConfig();
        long endMillis = System.currentTimeMillis();
        long startMillis = endMillis - PREVIEW_DAYS * 24L * 3600L * 1000L;
        try (Connection connection = openTargetConnection(str(config.get("targetConn")))) {
            ensureInstanceTable(connection);
            int total = countInstances(connection, startMillis);
            PreviewData data = readPreview(connection, startMillis);
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("instanceTotal", total);
            result.put("total", total);
            result.put("windowDays", PREVIEW_DAYS);
            result.put("windowStart", formatMinute(startMillis));
            result.put("windowEnd", formatMinute(endMillis));
            result.put("rows", data.rows);
            result.put("formTotal", data.formTotal);
            result.put("opTotal", data.opTotal);
            result.put("taskTotal", data.taskTotal);
            result.put("templateCount", data.templateCount);
            return AjaxResult.success(result);
        } catch (Exception error) {
            return AjaxResult.error("预览失败：" + rootMessage(error));
        }
    }

    /* ============================ 同步实现 ============================ */

    private void executeSync(Map<String, Object> config, String mode) {
        try {
            String token = fetchAccessToken(str(config.get("appKey")), str(config.get("appSecret")));
            RUN_STATUS.log("钉钉 accessToken 获取成功");

            List<String> templates = toTemplateList(config.get("templates"));
            if (templates.isEmpty()) {
                RUN_STATUS.fail("未配置审批模板，请先在页面添加模板并验证");
                return;
            }

            int pageSize = clamp(intVal(config.get("pageSize"), 50), 1, 100);
            int fullDays = clamp(intVal(config.get("fullDays"), 90), 1, 3650);
            int overlapDays = clamp(intVal(config.get("overlapDays"), 3), 0, 30);
            double sleepSeconds = doubleVal(config.get("batchSleepSeconds"), 0.2);

            try (Connection connection = openTargetConnection(str(config.get("targetConn")))) {
                ensureInstanceTable(connection);
                long end = System.currentTimeMillis();
                long start = computeStart(connection, mode, fullDays, overlapDays, end);
                RUN_STATUS.log("同步窗口：" + formatMinute(start) + " ~ " + formatMinute(end));

                for (String template : templates) {
                    String processCode = template;
                    if (!isProcessCode(template)) {
                        try {
                            processCode = resolveProcessCode(token, template);
                        } catch (Exception error) {
                            RUN_STATUS.addFailed();
                            RUN_STATUS.log("模板「" + template + "」解析失败：" + rootMessage(error));
                            continue;
                        }
                    }
                    if (processCode == null || processCode.isBlank()) {
                        RUN_STATUS.addFailed();
                        RUN_STATUS.log("模板「" + template + "」未找到 processCode，已跳过");
                        continue;
                    }

                    RUN_STATUS.log("开始拉取模板：" + processCode);
                    long nextToken = 0;
                    int batch = 0;
                    while (batch < 10000) {
                        Map<String, Object> result = queryInstanceIds(token, processCode, start, end, nextToken, pageSize);
                        List<Object> ids = extractIds(result);
                        batch++;
                        for (Object idValue : ids) {
                            String instanceId = instanceIdOf(idValue);
                            if (instanceId == null || instanceId.isBlank()) {
                                continue;
                            }
                            RUN_STATUS.addTotal();
                            try {
                                Map<String, Object> detail = fetchInstanceDetail(token, instanceId);
                                upsertInstance(connection, detail, instanceId);
                                RUN_STATUS.addSuccess();
                            } catch (Exception error) {
                                RUN_STATUS.addFailed();
                                RUN_STATUS.log("实例 " + instanceId + " 同步失败：" + rootMessage(error));
                            }
                        }
                        RUN_STATUS.log("模板 " + processCode + " 第 " + batch + " 批，返回 " + ids.size() + " 条");
                        nextToken = longVal(result.get("nextToken"), 0);
                        if (nextToken <= 0 || ids.isEmpty()) {
                            break;
                        }
                        if (sleepSeconds > 0) {
                            Thread.sleep((long) (sleepSeconds * 1000));
                        }
                    }
                }
                RUN_STATUS.finish();
            }
        } catch (Exception error) {
            RUN_STATUS.fail(rootMessage(error));
        }
    }

    private long computeStart(Connection connection, String mode, int fullDays, int overlapDays, long end) {
        if (!"incremental".equalsIgnoreCase(mode)) {
            return end - fullDays * 24L * 3600L * 1000L;
        }
        Long latest = latestCreateMillis(connection);
        if (latest == null) {
            RUN_STATUS.log("目标库暂无历史数据，增量任务按 " + fullDays + " 天回溯");
            return end - fullDays * 24L * 3600L * 1000L;
        }
        long start = latest - overlapDays * 24L * 3600L * 1000L;
        if (start >= end) {
            start = end - 24L * 3600L * 1000L;
        }
        return start;
    }

    private Long latestCreateMillis(Connection connection) {
        String sql = "SELECT TOP (1) create_time FROM " + INSTANCE_TABLE
                + " WHERE create_time IS NOT NULL"
                + " ORDER BY COALESCE(TRY_CONVERT(bigint, create_time), 0) DESC, create_time DESC";
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql)) {
            if (resultSet.next()) {
                return parseTimeMillis(resultSet.getString(1));
            }
        } catch (Exception error) {
            log.warn("读取最新同步时间失败: {}", rootMessage(error));
        }
        return null;
    }

    private void upsertInstance(Connection connection, Map<String, Object> detail, String fallbackId) throws Exception {
        String instanceId = firstNonBlank(str(detail.get("processInstanceId")), fallbackId);
        if (instanceId == null || instanceId.isBlank()) {
            return;
        }
        String title = truncate(str(detail.get("title")), 500);
        String status = truncate(str(detail.get("status")), 64);
        String originator = truncate(firstNonBlank(
                str(detail.get("originatorName")),
                str(detail.get("originatorUserId")),
                str(detail.get("originatorDeptId"))), 255);
        String createTime = truncate(storedTime(detail.get("createTime")), 32);
        String finishTime = truncate(storedTime(detail.get("finishTime")), 32);
        String rawJson = objectMapper.writeValueAsString(detail);

        String updateSql = "UPDATE " + INSTANCE_TABLE
                + " SET title = ?, status = ?, originator = ?, create_time = ?, finished_time = ?, raw_json = ?"
                + " WHERE process_instance_id = ?";
        try (PreparedStatement update = connection.prepareStatement(updateSql)) {
            update.setString(1, title);
            update.setString(2, status);
            update.setString(3, originator);
            update.setString(4, createTime);
            update.setString(5, finishTime);
            update.setString(6, rawJson);
            update.setString(7, instanceId);
            int affected = update.executeUpdate();
            if (affected > 0) {
                return;
            }
        }

        String insertSql = "INSERT INTO " + INSTANCE_TABLE
                + " (process_instance_id, title, status, originator, create_time, finished_time, raw_json)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement insert = connection.prepareStatement(insertSql)) {
            insert.setString(1, instanceId);
            insert.setString(2, title);
            insert.setString(3, status);
            insert.setString(4, originator);
            insert.setString(5, createTime);
            insert.setString(6, finishTime);
            insert.setString(7, rawJson);
            insert.executeUpdate();
        }
    }

    /* ============================ 钉钉 OpenAPI ============================ */

    private String fetchAccessToken(String appKey, String appSecret) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("appKey", appKey);
        payload.put("appSecret", appSecret);
        HttpResponse<String> response = postJson(
                "https://api.dingtalk.com/v1.0/oauth2/accessToken",
                objectMapper.writeValueAsString(payload), Map.of());
        Map<String, Object> root = parseJsonMap(response.body());
        String token = firstNonBlank(str(root.get("accessToken")), str(root.get("access_token")));
        if (token == null || token.isBlank()) {
            throw new IllegalStateException("HTTP " + response.statusCode() + "：" + abbreviate(response.body(), 300));
        }
        return token;
    }

    private List<Map<String, Object>> fetchManageableTemplates(String token) throws Exception {
        String url = "https://api.dingtalk.com/v1.0/workflow/processes/managements/templates?access_token="
                + encode(token);
        HttpResponse<String> response = getJson(url, authHeaders(token));
        Map<String, Object> root = parseJsonMap(response.body());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("HTTP " + response.statusCode() + "：" + abbreviate(response.body(), 300));
        }
        Object success = root.get("success");
        if (success != null && !Boolean.parseBoolean(String.valueOf(success)) && root.get("result") == null) {
            throw new IllegalStateException(firstNonBlank(
                    str(root.get("message")), str(root.get("errmsg")), abbreviate(response.body(), 300)));
        }

        List<Map<String, Object>> templates = new ArrayList<>();
        for (Map<String, Object> item : extractList(root.get("result"))) {
            String name = firstNonBlank(str(item.get("name")), str(item.get("processName")), str(item.get("title")));
            String code = firstNonBlank(str(item.get("processCode")), str(item.get("code")));
            if (name == null && code == null) {
                continue;
            }
            Map<String, Object> dto = new LinkedHashMap<>(item);
            dto.put("name", name == null ? code : name);
            dto.put("code", code == null ? name : code);
            templates.add(dto);
        }
        return templates;
    }

    private List<Map<String, Object>> resolveConfiguredTemplates(String token, List<String> templates) {
        List<Map<String, Object>> resolved = new ArrayList<>();
        for (String template : templates) {
            Map<String, Object> item = new LinkedHashMap<>();
            if (isProcessCode(template)) {
                item.put("name", template);
                item.put("code", template);
                resolved.add(item);
                continue;
            }
            try {
                String code = resolveProcessCode(token, template);
                if (code != null && !code.isBlank()) {
                    item.put("name", template);
                    item.put("code", code);
                    resolved.add(item);
                }
            } catch (Exception error) {
                log.warn("解析模板「{}」失败: {}", template, rootMessage(error));
            }
        }
        return resolved;
    }

    private String resolveProcessCode(String token, String name) throws Exception {
        String url = "https://oapi.dingtalk.com/topapi/process/get_by_name?access_token=" + encode(token);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", name);
        HttpResponse<String> response = postJson(url, objectMapper.writeValueAsString(payload), Map.of());
        Map<String, Object> root = parseJsonMap(response.body());
        long errcode = longVal(root.get("errcode"), -1);
        if (errcode != 0) {
            throw new IllegalStateException(firstNonBlank(
                    str(root.get("errmsg")), "HTTP " + response.statusCode()));
        }
        Object result = root.get("result");
        if (result instanceof Map<?, ?> map) {
            Map<String, Object> data = castMap(map);
            return firstNonBlank(str(data.get("process_code")), str(data.get("processCode")));
        }
        return null;
    }

    private Map<String, Object> queryInstanceIds(String token, String processCode, long start, long end,
                                                 long nextToken, int maxResults) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("processCode", processCode);
        payload.put("startTime", start);
        payload.put("endTime", end);
        payload.put("nextToken", nextToken);
        payload.put("maxResults", maxResults);

        HttpResponse<String> response = postJson(
                "https://api.dingtalk.com/v1.0/workflow/processes/instanceIds/query",
                objectMapper.writeValueAsString(payload), authHeaders(token));
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("HTTP " + response.statusCode() + "：" + abbreviate(response.body(), 300));
        }
        Map<String, Object> root = parseJsonMap(response.body());
        Object result = root.get("result");
        return result instanceof Map<?, ?> map ? castMap(map) : new LinkedHashMap<>();
    }

    private Map<String, Object> fetchInstanceDetail(String token, String instanceId) throws Exception {
        String url = "https://api.dingtalk.com/v1.0/workflow/processInstances?processInstanceId="
                + encode(instanceId);
        HttpResponse<String> response = getJson(url, authHeaders(token));
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("HTTP " + response.statusCode() + "：" + abbreviate(response.body(), 300));
        }
        Map<String, Object> root = parseJsonMap(response.body());
        Object result = root.get("result");
        return result instanceof Map<?, ?> map ? castMap(map) : root;
    }

    private Map<String, String> authHeaders(String token) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("x-acs-dingtalk-access-token", token);
        return headers;
    }

    private HttpResponse<String> getJson(String url, Map<String, String> headers) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "application/json")
                .GET();
        headers.forEach(builder::header);
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private HttpResponse<String> postJson(String url, String body, Map<String, String> headers) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        headers.forEach(builder::header);
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    /* ============================ 数据库辅助 ============================ */

    private Connection openTargetConnection(String targetConn) throws Exception {
        if (targetConn == null || targetConn.isBlank()) {
            DataSource dataSource = jdbc.getDataSource();
            if (dataSource == null) {
                throw new IllegalStateException("系统数据源未初始化");
            }
            return dataSource.getConnection();
        }
        DriverManager.setLoginTimeout(10);
        String trimmed = targetConn.trim();
        Map<String, String> parts = parseConnectionString(trimmed);
        if (trimmed.toLowerCase(Locale.ROOT).startsWith("jdbc:")) {
            String user = firstNonBlank(parts.get("user id"), parts.get("userid"), parts.get("user"), parts.get("uid"));
            String password = firstNonBlank(parts.get("password"), parts.get("pwd"));
            if (user == null && password == null) {
                return DriverManager.getConnection(trimmed);
            }
            return DriverManager.getConnection(trimmed, user, password);
        }

        String host = firstNonBlank(parts.get("data source"), parts.get("server"), parts.get("address"), "localhost");
        String database = firstNonBlank(parts.get("initial catalog"), parts.get("database"), "anyvcentrallink");
        String user = firstNonBlank(parts.get("user id"), parts.get("uid"), parts.get("user"));
        String password = firstNonBlank(parts.get("password"), parts.get("pwd"));
        String encrypt = firstNonBlank(parts.get("encrypt"), "true");
        String trust = firstNonBlank(parts.get("trustservercertificate"), parts.get("trust server certificate"), "true");
        String instance = firstNonBlank(parts.get("instance name"), parts.get("instance"));
        String port = parts.get("port");

        String hostPart = host == null ? "localhost" : host;
        if (hostPart.contains(",")) {
            String[] split = hostPart.split(",", 2);
            hostPart = split[0];
            if (port == null || port.isBlank()) {
                port = split[1];
            }
        }
        if (hostPart.contains("\\")) {
            String[] split = hostPart.split("\\\\", 2);
            hostPart = split[0];
            if (instance == null || instance.isBlank()) {
                instance = split[1];
            }
        }

        StringBuilder url = new StringBuilder("jdbc:sqlserver://").append(hostPart);
        if (port != null && !port.isBlank()) {
            url.append(":").append(port.trim());
        }
        url.append(";databaseName=").append(database);
        url.append(";encrypt=").append(encrypt);
        url.append(";trustServerCertificate=").append(trust);
        if (instance != null && !instance.isBlank()) {
            url.append(";instanceName=").append(instance);
        }
        if (user == null && password == null) {
            return DriverManager.getConnection(url.toString());
        }
        return DriverManager.getConnection(url.toString(), user, password);
    }

    private void ensureInstanceTable(Connection connection) throws Exception {
        try (Statement statement = connection.createStatement()) {
            statement.execute(CREATE_INSTANCE_TABLE_SQL);
        }
    }

    private int countInstances(Connection connection, long thresholdMillis) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(PREVIEW_COUNT_SQL)) {
            statement.setLong(1, thresholdMillis);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? resultSet.getInt(1) : 0;
            }
        }
    }

    private PreviewData readPreview(Connection connection, long thresholdMillis) throws Exception {
        PreviewData data = new PreviewData();
        Set<String> templateCodes = new HashSet<>();
        try (PreparedStatement statement = connection.prepareStatement(PREVIEW_ROWS_SQL)) {
            statement.setLong(1, thresholdMillis);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    String rawJson = resultSet.getString("raw_json");
                    Map<String, Object> raw = parseJsonMap(rawJson);
                    String processCode = firstNonBlank(str(raw.get("processCode")), str(raw.get("process_code")));
                    if (processCode != null && !processCode.isBlank()) {
                        templateCodes.add(processCode);
                    }
                    data.formTotal += sizeOf(raw.get("formComponentValues"));
                    data.opTotal += sizeOf(raw.get("operationRecords"));
                    data.taskTotal += sizeOf(raw.get("tasks"));
                    data.rows.add(previewRow(
                            resultSet.getString("process_instance_id"),
                            resultSet.getString("title"),
                            resultSet.getString("status"),
                            resultSet.getString("originator"),
                            resultSet.getString("create_time"),
                            resultSet.getString("finished_time"),
                            raw));
                }
            }
        }
        data.templateCount = templateCodes.size();
        return data;
    }

    private Map<String, Object> previewRow(String instanceId, String title, String status, String originator,
                                           String createTime, String finishTime, Map<String, Object> raw) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("processInstanceId", instanceId);
        row.put("createTime", firstNonBlank(createTime, str(raw.get("createTime"))));
        row.put("processName", firstNonBlank(
                str(raw.get("processName")), str(raw.get("process_name")), str(raw.get("templateName"))));
        row.put("processCode", firstNonBlank(str(raw.get("processCode")), str(raw.get("process_code"))));
        row.put("originatorName", firstNonBlank(
                str(raw.get("originatorName")), str(raw.get("originator_name")), originator));
        row.put("title", firstNonBlank(title, str(raw.get("title"))));
        row.put("statusName", firstNonBlank(
                str(raw.get("statusName")), str(raw.get("status_name")), status));
        row.put("resultName", firstNonBlank(
                str(raw.get("resultName")), str(raw.get("result_name")), str(raw.get("result"))));
        row.put("finishTime", firstNonBlank(finishTime, str(raw.get("finishTime"))));
        row.put("originator", originator);
        row.put("status", status);
        return row;
    }

    /* ============================ 配置读写 ============================ */

    private Map<String, Object> loadConfig() {
        Map<String, Object> config = new LinkedHashMap<>();
        try {
            List<String> rows = jdbc.queryForList(
                    "SELECT config_json FROM " + CONFIG_TABLE + " WHERE id = 1", String.class);
            if (!rows.isEmpty() && rows.get(0) != null && !rows.get(0).isBlank()) {
                Map<String, Object> parsed = objectMapper.readValue(
                        rows.get(0), new TypeReference<Map<String, Object>>() {
                        });
                config.putAll(parsed);
            }
        } catch (Exception error) {
            log.warn("读取 OA ETL 配置失败: {}", rootMessage(error));
        }
        return config;
    }

    private void saveConfigMap(Map<String, Object> config) throws Exception {
        String json = objectMapper.writeValueAsString(config);
        String now = nowText();
        String sql = "MERGE " + CONFIG_TABLE + " AS t"
                + " USING (SELECT 1 AS id) AS s ON t.id = s.id"
                + " WHEN MATCHED THEN UPDATE SET config_json = ?, update_time = ?"
                + " WHEN NOT MATCHED THEN INSERT (id, config_json, update_time) VALUES (1, ?, ?);";
        jdbc.update(sql, json, now, json, now);
    }

    /* ============================ 通用工具 ============================ */

    private List<Map<String, Object>> extractList(Object raw) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (raw instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> map) {
                    out.add(castMap(map));
                }
            }
        } else if (raw instanceof Map<?, ?> map) {
            Map<String, Object> data = castMap(map);
            for (String key : List.of("list", "templates", "data", "items", "result")) {
                if (data.containsKey(key)) {
                    out.addAll(extractList(data.get(key)));
                }
            }
            if (out.isEmpty() && (data.containsKey("name") || data.containsKey("processCode")
                    || data.containsKey("code"))) {
                out.add(data);
            }
        }
        return out;
    }

    private List<Object> extractIds(Map<String, Object> result) {
        List<Object> out = new ArrayList<>();
        Object raw = result.get("list");
        if (raw == null) {
            raw = result.get("instanceIds");
        }
        if (raw == null) {
            raw = result.get("data");
        }
        if (raw instanceof List<?> list) {
            out.addAll(list);
        }
        return out;
    }

    private String instanceIdOf(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> data = castMap(map);
            return firstNonBlank(str(data.get("processInstanceId")), str(data.get("instanceId")));
        }
        return str(value);
    }

    private Map<String, Object> parseJsonMap(String text) {
        if (text == null || text.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            Map<String, Object> parsed = objectMapper.readValue(
                    text, new TypeReference<Map<String, Object>>() {
                    });
            return parsed == null ? new LinkedHashMap<>() : parsed;
        } catch (Exception ignored) {
            return new LinkedHashMap<>();
        }
    }

    private Map<String, Object> castMap(Map<?, ?> map) {
        Map<String, Object> out = new LinkedHashMap<>();
        map.forEach((key, value) -> out.put(String.valueOf(key), value));
        return out;
    }

    private Map<String, String> parseConnectionString(String text) {
        Map<String, String> out = new LinkedHashMap<>();
        if (text == null || text.isBlank()) {
            return out;
        }
        for (String part : text.split(";")) {
            int index = part.indexOf('=');
            if (index <= 0) {
                continue;
            }
            out.put(part.substring(0, index).trim().toLowerCase(Locale.ROOT), part.substring(index + 1).trim());
        }
        return out;
    }

    private List<String> toTemplateList(Object raw) {
        List<String> out = new ArrayList<>();
        if (raw instanceof List<?> list) {
            for (Object item : list) {
                String value = str(item);
                if (value != null && !value.isBlank()) {
                    out.add(value.trim());
                }
            }
        } else if (raw != null) {
            for (String part : str(raw).split("[,，\\n\\r]+")) {
                if (!part.isBlank()) {
                    out.add(part.trim());
                }
            }
        }
        return out.stream().distinct().toList();
    }

    private static boolean isProcessCode(String value) {
        return value != null && value.trim().toUpperCase(Locale.ROOT).startsWith("PROC-");
    }

    private static int sizeOf(Object value) {
        return value instanceof List<?> list ? list.size() : 0;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static String truncate(String value, int max) {
        if (value != null && value.length() > max) {
            return value.substring(0, max);
        }
        return value;
    }

    private static String abbreviate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max) + "...";
    }

    private static String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private static String nowText() {
        return LocalDateTime.now().format(TIME_FORMATTER);
    }

    private static String formatMinute(long millis) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault()).format(MINUTE_FORMATTER);
    }

    /**
     * 把钉钉返回的时间（ISO 字符串 / 毫秒时间戳）统一存成 yyyy-MM-dd HH:mm:ss，便于按天过滤与排序。
     */
    private static String storedTime(Object value) {
        String text = str(value);
        if (text == null || text.isBlank()) {
            return text;
        }
        Long millis = parseTimeMillis(text);
        if (millis == null) {
            return text;
        }
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault())
                .format(TIME_FORMATTER);
    }

    private static Long parseTimeMillis(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String text = value.trim();
        if (text.matches("\\d{10,16}")) {
            try {
                long number = Long.parseLong(text);
                return number < 100_000_000_000L ? number * 1000L : number;
            } catch (Exception ignored) {
                return null;
            }
        }
        try {
            return Instant.parse(text).toEpochMilli();
        } catch (Exception ignored) {
            // 继续尝试其它格式
        }
        try {
            return OffsetDateTime.parse(text).toInstant().toEpochMilli();
        } catch (Exception ignored) {
            // 继续尝试其它格式
        }
        try {
            return LocalDateTime.parse(text, DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                    .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        } catch (Exception ignored) {
            // 继续尝试其它格式
        }
        try {
            return java.sql.Timestamp.valueOf(text).getTime();
        } catch (Exception ignored) {
            // 继续尝试其它格式
        }
        return null;
    }

    private static String firstNonBlank(String... values) {
        if (values == null) {
            return null;
        }
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }

    private static long longVal(Object value, long fallback) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value == null) {
            return fallback;
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static int intVal(Object value, int fallback) {
        return (int) longVal(value, fallback);
    }

    private static double doubleVal(Object value, double fallback) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value == null) {
            return fallback;
        }
        try {
            return Double.parseDouble(String.valueOf(value).trim());
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }

    /* ============================ 内存状态 ============================ */

    private static final class PreviewData {
        private final List<Map<String, Object>> rows = new ArrayList<>();
        private int formTotal;
        private int opTotal;
        private int taskTotal;
        private int templateCount;
    }

    private static final class RunStatus {
        private boolean running;
        private String mode = "";
        private String startedAt = "";
        private String finishedAt = "";
        private String error = "";
        private int total;
        private int success;
        private int failed;
        private final List<String> logs = new ArrayList<>();

        synchronized void start(String mode) {
            this.running = true;
            this.mode = mode;
            this.startedAt = nowText();
            this.finishedAt = "";
            this.error = "";
            this.total = 0;
            this.success = 0;
            this.failed = 0;
            this.logs.clear();
            log("任务开始，模式：" + mode);
        }

        synchronized boolean startIfIdle(String mode) {
            if (running) {
                return false;
            }
            start(mode);
            return true;
        }

        synchronized void log(String line) {
            logs.add("[" + nowText() + "] " + line);
            if (logs.size() > 1000) {
                logs.subList(0, logs.size() - 500).clear();
            }
        }

        synchronized void addTotal() {
            total++;
        }

        synchronized void addSuccess() {
            success++;
        }

        synchronized void addFailed() {
            failed++;
        }

        synchronized void fail(String message) {
            error = message == null || message.isBlank() ? "未知错误" : message;
            log("任务失败：" + error);
            running = false;
            finishedAt = nowText();
        }

        synchronized void finish() {
            log("任务结束：总计 " + total + "，成功 " + success + "，失败 " + failed);
            running = false;
            finishedAt = nowText();
        }

        synchronized Map<String, Object> snapshot() {
            Map<String, Object> state = new LinkedHashMap<>();
            state.put("running", running);
            state.put("mode", mode);
            state.put("startedAt", startedAt);
            state.put("finishedAt", finishedAt);
            state.put("total", total);
            state.put("success", success);
            state.put("failed", failed);
            state.put("error", error);
            int from = Math.max(0, logs.size() - 200);
            List<String> tail = new ArrayList<>(logs.subList(from, logs.size()));
            state.put("logs", tail);
            state.put("log", String.join("\n", tail));
            return state;
        }
    }
}
