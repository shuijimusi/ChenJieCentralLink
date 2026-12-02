package com.anyvcentrallink.server.service.connect;

import com.anyvcentrallink.server.common.TimeUtil;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;

import java.io.OutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * 中控连接运行时（spec40）：连接器执行、技能编排、连接流节点图、作业 Cron 调度、消息触发与机器人推送。
 * <p>所有执行均为真实调用，失败返回可读错误并写对应日志表。</p>
 */
@Service
@RequiredArgsConstructor
public class ConnectRuntimeService {

    private final ConnectStore store;
    private final ObjectMapper objectMapper;
    private final Map<Long, LocalDateTime> jobLastRun = new ConcurrentHashMap<>();

    @Value("${anyvcentrallink.pkl.python:python}")
    private String python;

    /* ------------------------------ 连接器执行 ------------------------------ */

    public Map<String, Object> executeBridge(long bridgeId, Map<String, Object> input) {
        Map<String, Object> bridge = store.get("bridges", bridgeId);
        String type = str(bridge.get("type"));
        Map<String, Object> config = store.findFirst("bridge-configs", Map.of("bridge_id", bridgeId));
        Map<String, Object> cfg = parseObject(config == null ? null : config.get("config_json"));
        Map<String, Object> safeInput = input == null ? new LinkedHashMap<>() : input;
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("type", type);
        switch (type == null ? "" : type.toLowerCase()) {
            case "api" -> result.putAll(executeApi(cfg, safeInput));
            case "sql" -> result.putAll(executeSql(cfg, safeInput));
            case "mcp" -> result.putAll(executeMcp(cfg, safeInput));
            case "script" -> result.putAll(executeScript(cfg, safeInput));
            case "stream" -> {
                long streamId = num(cfg.get("streamId"), 0);
                if (streamId <= 0) {
                    throw new IllegalStateException("连接器未绑定连接流");
                }
                result.putAll(executeStream(streamId, safeInput));
            }
            default -> throw new IllegalStateException("暂不支持执行的连接器类型: " + type);
        }
        result.putIfAbsent("ok", true);
        return result;
    }

