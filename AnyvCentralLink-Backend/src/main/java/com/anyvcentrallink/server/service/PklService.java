package com.anyvcentrallink.server.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * pkl 数据桥接：Java 侧不直接解析 pandas pickle，统一调用 python 脚本读写，
 * 保证与企业数据 / 数据源数据 / MCP 工具使用的 pkl 完全一致。
 */
@Slf4j
@Service
public class PklService {

    private final ObjectMapper objectMapper;
    private final Path root;
    private final Path scriptDir;
    private final String python;

    /** 读快照缓存：pkl 每次读取都要拉起 python 进程，百人并发下必须命中内存。 */
    private final Map<String, CachedPkl> cache = new ConcurrentHashMap<>();
    private final Map<String, Object> readLocks = new ConcurrentHashMap<>();

    private record CachedPkl(long modified, long size, PklData data) {
    }

    public PklService(ObjectMapper objectMapper,
                      @Value("${anyvcentrallink.pkl.root}") String root,
                      @Value("${anyvcentrallink.pkl.script-dir}") String scriptDir,
                      @Value("${anyvcentrallink.pkl.python:python}") String python) {
        this.objectMapper = objectMapper;
        this.root = Paths.get(root).toAbsolutePath().normalize();
        this.scriptDir = Paths.get(scriptDir).toAbsolutePath().normalize();
        this.python = python;
        prepare();
    }

