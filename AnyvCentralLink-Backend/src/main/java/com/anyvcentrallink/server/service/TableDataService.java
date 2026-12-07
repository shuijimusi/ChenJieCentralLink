package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.entity.DataConnectionEntity;
import com.anyvcentrallink.server.entity.DataTableEntity;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 企业数据（SQL / EXCEL 数据表）的真实数据读取：
 * <ul>
 *   <li>SQL 数据表：按保存的 SQL 语句到来源数据库真实执行，最多返回 limit 行；</li>
 *   <li>EXCEL 数据表：上传文件时解析为列 + 行数据落到 data/excel，预览直接读文件；</li>
 * </ul>
 * 页面不再展示任何前端构造的假数据。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TableDataService {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern ROW = Pattern.compile("<row\\b[^>]*>(.*?)</row>", Pattern.DOTALL);
    private static final Pattern CELL = Pattern.compile("<c\\b([^>]*?)(/>|>(.*?)</c>)", Pattern.DOTALL);
    private static final Pattern SHARED_ITEM = Pattern.compile("<si\\b[^>]*>(.*?)</si>", Pattern.DOTALL);
    private static final Pattern TEXT_NODE = Pattern.compile("<t\\b[^>]*>(.*?)</t>", Pattern.DOTALL);
    private static final Pattern CELL_REF = Pattern.compile("r=\"([A-Z]+)\\d+\"");

    private final JdbcSupport jdbc;

    @Value("${anyvcentrallink.excel.dir:${user.dir}/data/excel}")
    private String excelDir;

    /* ------------------------------ 预览 ------------------------------ */

    public Map<String, Object> preview(DataTableEntity table, int limit) {
        int max = Math.min(Math.max(limit, 1), 500);
        String type = table.getDataType() == null ? "" : table.getDataType();
        if (table.getStoragePath() != null && !table.getStoragePath().isBlank()) {
            return readStored(table.getStoragePath(), max);
        }
        if (table.getSqlText() != null && !table.getSqlText().isBlank() && table.getConnectionId() != null) {
            return previewSql(table.getConnectionId(), table.getSqlText(), max);
        }
        Map<String, Object> empty = emptyResult();
        if ("数据库表".equals(type)) {
            empty.put("message", "数据库表统一在「数据源数据」中接入并同步，请到该页面查看数据");
        } else if ("EXCEL数据表".equals(type)) {
            empty.put("message", "该 EXCEL 数据表还没有上传文件，请在编辑页上传后保存");
        } else {
            empty.put("message", "该 SQL 数据表还没有执行过查询，请在编辑页执行 SQL 后保存");
        }
        return empty;
    }

    /** 真实执行 SQL（只允许查询语句），返回列与数据。 */
    public Map<String, Object> previewSql(String connectionId, String sql, int limit) {
        String statement = normalizeQuery(sql);
        int max = Math.min(Math.max(limit, 1), 500);
        DataConnectionEntity conn = jdbc.findConnection(connectionId);
        try (Connection c = jdbc.open(conn, conn.getDatabase());
             Statement st = c.createStatement()) {
            st.setMaxRows(max);
            st.setQueryTimeout(30);
            try (ResultSet rs = st.executeQuery(statement)) {
                return readResultSet(rs);
            }
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "SQL 执行失败：" + e.getMessage());
        }
    }

    private Map<String, Object> readResultSet(ResultSet rs) throws Exception {
        ResultSetMetaData md = rs.getMetaData();
        int count = md.getColumnCount();
        List<Map<String, Object>> columns = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            String name = md.getColumnLabel(i);
            Map<String, Object> column = new LinkedHashMap<>();
            column.put("name", name);
            column.put("alias", name);
            column.put("type", md.getColumnTypeName(i));
            columns.add(column);
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        while (rs.next()) {
            Map<String, Object> row = new LinkedHashMap<>();
            for (int i = 1; i <= count; i++) {
                row.put(md.getColumnLabel(i), jdbc.convert(rs.getObject(i)));
            }
            rows.add(row);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("columns", columns);
        result.put("rows", rows);
        result.put("total", rows.size());
        return result;
    }

    /* ------------------------------ Excel 导入 ------------------------------ */

    /** 解析上传的 xlsx / csv，返回原始二维表（首行为表头）。字典导入也复用此解析。 */
    public List<List<String>> parseFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请上传 Excel / CSV 文件");
        }
        String original = file.getOriginalFilename() == null ? "upload" : file.getOriginalFilename();
        String lower = original.toLowerCase(Locale.ROOT);
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "读取文件失败：" + e.getMessage());
        }
        if (lower.endsWith(".csv")) {
            return readCsv(bytes);
        }
        if (lower.endsWith(".xlsx")) {
            return readXlsx(bytes);
        }
        if (lower.endsWith(".xls")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "暂不支持旧版 xls，请另存为 xlsx 或 csv 后上传");
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "只支持 xlsx / csv 文件");
    }

    public Map<String, Object> importExcel(MultipartFile file) {
        String original = file == null || file.getOriginalFilename() == null ? "upload" : file.getOriginalFilename();
        List<List<String>> matrix = parseFile(file);
        if (matrix.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "文件没有可解析的数据");
        }
        List<String> header = matrix.get(0);
        Set<String> used = new LinkedHashSet<>();
        List<Map<String, Object>> columns = new ArrayList<>();
        for (int i = 0; i < header.size(); i++) {
            String raw = header.get(i) == null ? "" : header.get(i).trim();
            String name = raw.isEmpty() ? "列" + (i + 1) : raw;
            String unique = name;
            int suffix = 2;
            while (!used.add(unique.toLowerCase(Locale.ROOT))) {
                unique = name + "_" + suffix++;
            }
            Map<String, Object> column = new LinkedHashMap<>();
            column.put("name", unique);
            column.put("alias", unique);
            column.put("type", "text");
            columns.add(column);
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int r = 1; r < matrix.size(); r++) {
            List<String> line = matrix.get(r);
            if (line.stream().allMatch(v -> v == null || v.isBlank())) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            for (int c = 0; c < columns.size(); c++) {
                row.put((String) columns.get(c).get("name"), c < line.size() ? line.get(c) : null);
            }
            rows.add(row);
        }
        String storagePath = persist(columns, rows);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("storagePath", storagePath);
        result.put("name", stripExtension(original));
        result.put("columns", columns);
        result.put("rows", rows.size() > 100 ? rows.subList(0, 100) : rows);
        result.put("total", rows.size());
        return result;
    }

    private String persist(List<Map<String, Object>> columns, List<Map<String, Object>> rows) {
        try {
            Path dir = Paths.get(excelDir);
            Files.createDirectories(dir);
            String name = UUID.randomUUID().toString().replace("-", "") + ".json";
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("columns", columns);
            payload.put("rows", rows);
            JSON.writeValue(dir.resolve(name).toFile(), payload);
            return name;
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "保存文件失败：" + e.getMessage());
        }
    }

    private Map<String, Object> readStored(String storagePath, int limit) {
        Path file = Paths.get(excelDir).resolve(storagePath);
        if (!Files.exists(file)) {
            Map<String, Object> empty = emptyResult();
            empty.put("message", "数据文件已丢失，请重新上传 Excel 文件");
            return empty;
        }
        try {
            Map<String, List<Map<String, Object>>> payload = JSON.readValue(
                    file.toFile(), new TypeReference<Map<String, List<Map<String, Object>>>>() {
                    });
            List<Map<String, Object>> columns = payload.getOrDefault("columns", new ArrayList<>());
            List<Map<String, Object>> rows = payload.getOrDefault("rows", new ArrayList<>());
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("columns", columns);
            result.put("rows", rows.size() > limit ? rows.subList(0, limit) : rows);
            result.put("total", rows.size());
            return result;
        } catch (IOException e) {
            Map<String, Object> empty = emptyResult();
            empty.put("message", "数据文件读取失败：" + e.getMessage());
            return empty;
        }
    }

    /** 整表读取（MCP 落盘用）：Excel 读上传文件，SQL 数据表重新执行语句；maxRows<=0 表示不限。 */
    public Map<String, Object> readAll(DataTableEntity table, int maxRows) {
        int limit = maxRows <= 0 ? Integer.MAX_VALUE : maxRows;
        if (table.getStoragePath() != null && !table.getStoragePath().isBlank()) {
            return readStored(table.getStoragePath(), limit);
        }
        if (table.getSqlText() != null && !table.getSqlText().isBlank() && table.getConnectionId() != null) {
            return queryRows(table.getConnectionId(), table.getSqlText(), limit);
        }
        Map<String, Object> empty = emptyResult();
        empty.put("message", "该数据表还没有可读取的数据（SQL 表未执行或 Excel 未上传）");
        return empty;
    }

    /** 执行查询并整表返回（供 MCP 落盘，不截断到预览行数）。 */
    public Map<String, Object> queryRows(String connectionId, String sql, int maxRows) {
        String statement = normalizeQuery(sql);
        DataConnectionEntity conn = jdbc.findConnection(connectionId);
        try (Connection c = jdbc.open(conn, conn.getDatabase());
             Statement st = c.createStatement()) {
            if (maxRows > 0 && maxRows < Integer.MAX_VALUE) {
                st.setMaxRows(maxRows);
            }
            st.setQueryTimeout(300);
            try (ResultSet rs = st.executeQuery(statement)) {
                return readResultSet(rs);
            }
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "SQL 执行失败：" + e.getMessage());
        }
    }

    /** 删除数据表时清理已上传的 Excel 数据文件。 */
    public void deleteStorage(DataTableEntity table) {
        if (table.getStoragePath() == null || table.getStoragePath().isBlank()) {
            return;
        }
        try {
            Files.deleteIfExists(Paths.get(excelDir).resolve(table.getStoragePath()));
        } catch (IOException ignored) {
            // 文件已不存在时忽略
        }
    }

    private Map<String, Object> emptyResult() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("columns", new ArrayList<>());
        result.put("rows", new ArrayList<>());
        result.put("total", 0);
        return result;
    }

    private String stripExtension(String name) {
        int index = name.lastIndexOf('.');
        return index > 0 ? name.substring(0, index) : name;
    }

    /* ------------------------------ 解析实现 ------------------------------ */

    private String normalizeQuery(String sql) {
        String text = sql == null ? "" : sql.trim();
        while (text.startsWith("--") || text.startsWith("/*")) {
            if (text.startsWith("--")) {
                int line = text.indexOf('\n');
                if (line < 0) {
                    text = "";
                    break;
                }
                text = text.substring(line + 1).trim();
            } else {
                int end = text.indexOf("*/");
                if (end < 0) {
                    text = "";
                    break;
                }
                text = text.substring(end + 2).trim();
            }
        }
        String lower = text.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("select") && !lower.startsWith("with")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "只允许执行 SELECT 查询语句");
        }
        while (text.endsWith(";")) {
            text = text.substring(0, text.length() - 1).trim();
        }
        return text;
    }

    private List<List<String>> readCsv(byte[] bytes) {
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (!text.isEmpty() && text.charAt(0) == '\uFEFF') {
            text = text.substring(1);
        }
        List<List<String>> rows = new ArrayList<>();
        List<String> current = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (quoted) {
                if (ch == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        cell.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    cell.append(ch);
                }
                continue;
            }
            if (ch == '"') {
                quoted = true;
            } else if (ch == ',') {
                current.add(cell.toString());
                cell.setLength(0);
            } else if (ch == '\r') {
                // 忽略
            } else if (ch == '\n') {
                current.add(cell.toString());
                cell.setLength(0);
                rows.add(current);
                current = new ArrayList<>();
            } else {
                cell.append(ch);
            }
        }
        if (cell.length() > 0 || !current.isEmpty()) {
            current.add(cell.toString());
            rows.add(current);
        }
        return rows;
    }

    private List<List<String>> readXlsx(byte[] bytes) {
        String sharedXml = null;
        String sheetXml = null;
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                String name = entry.getName();
                byte[] data = zis.readAllBytes();
                if ("xl/sharedStrings.xml".equals(name)) {
                    sharedXml = new String(data, StandardCharsets.UTF_8);
                } else if (sheetXml == null && name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml")) {
                    sheetXml = new String(data, StandardCharsets.UTF_8);
                }
            }
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "解析 xlsx 失败：" + e.getMessage());
        }
        if (sheetXml == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "xlsx 中没有找到工作表");
        }
        List<String> shared = new ArrayList<>();
        if (sharedXml != null) {
            Matcher si = SHARED_ITEM.matcher(sharedXml);
            while (si.find()) {
                StringBuilder value = new StringBuilder();
                Matcher text = TEXT_NODE.matcher(si.group(1));
                while (text.find()) {
                    value.append(unescape(text.group(1)));
                }
                shared.add(value.toString());
            }
        }
        List<List<String>> rows = new ArrayList<>();
        Matcher rowMatcher = ROW.matcher(sheetXml);
        while (rowMatcher.find()) {
            List<String> row = new ArrayList<>();
            Matcher cellMatcher = CELL.matcher(rowMatcher.group(1));
            int cursor = 0;
            while (cellMatcher.find()) {
                String attrs = cellMatcher.group(1) == null ? "" : cellMatcher.group(1);
                int index = columnIndex(attrs, cursor);
                while (row.size() <= index) {
                    row.add("");
                }
                row.set(index, cellValue(attrs, cellMatcher.group(3), shared));
                cursor = index + 1;
            }
            rows.add(row);
        }
        return rows;
    }

    private int columnIndex(String attrs, int fallback) {
        Matcher matcher = CELL_REF.matcher(attrs);
        if (!matcher.find()) {
            return fallback;
        }
        String letters = matcher.group(1);
        int index = 0;
        for (char ch : letters.toCharArray()) {
            index = index * 26 + (ch - 'A' + 1);
        }
        return Math.max(index - 1, 0);
    }

    private String cellValue(String attrs, String body, List<String> shared) {
        if (body == null) {
            return "";
        }
        String type = "";
        Matcher typeMatcher = Pattern.compile("t=\"([^\"]+)\"").matcher(attrs);
        if (typeMatcher.find()) {
            type = typeMatcher.group(1);
        }
        if ("inlineStr".equals(type)) {
            StringBuilder value = new StringBuilder();
            Matcher text = TEXT_NODE.matcher(body);
            while (text.find()) {
                value.append(unescape(text.group(1)));
            }
            return value.toString();
        }
        Matcher v = Pattern.compile("<v>(.*?)</v>", Pattern.DOTALL).matcher(body);
        String raw = v.find() ? v.group(1) : "";
        if ("s".equals(type)) {
            try {
                int index = Integer.parseInt(raw.trim());
                return index >= 0 && index < shared.size() ? shared.get(index) : "";
            } catch (NumberFormatException e) {
                return "";
            }
        }
        return unescape(raw);
    }

    private String unescape(String value) {
        return value.replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
                .replace("&amp;", "&");
    }
}