    private Map<String, Object> executeApi(Map<String, Object> cfg, Map<String, Object> input) {
        try {
            String url = str(cfg.get("url"));
            if (url == null || url.isBlank()) {
                throw new IllegalArgumentException("接口地址为空");
            }
            String method = str(cfg.get("method"));
            if (method == null || method.isBlank()) {
                method = "GET";
            }
            Map<String, Object> query = new LinkedHashMap<>(castMap(cfg.get("query")));
            Object inputQuery = input.get("query");
            if (inputQuery instanceof Map<?, ?> map) {
                query.putAll(castMap(map));
            } else if ("GET".equalsIgnoreCase(method)) {
                input.forEach((key, value) -> {
                    if (value == null || value instanceof Map<?, ?> || value instanceof List<?>) {
                        return;
                    }
                    query.putIfAbsent(key, value);
                });
            }
            if (!query.isEmpty()) {
                StringBuilder sb = new StringBuilder(url);
                sb.append(url.contains("?") ? "&" : "?");
                boolean first = true;
                for (Map.Entry<String, Object> entry : query.entrySet()) {
                    if (!first) {
                        sb.append('&');
                    }
                    first = false;
                    sb.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8))
                            .append('=')
                            .append(URLEncoder.encode(str(entry.getValue()), StandardCharsets.UTF_8));
                }
                url = sb.toString();
            }
            Map<String, Object> headers = castMap(cfg.get("headers"));
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20));
            headers.forEach((key, value) -> {
                if (value != null) {
                    builder.header(key, str(value));
                }
            });
            final String httpMethod = method.toUpperCase();
            String bodyText;
            if (input.containsKey("body")) {
                bodyText = toJson(input.get("body"));
            } else if (input.isEmpty()) {
                bodyText = cfg.get("body") instanceof String text ? text : toJson(cfg.get("body"));
            } else {
                bodyText = toJson(input);
            }
            if ("GET".equals(httpMethod) || bodyText == null || bodyText.isBlank()) {
                builder.method(httpMethod, HttpRequest.BodyPublishers.noBody());
            } else {
                if (!headers.containsKey("Content-Type")) {
                    builder.header("Content-Type", "application/json");
                }
                builder.method(httpMethod, HttpRequest.BodyPublishers.ofString(bodyText));
            }
            HttpResponse<String> response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("status", response.statusCode());
            out.put("body", parseLoose(response.body()));
            out.put("ok", response.statusCode() >= 200 && response.statusCode() < 300);
            return out;
        } catch (Exception error) {
            return failure(error);
        }
    }

    private Map<String, Object> executeSql(Map<String, Object> cfg, Map<String, Object> input) {
        try {
            long connectionId = num(cfg.get("connectionId"), 0);
            if (connectionId <= 0) {
                throw new IllegalArgumentException("未选择数据连接");
            }
            String sqlText = str(cfg.get("sqlText"));
            if (sqlText == null || sqlText.isBlank()) {
                throw new IllegalArgumentException("SQL 语句为空");
            }
            Map<String, Object> vars = new LinkedHashMap<>(input);
            String sql = substitute(sqlText, vars);
            Map<String, Object> connection = store.get("connections", connectionId);
            DriverManager.setLoginTimeout(10);
            try (Connection conn = openConnection(connection);
                 PreparedStatement statement = conn.prepareStatement(sql)) {
                statement.setMaxRows(200);
                try (ResultSet rs = statement.executeQuery()) {
                    ResultSetMetaData meta = rs.getMetaData();
                    int count = meta.getColumnCount();
                    List<Map<String, Object>> rows = new ArrayList<>();
                    while (rs.next()) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        for (int i = 1; i <= count; i++) {
                            row.put(meta.getColumnLabel(i), rs.getObject(i));
                        }
                        rows.add(row);
                    }
                    Map<String, Object> out = new LinkedHashMap<>();
                    out.put("columns", count);
                    out.put("rows", rows);
                    out.put("total", rows.size());
                    out.put("ok", true);
                    return out;
                }
            }
        } catch (Exception error) {
            return failure(error);
        }
    }

    private Map<String, Object> executeMcp(Map<String, Object> cfg, Map<String, Object> input) {
        try {
            String endpoint = str(cfg.get("endpointUrl"));
            if (endpoint == null || endpoint.isBlank()) {
                throw new IllegalArgumentException("MCP 端点地址为空");
            }
            Map<String, Object> query = castMap(cfg.get("queryParams"));
            if (!query.isEmpty()) {
                StringBuilder sb = new StringBuilder(endpoint);
                sb.append(endpoint.contains("?") ? "&" : "?");
                boolean first = true;
                for (Map.Entry<String, Object> entry : query.entrySet()) {
                    if (!first) {
                        sb.append('&');
                    }
                    first = false;
                    sb.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8))
                            .append('=')
                            .append(URLEncoder.encode(str(entry.getValue()), StandardCharsets.UTF_8));
                }
                endpoint = sb.toString();
            }
            String tool = str(cfg.get("defaultTool"));
            if (tool == null || tool.isBlank()) {
                tool = str(input.remove("tool"));
            }
            if (tool == null || tool.isBlank()) {
                throw new IllegalArgumentException("未配置默认工具名");
            }
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("jsonrpc", "2.0");
            payload.put("id", 1);
            payload.put("method", "tools/call");
            payload.put("params", Map.of("name", tool, "arguments", input));
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(30))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json, text/event-stream")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)));
            castMap(cfg.get("staticHeaders")).forEach((key, value) -> {
                if (value != null) {
                    builder.header(key, str(value));
                }
            });
            HttpResponse<String> response = HttpClient.newHttpClient()
                    .send(builder.build(), HttpResponse.BodyHandlers.ofString());
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("status", response.statusCode());
            out.put("body", parseLoose(response.body()));
            out.put("ok", response.statusCode() >= 200 && response.statusCode() < 300);
            return out;
        } catch (Exception error) {
            return failure(error);
        }
    }

    private Map<String, Object> executeScript(Map<String, Object> cfg, Map<String, Object> input) {
        String engine = str(cfg.get("scriptEngine"));
        if (engine != null && engine.equalsIgnoreCase("js")) {
            return failure(new IllegalStateException("JS 脚本引擎暂未接入，请改用 Python 引擎"));
        }
        String script = str(cfg.get("script"));
        if (script == null || script.isBlank()) {
            return failure(new IllegalStateException("脚本内容为空"));
        }
        try {
            return runPython(script, buildScriptContext(input));
        } catch (Exception error) {
            return failure(error);
        }
    }

    private Map<String, Object> buildScriptContext(Map<String, Object> input) {
        Map<String, Object> ctx = new LinkedHashMap<>();
        ctx.put("header", input);
        ctx.put("body", input);
        ctx.put("params", input);
        ctx.put("global", globalProperties());
        return ctx;
    }

    private Map<String, Object> globalProperties() {
        Map<String, Object> props = new LinkedHashMap<>();
        try {
            store.list("properties", 1, 500, null, Map.of()).list().forEach(row -> {
                Object key = row.get("prop_key");
                if (key != null) {
                    props.put(String.valueOf(key), row.get("value"));
                }
            });
        } catch (Exception ignored) {
            // 参数缺失不影响脚本执行
        }
        return props;
    }

    private Map<String, Object> runPython(String script, Map<String, Object> context) throws Exception {
        String harness = """
                import json, sys
                raw = sys.stdin.read()
                ctx = json.loads(raw) if raw and raw.strip() else {}
                header = ctx.get("header") or {}
                body = ctx.get("body") or {}
                params = ctx.get("params") or {}
                global_ = ctx.get("global") or {}
                global_vars = global_
                _logs = []
                def log(*args):
                    _logs.append(" ".join(str(a) for a in args))
                result = None
                """ + "\n" + script + "\n" + """
                if result is None:
                    result = {}
                print(json.dumps({"result": result, "logs": _logs}, ensure_ascii=False, default=str))
                """;
        Path scriptFile = Files.createTempFile("connect_script_", ".py");
        Path outFile = Files.createTempFile("connect_out_", ".txt");
        Path errFile = Files.createTempFile("connect_err_", ".txt");
        try {
            Files.writeString(scriptFile, harness, StandardCharsets.UTF_8);
            ProcessBuilder builder = new ProcessBuilder(python, scriptFile.toString());
            builder.redirectOutput(outFile.toFile());
            builder.redirectError(errFile.toFile());
            Process process = builder.start();
            try (OutputStream stdin = process.getOutputStream()) {
                stdin.write(objectMapper.writeValueAsBytes(context));
            }
            if (!process.waitFor(30, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IllegalStateException("脚本执行超时（30 秒）");
            }
            String stdout = Files.readString(outFile, StandardCharsets.UTF_8);
            String stderr = Files.readString(errFile, StandardCharsets.UTF_8);
            if (process.exitValue() != 0) {
                throw new IllegalStateException("脚本执行失败: " + truncate(stderr));
            }
            String lastJson = lastJsonLine(stdout);
            Map<String, Object> parsed = parseObject(lastJson);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("ok", true);
            out.put("result", parsed.get("result"));
            out.put("logs", parsed.getOrDefault("logs", List.of()));
            out.put("stdout", truncate(stdout));
            return out;
        } finally {
            Files.deleteIfExists(scriptFile);
            Files.deleteIfExists(outFile);
            Files.deleteIfExists(errFile);
        }
    }

    private Connection openConnection(Map<String, Object> connection) throws Exception {
        String dbType = str(connection.get("db_type"));
        String host = str(connection.get("host"));
        String database = str(connection.get("database"));
        String port = str(connection.get("port"));
        String url;
        if (dbType != null && dbType.toLowerCase().contains("mysql")) {
            url = "jdbc:mysql://" + host + ":" + (port == null || port.isBlank() ? "3306" : port) + "/" + database
                    + "?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true";
        } else {
            String instance = str(connection.get("instance"));
            url = "jdbc:sqlserver://" + host + ":" + (port == null || port.isBlank() ? "1433" : port)
                    + ";databaseName=" + database + ";encrypt=true;trustServerCertificate=true"
                    + (instance == null || instance.isBlank() ? "" : ";instanceName=" + instance);
        }
        return DriverManager.getConnection(url, str(connection.get("username")), str(connection.get("password")));
    }

    /* ------------------------------ 连接流运行时 ------------------------------ */

    public Map<String, Object> executeStream(long streamId, Map<String, Object> input) {
        Map<String, Object> stream = store.get("streams", streamId);
        long started = System.currentTimeMillis();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("streamId", streamId);
        out.put("streamName", stream.get("name"));
        try {
            Map<String, Object> chart = parseObject(stream.get("chart_data"));
            List<Object> nodes = castList(chart.get("nodes"));
            List<Object> edges = castList(chart.get("edges"));
            if (nodes.isEmpty()) {
                throw new IllegalStateException("连接流没有节点，请先在画布配置中定义 nodes");
            }
            Map<String, Map<String, Object>> nodeMap = new LinkedHashMap<>();
            Map<String, List<String>> next = new HashMap<>();
            Map<String, Integer> indegree = new HashMap<>();
            for (Object item : nodes) {
                Map<String, Object> node = castMap(item);
                String id = str(node.get("id"));
                nodeMap.put(id, node);
                indegree.putIfAbsent(id, 0);
                next.putIfAbsent(id, new ArrayList<>());
            }
            for (Object item : edges) {
                Map<String, Object> edge = castMap(item);
                String source = str(edge.get("source"));
                String target = str(edge.get("target"));
                if (source != null && target != null && nodeMap.containsKey(source) && nodeMap.containsKey(target)) {
                    next.get(source).add(target);
                    indegree.merge(target, 1, Integer::sum);
                }
            }
            List<String> queue = new ArrayList<>();
            indegree.forEach((id, degree) -> {
                if (degree == 0) {
                    queue.add(id);
                }
            });
            List<String> order = new ArrayList<>();
            while (!queue.isEmpty()) {
                String id = queue.remove(0);
                order.add(id);
                for (String target : next.getOrDefault(id, List.of())) {
                    indegree.merge(target, -1, Integer::sum);
                    if (indegree.get(target) == 0) {
                        queue.add(target);
                    }
                }
            }
            if (order.size() != nodeMap.size()) {
                throw new IllegalStateException("连接流节点存在环，请检查连线");
            }
            Map<String, Object> vars = new LinkedHashMap<>(input == null ? Map.of() : input);
            List<Map<String, Object>> steps = new ArrayList<>();
            List<String> warnings = new ArrayList<>();
            boolean ok = true;
            Map<String, Object> output = vars;
            for (String id : order) {
                Map<String, Object> node = nodeMap.get(id);
                Map<String, Object> data = castMap(node.get("data"));
                String shape = firstNonBlank(str(node.get("shape")), str(node.get("nodeType")), str(node.get("type")));
                String label = firstNonBlank(str(node.get("label")), str(data.get("label")), id);
                Map<String, Object> step = new LinkedHashMap<>();
                step.put("id", id);
                step.put("label", label);
                step.put("shape", shape);
                try {
                    switch (shape == null ? "" : shape) {
                        case "start-node" -> {
                            Object defaults = data.get("inputs");
                            if (defaults instanceof Map<?, ?> map) {
                                castMap(map).forEach(vars::putIfAbsent);
                            }
                            step.put("output", new LinkedHashMap<>(vars));
                        }
                        case "gp-node" -> {
                            String key = str(data.get("key"));
                            if (key != null && !key.isBlank()) {
                                vars.put(key, data.get("value"));
                            }
                            step.put("output", Map.of("key", key == null ? "" : key));
                        }
                        case "bridge-node" -> {
                            long bridgeId = num(data.get("bridgeId"), num(data.get("sourceId"), 0));
                            if (bridgeId <= 0) {
                                throw new IllegalStateException("bridge-node 未配置 bridgeId");
                            }
                            Map<String, Object> bridgeOut = executeBridge(bridgeId, vars);
                            mergeVars(vars, payloadOf(bridgeOut));
                            mergeVars(vars, bridgeOut.get("body"));
                            step.put("ok", Boolean.TRUE.equals(bridgeOut.get("ok")));
                            step.put("output", payloadOf(bridgeOut));
                            if (!Boolean.TRUE.equals(bridgeOut.get("ok"))) {
                                ok = false;
                            }
                        }
                        case "script-node" -> {
                            Map<String, Object> cfg = new LinkedHashMap<>();
                            cfg.put("scriptEngine", data.get("scriptEngine"));
                            cfg.put("script", firstNonBlank(str(data.get("script")), str(data.get("code"))));
                            Map<String, Object> scriptOut = executeScript(cfg, vars);
                            step.put("ok", Boolean.TRUE.equals(scriptOut.get("ok")));
                            step.put("output", scriptOut.get("result"));
                            mergeVars(vars, scriptOut.get("result"));
                            if (!Boolean.TRUE.equals(scriptOut.get("ok"))) {
                                ok = false;
                            }
                        }
                        case "end-node" -> {
                            output = new LinkedHashMap<>(vars);
                            step.put("output", output);
                        }
                        case "branch-node", "while-node" ->
                                warnings.add("节点[" + label + "]为分支/循环节点，当前运行时按直通处理");
                        default -> {
                            if (shape != null && !shape.isBlank()) {
                                warnings.add("节点[" + label + "]类型未知: " + shape + "，按直通处理");
                            }
                            step.put("output", vars);
                        }
                    }
                } catch (Exception error) {
                    ok = false;
                    step.put("ok", false);
                    step.put("message", rootMessage(error));
                    warnings.add("节点[" + label + "]执行失败: " + rootMessage(error));
                }
                steps.add(step);
                if (!ok) {
                    break;
                }
            }
            out.put("ok", ok);
            out.put("steps", steps);
            out.put("output", output);
            out.put("warnings", warnings);
            writeStreamLog(streamId, str(stream.get("name")), ok,
                    "执行 " + steps.size() + " 个节点" + (warnings.isEmpty() ? "" : "；" + String.join("；", warnings)));
        } catch (Exception error) {
            out.put("ok", false);
            out.put("message", rootMessage(error));
            writeStreamLog(streamId, str(stream.get("name")), false, rootMessage(error));
        }
        out.put("elapsedMs", System.currentTimeMillis() - started);
        return out;
    }

    private void writeStreamLog(long streamId, String name, boolean ok, String message) {
        Map<String, Object> log = new LinkedHashMap<>();
        log.put("stream_id", streamId);
        log.put("stream_name", name);
        log.put("status", ok ? "1" : "0");
        log.put("message", truncate(message));
        try {
            store.create("stream-logs", log);
        } catch (Exception ignored) {
            // 日志失败不影响主流程
        }
    }

    /* ------------------------------ 作业执行 / 调度 ------------------------------ */

    public Map<String, Object> runJob(long jobId, String source) {
        Map<String, Object> job = store.get("jobs", jobId);
        String type = str(job.get("type"));
        Map<String, Object> log = new LinkedHashMap<>();
        log.put("job_id", jobId);
        log.put("job_name", job.get("name"));
        Map<String, Object> out = new LinkedHashMap<>();
        try {
            Map<String, Object> input = parseObject(job.get("input_params"));
            Map<String, Object> result;
            if ("FLOW".equalsIgnoreCase(type)) {
                long flowId = num(job.get("flow_id"), 0);
                if (flowId <= 0) {
                    throw new IllegalStateException("作业未绑定连接流");
                }
                result = executeStream(flowId, input);
            } else {
                Map<String, Object> cfg = new LinkedHashMap<>();
                cfg.put("url", job.get("http_url"));
                cfg.put("method", job.get("http_method"));
                cfg.put("headers", parseObject(job.get("http_headers")));
                cfg.put("body", job.get("input_params"));
                result = executeApi(cfg, input);
            }
            boolean ok = Boolean.TRUE.equals(result.get("ok"));
            log.put("status", ok ? "1" : "0");
            log.put("message", truncate("[" + type + "] " + toJson(result)));
            out.put("ok", ok);
            out.put("result", result);
        } catch (Exception error) {
            log.put("status", "0");
            log.put("message", rootMessage(error));
            out.put("ok", false);
            out.put("message", rootMessage(error));
        }
        store.create("job-logs", log);
        return out;
    }

    /** 定时调度入口：每 10 秒由 ConnectJobScheduler 调用。 */
    public int runDueJobs() {
        LocalDateTime now = LocalDateTime.now();
        int executed = 0;
        List<Map<String, Object>> jobs = store.list("jobs", 1, 500, null, Map.of("isOnline", "1")).list();
        for (Map<String, Object> job : jobs) {
            long jobId = num(job.get("id"), 0);
            String cron = str(job.get("cron_expr"));
            if (jobId <= 0 || cron == null || cron.isBlank()) {
                continue;
            }
            try {
                CronExpression expression = CronExpression.parse(cron);
                LocalDateTime last = jobLastRun.get(jobId);
                if (last == null) {
                    jobLastRun.put(jobId, now);
                    continue;
                }
                LocalDateTime next = expression.next(last);
                if (next != null && !next.isAfter(now)) {
                    runJob(jobId, "cron");
                    jobLastRun.put(jobId, now);
                    executed++;
                }
            } catch (IllegalArgumentException ignored) {
                // 非法 cron 跳过，避免调度线程被中断
            }
        }
        return executed;
    }

    /* ------------------------------ 消息触发 / 机器人推送 ------------------------------ */

    public Map<String, Object> dispatch(String message, Map<String, Object> extra) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("message", message);
        List<Map<String, Object>> triggers = store.list("triggers", 1, 500, null, Map.of("status", "1")).list();
        Map<String, Object> base = extra == null ? new LinkedHashMap<>() : new LinkedHashMap<>(extra);
        base.putIfAbsent("content", message);
        for (Map<String, Object> trigger : triggers) {
            List<String> keywords = parseKeywords(trigger.get("keywords"));
            String matchType = str(trigger.get("match_type"));
            boolean hit;
            Map<String, Object> input = new LinkedHashMap<>(base);
            if ("regex".equalsIgnoreCase(matchType)) {
                hit = false;
                for (String pattern : keywords) {
                    try {
                        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile(pattern).matcher(message == null ? "" : message);
                        if (matcher.find()) {
                            hit = true;
                            for (int i = 1; i <= matcher.groupCount(); i++) {
                                input.put("group" + i, matcher.group(i));
                            }
                            break;
                        }
                    } catch (Exception ignored) {
                        // 非法正则跳过该条
                    }
                }
            } else {
                hit = keywords.isEmpty() || keywords.stream().anyMatch(k -> message != null && message.contains(k));
            }
            if (!hit) {
                continue;
            }
            Map<String, Object> log = new LinkedHashMap<>();
            log.put("trigger_id", trigger.get("id"));
            Map<String, Object> result = new LinkedHashMap<>();
            try {
                long streamId = num(trigger.get("stream_id"), 0);
                long bridgeId = num(trigger.get("target_bridge_id"), 0);
                if (streamId > 0) {
                    result = executeStream(streamId, input);
                } else if (bridgeId > 0) {
                    result = executeBridge(bridgeId, input);
                } else {
                    throw new IllegalStateException("触发器未绑定连接流或连接器");
                }
                boolean ok = Boolean.TRUE.equals(result.get("ok"));
                log.put("status", ok ? "1" : "0");
                log.put("message", truncate("命中触发器[" + trigger.get("name") + "] " + toJson(result)));
                long botId = num(trigger.get("bot_id"), 0);
                if (botId > 0) {
                    pushBot(botId, "消息触发：" + trigger.get("name"), "触发命中，执行结果：" + truncate(toJson(result)));
                }
                out.put("ok", ok);
                out.put("trigger", trigger.get("name"));
                out.put("result", result);
            } catch (Exception error) {
                log.put("status", "0");
                log.put("message", rootMessage(error));
                out.put("ok", false);
                out.put("message", rootMessage(error));
            }
            store.create("trigger-logs", log);
            return out;
        }
        out.put("ok", false);
        out.put("message", "没有命中任何触发器");
        return out;
    }

    public Map<String, Object> pushBot(long botId, String title, String content) {
        Map<String, Object> bot = store.get("bots", botId);
        Map<String, Object> log = new LinkedHashMap<>();
        log.put("bot_id", botId);
        log.put("bot_name", bot.get("name"));
        log.put("title", title);
        log.put("content", content);
        Map<String, Object> out = new LinkedHashMap<>();
        try {
            String webhook = str(bot.get("webhook"));
            if (webhook == null || webhook.isBlank()) {
                throw new IllegalArgumentException("Webhook 地址为空");
            }
            Map<String, Object> payload = Map.of("msgtype", "text", "text", Map.of("content", content == null ? "" : content));
            HttpRequest request = HttpRequest.newBuilder(URI.create(webhook))
                    .timeout(Duration.ofSeconds(20))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                    .build();
            HttpResponse<String> response = HttpClient.newHttpClient()
                    .send(request, HttpResponse.BodyHandlers.ofString());
            log.put("status", "1");
            log.put("message", "HTTP " + response.statusCode() + " " + truncate(response.body()));
            out.put("ok", response.statusCode() >= 200 && response.statusCode() < 300);
            out.put("status", response.statusCode());
            out.put("body", truncate(response.body()));
        } catch (Exception error) {
            log.put("status", "0");
            log.put("message", rootMessage(error));
            out.put("ok", false);
            out.put("message", rootMessage(error));
        }
        store.create("push-logs", log);
        return out;
    }

    /* ------------------------------ 工具方法 ------------------------------ */

    private List<String> parseKeywords(Object value) {
        List<String> list = new ArrayList<>();
        if (value == null) {
            return list;
        }
        String text = String.valueOf(value).trim();
        if (text.startsWith("[")) {
            for (Object item : parseArray(text)) {
                if (item != null && !String.valueOf(item).isBlank()) {
                    list.add(String.valueOf(item).trim());
                }
            }
            return list;
        }
        for (String part : text.split("[,\\n，]")) {
            if (!part.isBlank()) {
                list.add(part.trim());
            }
        }
        return list;
    }

    private String substitute(String sql, Map<String, Object> vars) {
        String result = sql;
        for (Map.Entry<String, Object> entry : vars.entrySet()) {
            String placeholder = "${" + entry.getKey() + "}";
            if (result.contains(placeholder)) {
                result = result.replace(placeholder, sqlLiteral(entry.getValue()));
            }
        }
        return result;
    }

    private String sqlLiteral(Object value) {
        if (value == null) {
            return "NULL";
        }
        if (value instanceof Number) {
            return String.valueOf(value);
        }
        return "'" + String.valueOf(value).replace("'", "''") + "'";
    }

    @SuppressWarnings("unchecked")
    private void mergeVars(Map<String, Object> vars, Object value) {
        if (value instanceof Map<?, ?> map) {
            castMap(map).forEach(vars::put);
        }
    }

    /** 执行结果的有效载荷：有 result 用 result，否则去掉控制字段后的整张结果表。 */
    private Object payloadOf(Map<String, Object> output) {
        if (output == null) {
            return null;
        }
        if (output.containsKey("result")) {
            return output.get("result");
        }
        Map<String, Object> copy = new LinkedHashMap<>(output);
        copy.remove("ok");
        copy.remove("message");
        copy.remove("type");
        return copy;
    }

    private Map<String, Object> failure(Throwable error) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", false);
        out.put("message", rootMessage(error));
        return out;
    }

    public Map<String, Object> parseObject(Object text) {
        if (text == null) {
            return new LinkedHashMap<>();
        }
        if (text instanceof Map<?, ?> map) {
            return castMap(map);
        }
        String value = String.valueOf(text).trim();
        if (value.isEmpty()) {
            return new LinkedHashMap<>();
        }
        try {
            return objectMapper.readValue(value, new TypeReference<LinkedHashMap<String, Object>>() {
            });
        } catch (Exception ignored) {
            return new LinkedHashMap<>();
        }
    }

    private Object parseLoose(String text) {
        if (text == null) {
            return null;
        }
        String value = text.trim();
        if (value.isEmpty()) {
            return "";
        }
        try {
            return objectMapper.readValue(value, Object.class);
        } catch (Exception ignored) {
            return text;
        }
    }

    private List<Object> parseArray(Object value) {
        if (value == null) {
            return new ArrayList<>();
        }
        if (value instanceof List<?> list) {
            return new ArrayList<>(list);
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) {
            return new ArrayList<>();
        }
        try {
            Object parsed = objectMapper.readValue(text, Object.class);
            if (parsed instanceof List<?> list) {
                return new ArrayList<>(list);
            }
            if (parsed instanceof Map<?, ?> map) {
                List<Object> single = new ArrayList<>();
                single.add(map);
                return single;
            }
            return new ArrayList<>();
        } catch (Exception ignored) {
            return new ArrayList<>();
        }
    }

    @SuppressWarnings("unchecked")
    private List<Object> castList(Object value) {
        return value instanceof List<?> list ? new ArrayList<>(list) : new ArrayList<>();
    }

    private Map<String, Object> castMap(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>();
            map.forEach((key, item) -> result.put(String.valueOf(key), item));
            return result;
        }
        return new LinkedHashMap<>();
    }

    private String toJson(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof String text) {
            return text;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ignored) {
            return String.valueOf(value);
        }
    }

    private String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private long num(Object value, long fallback) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }

    private String lastJsonLine(String text) {
        if (text == null) {
            return "";
        }
        String[] lines = text.split("\\R");
        for (int i = lines.length - 1; i >= 0; i--) {
            String line = lines[i].trim();
            if (line.startsWith("{")) {
                return line;
            }
        }
        return "";
    }

    private String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() > 4000 ? value.substring(0, 4000) + "…" : value;
    }

    private String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        String message = current.getMessage();
        return message == null || message.isBlank() ? current.getClass().getSimpleName() : message;
    }
}