    private void prepare() {
        try {
            Files.createDirectories(root);
            Files.createDirectories(scriptDir);
            Path target = scriptDir.resolve("pkl_bridge.py");
            ClassPathResource resource = new ClassPathResource("scripts/pkl_bridge.py");
            if (!Files.exists(target) || resource.lastModified() > target.toFile().lastModified()) {
                try (var in = resource.getInputStream()) {
                    Files.copy(in, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            }
        } catch (IOException e) {
            log.warn("初始化 pkl 目录失败: {}", e.getMessage());
        }
    }

    public Path getRoot() {
        return root;
    }

    /** 库名.表名.pkl 的绝对路径：优先返回已存在的文件（可能在任意层级文件夹下），否则回退到库根目录。 */
    public Path resolve(String database, String table) {
        String db = safeName(database, "default");
        String tb = safeName(table, "table");
        Path dir = root.resolve(db).normalize();
        if (!dir.startsWith(root)) {
            throw new IllegalArgumentException("非法的数据库名: " + database);
        }
        Path fallback = dir.resolve(db + "." + tb + ".pkl");
        if (Files.exists(fallback)) {
            return fallback;
        }
        Path found = findInDatabase(db, db + "." + tb + ".pkl");
        return found == null ? fallback : found;
    }

    /** 按数据中心目录层级落盘：{root}/{库名}/{各级文件夹}/{库名}.{表名}.pkl。 */
    public Path resolveForFolder(String database, String table, String folder) {
        String db = safeName(database, "default");
        String tb = safeName(table, "table");
        Path dir = root.resolve(db).normalize();
        String relative = folderRelative(database, folder);
        if (!relative.isEmpty()) {
            dir = dir.resolve(relative).normalize();
        }
        if (!dir.startsWith(root)) {
            throw new IllegalArgumentException("非法的文件夹: " + folder);
        }
        return dir.resolve(db + "." + tb + ".pkl");
    }

    /** 相对 pkl 根目录的路径，用于写入 pklPath 字段。 */
    public String relative(Path path) {
        return root.relativize(path).toString().replace('\\', '/');
    }

    /** 文件夹路径去掉「库名前缀」，与磁盘层级对齐（根目录返回空）。 */
    private String folderRelative(String database, String folder) {
        if (folder == null || folder.isBlank()) {
            return "";
        }
        String db = database == null ? "" : database.trim();
        String value = folder.trim().replace('\\', '/').replaceAll("^/+", "").replaceAll("/+$", "");
        if (!db.isEmpty() && value.equalsIgnoreCase(db)) {
            return "";
        }
        if (!db.isEmpty() && value.toLowerCase().startsWith(db.toLowerCase() + "/")) {
            value = value.substring(db.length() + 1);
        }
        StringBuilder safe = new StringBuilder();
        for (String part : value.split("/")) {
            if (part.isBlank() || ".".equals(part) || "..".equals(part)) {
                continue;
            }
            if (safe.length() > 0) {
                safe.append('/');
            }
            safe.append(part.replaceAll("[\\\\:*?\"<>|]", "_"));
        }
        return safe.toString();
    }

    private Path findInDatabase(String db, String fileName) {
        Path dir = root.resolve(db).normalize();
        if (!dir.startsWith(root) || !Files.isDirectory(dir)) {
            return null;
        }
        try (var stream = Files.walk(dir, 8)) {
            return stream.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().equalsIgnoreCase(fileName))
                    .findFirst()
                    .orElse(null);
        } catch (Exception e) {
            return null;
        }
    }

    public Path resolveRelative(String relative) {
        Path path = root.resolve(relative).normalize();
        if (!path.startsWith(root)) {
            throw new IllegalArgumentException("非法的 pkl 路径: " + relative);
        }
        return path;
    }

    /** 列出某个库目录下的表名（来自 pkl 文件名）。 */
    public List<String> listTables(String database) {
        List<String> tables = new ArrayList<>();
        Path dir = root.resolve(safeName(database, "default")).normalize();
        if (!dir.startsWith(root) || !Files.isDirectory(dir)) {
            return tables;
        }
        String prefix = dir.getFileName().toString() + ".";
        try (var stream = Files.list(dir)) {
            stream.filter(Files::isRegularFile)
                    .map(p -> p.getFileName().toString())
                    .filter(name -> name.toLowerCase().endsWith(".pkl"))
                    .forEach(name -> {
                        String table = name.substring(0, name.length() - 4);
                        if (table.startsWith(prefix)) {
                            table = table.substring(prefix.length());
                        }
                        tables.add(table);
                    });
        } catch (IOException e) {
            log.warn("读取 pkl 目录失败 {}: {}", dir, e.getMessage());
        }
        tables.sort(String::compareTo);
        return tables;
    }

    public List<String> listDatabases() {
        List<String> databases = new ArrayList<>();
        if (!Files.isDirectory(root)) {
            return databases;
        }
        try (var stream = Files.list(root)) {
            stream.filter(Files::isDirectory)
                    .map(p -> p.getFileName().toString())
                    .sorted()
                    .forEach(databases::add);
        } catch (IOException e) {
            log.warn("读取 pkl 根目录失败 {}: {}", root, e.getMessage());
        }
        return databases;
    }

    public PklData read(String database, String table, int limit) {
        return read(resolve(database, table), limit);
    }

    public PklData read(Path path, int limit) {
        Path absolute = path.toAbsolutePath().normalize();
        if (!Files.exists(absolute)) {
            return PklData.empty();
        }
        String key = absolute + "|" + limit;
        Object lock = readLocks.computeIfAbsent(absolute.toString(), item -> new Object());
        synchronized (lock) {
            try {
                long modified = Files.getLastModifiedTime(absolute).toMillis();
                long size = Files.size(absolute);
                CachedPkl cached = cache.get(key);
                if (cached != null && cached.modified() == modified && cached.size() == size) {
                    return cached.data();
                }
                Map<String, Object> result = run("read", absolute.toString(), String.valueOf(Math.max(limit, 0)));
                PklData data = result == null ? PklData.empty() : toData(result);
                cache.put(key, new CachedPkl(modified, size, data));
                if (cache.size() > 64) {
                    cache.clear();
                    cache.put(key, new CachedPkl(modified, size, data));
                }
                return data;
            } catch (IOException e) {
                log.warn("读取 pkl 快照失败 {}: {}", absolute, e.getMessage());
                return PklData.empty();
            }
        }
    }

    /** 本服务写入 pkl 后清掉对应缓存，下次读取按新文件重新加载。 */
    private void invalidate(Path path) {
        String prefix = path.toAbsolutePath().normalize() + "|";
        cache.keySet().removeIf(key -> key.startsWith(prefix));
    }

    public PklData meta(Path path) {
        Map<String, Object> result = run("meta", path.toString());
        return result == null ? PklData.empty() : toData(result);
    }

    public long write(String database, String table, List<String> columns, List<Map<String, Object>> rows) {
        return write(resolve(database, table), columns, rows);
    }

    public long write(Path path, List<String> columns, List<Map<String, Object>> rows) {
        Path json = null;
        try {
            Files.createDirectories(path.getParent());
            json = Files.createTempFile("pkl-write-", ".json");
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("columns", columns);
            payload.put("rows", rows);
            objectMapper.writeValue(json.toFile(), payload);
            Map<String, Object> result = run("write", path.toString(), json.toString());
            invalidate(path);
            return result == null ? 0 : toLong(result.get("rows"));
        } catch (IOException e) {
            throw new IllegalStateException("写入 pkl 失败: " + e.getMessage(), e);
        } finally {
            if (json != null) {
                try {
                    Files.deleteIfExists(json);
                } catch (IOException ignored) {
                    // 临时文件清理失败不影响主流程
                }
            }
        }
    }

    public long append(Path path, List<String> columns, List<Map<String, Object>> rows, String primaryKey) {
        Path json = null;
        try {
            Files.createDirectories(path.getParent());
            json = Files.createTempFile("pkl-append-", ".json");
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("columns", columns);
            payload.put("rows", rows);
            objectMapper.writeValue(json.toFile(), payload);
            Map<String, Object> result = run("append", path.toString(), json.toString(),
                    primaryKey == null ? "" : primaryKey);
            invalidate(path);
            return result == null ? 0 : toLong(result.get("rows"));
        } catch (IOException e) {
            throw new IllegalStateException("追加 pkl 失败: " + e.getMessage(), e);
        } finally {
            if (json != null) {
                try {
                    Files.deleteIfExists(json);
                } catch (IOException ignored) {
                    // ignore
                }
            }
        }
    }

    public long remove(Path path, List<String> columns, List<Map<String, Object>> rows, String primaryKey) {
        Path json = null;
        try {
            Files.createDirectories(path.getParent());
            json = Files.createTempFile("pkl-remove-", ".json");
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("columns", columns);
            payload.put("rows", rows);
            objectMapper.writeValue(json.toFile(), payload);
            Map<String, Object> result = run("remove", path.toString(), json.toString(),
                    primaryKey == null ? "" : primaryKey);
            invalidate(path);
            return result == null ? 0 : toLong(result.get("rows"));
        } catch (IOException e) {
            throw new IllegalStateException("删除 pkl 行失败: " + e.getMessage(), e);
        } finally {
            if (json != null) {
                try {
                    Files.deleteIfExists(json);
                } catch (IOException ignored) {
                    // ignore
                }
            }
        }
    }

    @SuppressWarnings("unchecked")
    private PklData toData(Map<String, Object> result) {        if (result.containsKey("error")) {
            throw new IllegalStateException(String.valueOf(result.get("error")));
        }
        List<PklColumn> columns = new ArrayList<>();
        Object cols = result.get("columns");
        if (cols instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> map) {
                    columns.add(new PklColumn(
                            String.valueOf(map.get("name")),
                            map.get("type") == null ? "object" : String.valueOf(map.get("type"))));
                }
            }
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        Object rowObj = result.get("rows");
        if (rowObj instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> map) {
                    rows.add((Map<String, Object>) map);
                }
            }
        }
        return new PklData(columns, rows, toLong(result.get("total")),
                Boolean.TRUE.equals(result.get("missing")));
    }

    private long toLong(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return value == null ? 0 : Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> run(String... args) {
        Path script = scriptDir.resolve("pkl_bridge.py");
        if (!Files.exists(script)) {
            throw new IllegalStateException("pkl 桥接脚本不存在: " + script);
        }
        List<String> command = new ArrayList<>();
        command.add(python);
        command.add(script.toString());
        command.addAll(List.of(args));
        try {
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.redirectErrorStream(false);
            pb.environment().put("PYTHONIOENCODING", "utf-8");
            Process process = pb.start();
            String stdout;
            String stderr;
            try (var out = process.getInputStream(); var err = process.getErrorStream()) {
                stdout = new String(out.readAllBytes(), StandardCharsets.UTF_8);
                stderr = new String(err.readAllBytes(), StandardCharsets.UTF_8);
            }
            if (!process.waitFor(60, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IllegalStateException("pkl 脚本执行超时");
            }
            if (process.exitValue() != 0) {
                log.warn("pkl 脚本执行失败 {}: {}", command, stderr);
                Map<String, Object> error = new LinkedHashMap<>();
                error.put("error", stderr.isBlank() ? "pkl 脚本执行失败" : stderr.trim());
                return error;
            }
            if (stdout.isBlank()) {
                return null;
            }
            return objectMapper.readValue(stdout, Map.class);
        } catch (IOException | InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("调用 pkl 脚本失败: " + e.getMessage(), e);
        }
    }

    private String safeName(String value, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        return value.trim().replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    public record PklColumn(String name, String type) {
    }

    public record PklData(List<PklColumn> columns, List<Map<String, Object>> rows, long total, boolean missing) {
        public static PklData empty() {
            return new PklData(List.of(), List.of(), 0, true);
        }

        public List<String> columnNames() {
            List<String> names = new ArrayList<>();
            for (PklColumn column : columns) {
                names.add(column.name());
            }
            return names;
        }
    }

    /** 测试/调试用：返回脚本目录。 */
    public File getScriptDir() {
        return scriptDir.toFile();
    }
}
