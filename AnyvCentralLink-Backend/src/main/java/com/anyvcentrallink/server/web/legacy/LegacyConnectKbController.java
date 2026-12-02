package com.anyvcentrallink.server.web.legacy;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.legacy.AjaxResult;
import com.anyvcentrallink.server.legacy.TableDataInfo;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * C# 知识库页面（connect/kb/index）旧接口兼容层。
 * <p>页面按旧路径调用，本类直接落到 SQL Server 的 connect_kb / connect_kb_doc / connect_kb_chunk /
 * connect_kb_embed_provider 四张表上。无向量引擎，检索用关键词 LIKE 近似打分。</p>
 */
@RestController
@RequiredArgsConstructor
public class LegacyConnectKbController {

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    private static final Path KB_DIR = Paths.get(System.getProperty("user.dir"), "data", "kb");
    private static final int CHUNK_MAX = 500;
    private static final String KB_ACTIVE = "(k.status IS NULL OR k.status <> '1')";

    /* ============================== 建表（幂等） ============================== */

    @PostConstruct
    public void initTables() {
        jdbc.execute("IF OBJECT_ID(N'dbo.connect_kb', N'U') IS NULL CREATE TABLE dbo.connect_kb ("
                + "id BIGINT IDENTITY(1,1) PRIMARY KEY,"
                + "name NVARCHAR(255),"
                + "description NVARCHAR(1000),"
                + "icon NVARCHAR(500),"
                + "embed_provider_id BIGINT,"
                + "embed_dim INT,"
                + "status NVARCHAR(16) DEFAULT '0',"
                + "create_time NVARCHAR(32),"
                + "update_time NVARCHAR(32))");
        jdbc.execute("IF OBJECT_ID(N'dbo.connect_kb_doc', N'U') IS NULL CREATE TABLE dbo.connect_kb_doc ("
                + "id BIGINT IDENTITY(1,1) PRIMARY KEY,"
                + "kb_id BIGINT,"
                + "title NVARCHAR(500),"
                + "content NVARCHAR(MAX),"
                + "file_name NVARCHAR(500),"
                + "file_type NVARCHAR(32),"
                + "chunk_count INT DEFAULT 0,"
                + "create_time NVARCHAR(32),"
                + "update_time NVARCHAR(32))");
        jdbc.execute("IF OBJECT_ID(N'dbo.connect_kb_chunk', N'U') IS NULL CREATE TABLE dbo.connect_kb_chunk ("
                + "id BIGINT IDENTITY(1,1) PRIMARY KEY,"
                + "kb_id BIGINT,"
                + "doc_id BIGINT,"
                + "seq_no INT,"
                + "content NVARCHAR(MAX),"
                + "create_time NVARCHAR(32))");
        jdbc.execute("IF OBJECT_ID(N'dbo.connect_kb_embed_provider', N'U') IS NULL CREATE TABLE dbo.connect_kb_embed_provider ("
                + "id BIGINT IDENTITY(1,1) PRIMARY KEY,"
                + "name NVARCHAR(255),"
                + "base_url NVARCHAR(500),"
                + "api_key NVARCHAR(500),"
                + "model NVARCHAR(255),"
                + "dimension INT,"
                + "create_time NVARCHAR(32),"
                + "update_time NVARCHAR(32))");
    }

    /* ============================== 知识库 CRUD ============================== */

    @PostMapping("/connect/kb/list")
    public AjaxResult list() {
        return AjaxResult.success(kbCards(false));
    }

    @PostMapping("/connect/kb/overview")
    public AjaxResult overview() {
        return AjaxResult.success(kbCards(true));
    }

    @PostMapping("/connect/kb/add")
    public AjaxResult add(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> payload = body == null ? Map.of() : body;
        String name = str(payload.get("name"));
        if (name == null || name.isBlank()) {
            return AjaxResult.error("名称不能为空");
        }
        String now = TimeUtil.now();
        Long id = jdbc.queryForObject(
                "INSERT INTO dbo.connect_kb (name, description, icon, status, create_time, update_time) "
                        + "OUTPUT INSERTED.id VALUES (?, ?, ?, '0', ?, ?)",
                Long.class, name.trim(), str(payload.get("describe")), str(payload.get("icon")), now, now);
        Map<String, Object> dto = kbDto(id == null ? 0 : id, false);
        return success(dto, "新建成功");
    }

    @PostMapping("/connect/kb/edit")
    public AjaxResult edit(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> payload = body == null ? Map.of() : body;
        long id = longVal(payload.get("id"), 0);
        if (id <= 0) {
            return AjaxResult.error("数据不存在");
        }
        String name = str(payload.get("name"));
        String description = str(payload.get("describe"));
        String icon = str(payload.get("icon"));
        jdbc.update("UPDATE dbo.connect_kb SET name = ?, description = ?, icon = ?, update_time = ? WHERE id = ?",
                name == null ? null : name.trim(), description, icon, TimeUtil.now(), id);
        return AjaxResult.success(kbDto(id, false));
    }

    @PostMapping("/connect/kb/delete")
    public AjaxResult delete(@RequestBody(required = false) Map<String, Object> body) {
        long id = longVal(body == null ? null : body.get("id"), 0);
        if (id <= 0) {
            return AjaxResult.error("数据不存在");
        }
        // 软删：保留文档与分块，便于人工恢复
        jdbc.update("UPDATE dbo.connect_kb SET status = '1', update_time = ? WHERE id = ?", TimeUtil.now(), id);
        return AjaxResult.success();
    }

    @PostMapping("/connect/kb/icon/upload")
    public AjaxResult uploadIcon(@RequestParam("file") MultipartFile file,
                                 @RequestParam(value = "id", required = false) String idText) {
        long id = longVal(idText, 0);
        if (id <= 0) {
            return AjaxResult.error("知识库 ID 为空");
        }
        if (file == null || file.isEmpty()) {
            return AjaxResult.error("请选择图标文件");
        }
        String name = file.getOriginalFilename() == null ? "icon.png" : file.getOriginalFilename();
        String ext = extension(name);
        if (!List.of("png", "jpg", "jpeg", "webp").contains(ext)) {
            return AjaxResult.error("图标仅支持 png/jpg/jpeg/webp");
        }
        try {
            Path dir = KB_DIR.resolve("icons");
            Files.createDirectories(dir);
            String fileName = id + "_" + System.currentTimeMillis() + "." + ext;
            Path target = dir.resolve(fileName);
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
            String icon = "icons/" + fileName;
            jdbc.update("UPDATE dbo.connect_kb SET icon = ?, update_time = ? WHERE id = ?", icon, TimeUtil.now(), id);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("icon", icon);
            data.put("url", "/connect/kb/icon/" + id + "?v=" + icon);
            return AjaxResult.success(data);
        } catch (Exception error) {
            return AjaxResult.error("图标保存失败：" + error.getMessage());
        }
    }

    /** 页面 img 标签直接引用 /connect/kb/icon/{id}，按库里记录的相对路径回读。 */
    @GetMapping("/connect/kb/icon/{id}")
    public ResponseEntity<byte[]> icon(@PathVariable String id) {
        long kbId = longVal(id, 0);
        if (kbId <= 0) {
            return ResponseEntity.notFound().build();
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT icon FROM dbo.connect_kb WHERE id = ?", kbId);
        if (rows.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        String icon = str(rows.get(0).get("icon"));
        if (icon == null || icon.isBlank()) {
            return ResponseEntity.notFound().build();
        }
        try {
            Path target = KB_DIR.resolve(icon).normalize();
            if (!target.startsWith(KB_DIR) || !Files.isRegularFile(target)) {
                return ResponseEntity.notFound().build();
            }
            byte[] bytes = Files.readAllBytes(target);
            MediaType type = switch (extension(icon)) {
                case "jpg", "jpeg" -> MediaType.IMAGE_JPEG;
                case "webp" -> MediaType.parseMediaType("image/webp");
                default -> MediaType.IMAGE_PNG;
            };
            return ResponseEntity.ok().contentType(type).body(bytes);
        } catch (Exception error) {
            return ResponseEntity.notFound().build();
        }
    }

    /* ============================== 文档接口 ============================== */

    @PostMapping("/connect/kb/doc/search")
    public AjaxResult docSearch(@RequestBody(required = false) Map<String, Object> body) {
        String keyword = str(body == null ? null : body.get("keyword"));
        List<String> keywords = splitKeywords(keyword);
        if (keywords.isEmpty()) {
            return AjaxResult.success(new ArrayList<>());
        }
        StringBuilder where = new StringBuilder(" WHERE " + KB_ACTIVE + " AND (");
        List<Object> args = new ArrayList<>();
        for (int i = 0; i < keywords.size(); i++) {
            if (i > 0) {
                where.append(" OR ");
            }
            where.append("LOWER(d.title) LIKE ? OR EXISTS (SELECT 1 FROM dbo.connect_kb_chunk c "
                    + "WHERE c.doc_id = d.id AND LOWER(CAST(c.content AS NVARCHAR(MAX))) LIKE ?)");
            String pattern = "%" + keywords.get(i).toLowerCase(Locale.ROOT) + "%";
            args.add(pattern);
            args.add(pattern);
        }
        where.append(")");
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT d.id, d.title, d.update_time, k.id AS kb_id, k.name AS kb_name "
                        + "FROM dbo.connect_kb_doc d JOIN dbo.connect_kb k ON k.id = d.kb_id"
                        + where + " ORDER BY d.update_time DESC, d.id DESC", args.toArray());
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", row.get("id"));
            item.put("title", row.get("title"));
            item.put("kbCode", String.valueOf(row.get("kb_id")));
            item.put("kbName", row.get("kb_name"));
            item.put("updateTime", row.get("update_time"));
            out.add(item);
        }
        return AjaxResult.success(out);
    }

    @PostMapping("/connect/kb/doc/content")
    public AjaxResult docContent(@RequestBody(required = false) Map<String, Object> body) {
        long id = longVal(body == null ? null : body.get("id"), 0);
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM dbo.connect_kb_doc WHERE id = ?", id);
        if (rows.isEmpty()) {
            return AjaxResult.error("文档不存在");
        }
        Map<String, Object> row = rows.get(0);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", row.get("id"));
        data.put("title", row.get("title"));
        data.put("content", row.get("content"));
        data.put("fileUrl", "");
        data.put("fileName", row.get("file_name"));
        data.put("fileType", row.get("file_type"));
        data.put("chunkCount", row.get("chunk_count"));
        return AjaxResult.success(data);
    }

    @PostMapping("/connect/kb/doc/fullupdate")
    public AjaxResult docFullUpdate(@RequestBody(required = false) Map<String, Object> body) {
        long id = longVal(body == null ? null : body.get("id"), 0);
        String content = str(body == null ? null : body.get("content"));
        if (id <= 0) {
            return AjaxResult.error("文档不存在");
        }
        if (content == null || content.isBlank()) {
            return AjaxResult.error("内容不能为空");
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT kb_id FROM dbo.connect_kb_doc WHERE id = ?", id);
        if (rows.isEmpty()) {
            return AjaxResult.error("文档不存在");
        }
        long kbId = longVal(rows.get(0).get("kb_id"), 0);
        jdbc.update("UPDATE dbo.connect_kb_doc SET content = ?, update_time = ? WHERE id = ?",
                content, TimeUtil.now(), id);
        int chunks = reindex(kbId, id, content);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", id);
        data.put("chunks", chunks);
        return AjaxResult.success(data);
    }

    @PostMapping("/connect/kb/doc/upload")
    public AjaxResult docUpload(@RequestParam("file") MultipartFile file,
                                @RequestParam(value = "kbCode", required = false) String kbCode,
                                @RequestParam(value = "overwrite", required = false) String overwrite) {
        if (file == null || file.isEmpty()) {
            return AjaxResult.error("请选择文件");
        }
        Long kbId = resolveKbId(kbCode);
        if (kbId == null) {
            return AjaxResult.error("知识库不存在：" + (kbCode == null ? "" : kbCode));
        }
        String original = file.getOriginalFilename() == null ? "file" : file.getOriginalFilename();
        String ext = extension(original);
        String title = original;
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (Exception error) {
            return AjaxResult.error("读取文件失败：" + error.getMessage());
        }
        saveKbFile(kbId, original, bytes);

        String hint = null;
        String content;
        if (List.of("txt", "md", "csv", "json", "xml", "html", "htm").contains(ext)) {
            content = new String(bytes, StandardCharsets.UTF_8);
            if (content.startsWith("\uFEFF")) {
                content = content.substring(1);
            }
        } else if ("docx".equals(ext)) {
            content = readDocx(bytes);
        } else if ("xlsx".equals(ext)) {
            content = readXlsx(bytes);
        } else {
            content = "";
            hint = "该格式暂不支持解析文本，已保存文件但未生成分块";
        }

        long existingId = 0;
        if ("true".equalsIgnoreCase(overwrite == null ? "" : overwrite.trim())) {
            List<Map<String, Object>> exists = jdbc.queryForList(
                    "SELECT id FROM dbo.connect_kb_doc WHERE kb_id = ? AND LOWER(title) = ?",
                    kbId, title.toLowerCase(Locale.ROOT));
            if (exists.isEmpty()) {
                exists = jdbc.queryForList(
                        "SELECT id FROM dbo.connect_kb_doc WHERE kb_id = ? AND LOWER(title) = ?",
                        kbId, baseName(title).toLowerCase(Locale.ROOT));
            }
            if (!exists.isEmpty()) {
                existingId = longVal(exists.get(0).get("id"), 0);
            }
        }

        String now = TimeUtil.now();
        long docId;
        String action;
        if (existingId > 0) {
            jdbc.update("UPDATE dbo.connect_kb_doc SET title = ?, content = ?, file_name = ?, file_type = ?, "
                            + "chunk_count = 0, update_time = ? WHERE id = ?",
                    title, content, original, ext, now, existingId);
            docId = existingId;
            action = "updated";
        } else {
            Long inserted = jdbc.queryForObject(
                    "INSERT INTO dbo.connect_kb_doc (kb_id, title, content, file_name, file_type, chunk_count, "
                            + "create_time, update_time) OUTPUT INSERTED.id VALUES (?, ?, ?, ?, ?, 0, ?, ?)",
                    Long.class, kbId, title, content, original, ext, now, now);
            docId = inserted == null ? 0 : inserted;
            action = "created";
        }
        int chunks = reindex(kbId, docId, content);
        if (hint != null) {
            jdbc.update("UPDATE dbo.connect_kb_doc SET update_time = ? WHERE id = ?", now, docId);
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", docId);
        data.put("title", title);
        data.put("chunks", chunks);
        data.put("action", action);
        data.put("fileName", original);
        data.put("filePath", original);
        if (hint != null) {
            data.put("message", hint);
        }
        return success(data, hint);
    }

    @PostMapping("/connect/kb/doc/checkname")
    public AjaxResult docCheckName(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> payload = body == null ? Map.of() : body;
        Long kbId = resolveKbId(str(payload.get("kbCode")));
        if (kbId == null) {
            Object rawId = payload.get("kbId");
            long id = longVal(rawId, 0);
            kbId = id > 0 ? Long.valueOf(id) : resolveKbId(str(rawId));
        }
        List<Map<String, Object>> out = new ArrayList<>();
        if (kbId == null) {
            return AjaxResult.success(out);
        }
        List<Map<String, Object>> docs = jdbc.queryForList(
                "SELECT id, title FROM dbo.connect_kb_doc WHERE kb_id = ?", kbId);
        Object titlesRaw = payload.get("titles");
        if (!(titlesRaw instanceof List<?> titles)) {
            return AjaxResult.success(out);
        }
        for (Object raw : titles) {
            String title = str(raw);
            if (title == null || title.isBlank()) {
                continue;
            }
            String lower = title.trim().toLowerCase(Locale.ROOT);
            String base = baseName(title).toLowerCase(Locale.ROOT);
            for (Map<String, Object> doc : docs) {
                String docTitle = str(doc.get("title"));
                if (docTitle == null) {
                    continue;
                }
                String docLower = docTitle.toLowerCase(Locale.ROOT);
                if (docLower.equals(lower) || baseName(docTitle).toLowerCase(Locale.ROOT).equals(base)) {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("id", doc.get("id"));
                    item.put("title", docTitle);
                    out.add(item);
                    break;
                }
            }
        }
        return AjaxResult.success(out);
    }

    @PostMapping("/connect/kb/doc/stage")
    public AjaxResult docStage(@RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            return AjaxResult.error("请选择文件");
        }
        String original = file.getOriginalFilename() == null ? "file" : file.getOriginalFilename();
        try {
            Path dir = KB_DIR.resolve("stage");
            Files.createDirectories(dir);
            String fileName = System.currentTimeMillis() + "_" + safeName(original);
            Path target = dir.resolve(fileName);
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("path", target.toAbsolutePath().toString());
            data.put("name", original);
            data.put("size", Files.size(target));
            return AjaxResult.success(data);
        } catch (Exception error) {
            return AjaxResult.error("文件暂存失败：" + error.getMessage());
        }
    }

    @PostMapping("/connect/kb/doc/list")
    public AjaxResult docList(@RequestBody(required = false) Map<String, Object> body,
                              @RequestParam(value = "pageNum", required = false, defaultValue = "1") int pageNum,
                              @RequestParam(value = "pageSize", required = false, defaultValue = "20") int pageSize,
                              @RequestParam(value = "page", required = false) Integer page,
                              @RequestParam(value = "limit", required = false) Integer limit) {
        Map<String, Object> query = body == null ? Map.of() : body;
        int safePage = Math.max(page != null ? page : pageNum, 1);
        int safeSize = Math.min(Math.max(limit != null ? limit : pageSize, 1), 200);
        Long kbId = resolveKbId(str(query.get("kbCode")));
        if (kbId == null) {
            long rawId = longVal(query.get("kbId"), 0);
            kbId = rawId > 0 ? Long.valueOf(rawId) : null;
        }
        if (kbId == null) {
            return AjaxResult.success(TableDataInfo.of(new ArrayList<>(), 0));
        }
        String keyword = str(query.get("Keyword"));
        if (keyword == null || keyword.isBlank()) {
            keyword = str(query.get("keyword"));
        }
        StringBuilder where = new StringBuilder(" WHERE d.kb_id = ?");
        List<Object> args = new ArrayList<>();
        args.add(kbId);
        if (keyword != null && !keyword.isBlank()) {
            where.append(" AND LOWER(d.title) LIKE ?");
            args.add("%" + keyword.trim().toLowerCase(Locale.ROOT) + "%");
        }
        long total = count("SELECT COUNT(1) FROM dbo.connect_kb_doc d" + where, args.toArray());
        String sql = "SELECT d.* FROM dbo.connect_kb_doc d" + where
                + " ORDER BY d.update_time DESC, d.id DESC OFFSET ? ROWS FETCH NEXT ? ROWS ONLY";
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add((safePage - 1) * safeSize);
        pageArgs.add(safeSize);
        List<Map<String, Object>> rows = jdbc.queryForList(sql, pageArgs.toArray());
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            out.add(docDto(row));
        }
        return AjaxResult.success(TableDataInfo.of(out, total));
    }

    @PostMapping("/connect/kb/doc/chunks")
    public AjaxResult docChunks(@RequestBody(required = false) Map<String, Object> body) {
        long id = longVal(body == null ? null : body.get("id"), 0);
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM dbo.connect_kb_chunk WHERE doc_id = ? ORDER BY seq_no, id", id);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String content = str(row.get("content"));
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", row.get("id"));
            item.put("chunkId", row.get("id"));
            item.put("chunkIndex", row.get("seq_no"));
            item.put("seqNo", row.get("seq_no"));
            item.put("tokenCount", content == null ? 0 : content.length());
            item.put("content", content);
            item.put("parentContent", "");
            out.add(item);
        }
        return AjaxResult.success(out);
    }

    @PostMapping("/connect/kb/doc/delete")
    public AjaxResult docDelete(@RequestBody(required = false) Map<String, Object> body) {
        long id = longVal(body == null ? null : body.get("id"), 0);
        if (id <= 0) {
            return AjaxResult.error("文档不存在");
        }
        long deleted = count("SELECT COUNT(1) FROM dbo.connect_kb_chunk WHERE doc_id = ?", id);
        jdbc.update("DELETE FROM dbo.connect_kb_chunk WHERE doc_id = ?", id);
        jdbc.update("DELETE FROM dbo.connect_kb_doc WHERE id = ?", id);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", id);
        data.put("deletedChunks", deleted);
        return AjaxResult.success(data);
    }

    @PostMapping("/connect/kb/doc/batchdelete")
    public AjaxResult docBatchDelete(@RequestBody(required = false) Map<String, Object> body) {
        List<Long> ids = idsOf(body == null ? null : body.get("ids"));
        if (ids.isEmpty()) {
            return AjaxResult.error("请选择要删除的文档");
        }
        String placeholders = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
        Object[] args = ids.toArray();
        long deleted = count("SELECT COUNT(1) FROM dbo.connect_kb_chunk WHERE doc_id IN (" + placeholders + ")", args);
        jdbc.update("DELETE FROM dbo.connect_kb_chunk WHERE doc_id IN (" + placeholders + ")", args);
        jdbc.update("DELETE FROM dbo.connect_kb_doc WHERE id IN (" + placeholders + ")", args);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("deletedChunks", deleted);
        return AjaxResult.success(data);
    }

    @PostMapping("/connect/kb/doc/add")
    public AjaxResult docAdd(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> payload = body == null ? Map.of() : body;
        Long kbId = resolveKbId(str(payload.get("kbCode")));
        if (kbId == null) {
            long rawId = longVal(payload.get("kbId"), 0);
            kbId = rawId > 0 ? Long.valueOf(rawId) : null;
        }
        if (kbId == null) {
            return AjaxResult.error("知识库不存在");
        }
        String title = str(payload.get("title"));
        if (title == null || title.isBlank()) {
            return AjaxResult.error("文档标题不能为空");
        }
        String content = str(payload.get("content"));
        String fileName = str(payload.get("fileName"));
        if (fileName == null || fileName.isBlank()) {
            fileName = title;
        }
        String now = TimeUtil.now();
        Long id = jdbc.queryForObject(
                "INSERT INTO dbo.connect_kb_doc (kb_id, title, content, file_name, file_type, chunk_count, "
                        + "create_time, update_time) OUTPUT INSERTED.id VALUES (?, ?, ?, ?, 'manual', 0, ?, ?)",
                Long.class, kbId, title.trim(), content, fileName, now, now);
        long docId = id == null ? 0 : id;
        int chunks = reindex(kbId, docId, content);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", docId);
        data.put("title", title.trim());
        data.put("chunks", chunks);
        return AjaxResult.success(data);
    }

    @PostMapping("/connect/kb/doc/edit")
    public AjaxResult docEdit(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> payload = body == null ? Map.of() : body;
        long id = longVal(payload.get("id"), 0);
        String title = str(payload.get("title"));
        if (id <= 0) {
            return AjaxResult.error("文档不存在");
        }
        if (title == null || title.isBlank()) {
            return AjaxResult.error("文档标题不能为空");
        }
        jdbc.update("UPDATE dbo.connect_kb_doc SET title = ?, update_time = ? WHERE id = ?",
                title.trim(), TimeUtil.now(), id);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", id);
        data.put("title", title.trim());
        return AjaxResult.success(data);
    }

    /* ============================== 分块接口 ============================== */

    @PostMapping("/connect/kb/chunk/edit")
    public AjaxResult chunkEdit(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> payload = body == null ? Map.of() : body;
        long id = longVal(payload.get("id"), 0);
        String content = str(payload.get("content"));
        if (id <= 0) {
            return AjaxResult.error("分块不存在");
        }
        if (content == null || content.isBlank()) {
            return AjaxResult.error("内容不能为空");
        }
        int updated = jdbc.update("UPDATE dbo.connect_kb_chunk SET content = ? WHERE id = ?", content, id);
        if (updated == 0) {
            return AjaxResult.error("分块不存在");
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT doc_id FROM dbo.connect_kb_chunk WHERE id = ?", id);
        if (!rows.isEmpty()) {
            long docId = longVal(rows.get(0).get("doc_id"), 0);
            jdbc.update("UPDATE dbo.connect_kb_doc SET update_time = ? WHERE id = ?", TimeUtil.now(), docId);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", id);
        return AjaxResult.success(data);
    }

    @PostMapping("/connect/kb/chunk/delete")
    public AjaxResult chunkDelete(@RequestBody(required = false) Map<String, Object> body) {
        long id = longVal(body == null ? null : body.get("id"), 0);
        if (id <= 0) {
            return AjaxResult.error("分块不存在");
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT doc_id FROM dbo.connect_kb_chunk WHERE id = ?", id);
        jdbc.update("DELETE FROM dbo.connect_kb_chunk WHERE id = ?", id);
        if (!rows.isEmpty()) {
            long docId = longVal(rows.get(0).get("doc_id"), 0);
            jdbc.update("UPDATE dbo.connect_kb_doc SET chunk_count = "
                    + "(SELECT COUNT(1) FROM dbo.connect_kb_chunk WHERE doc_id = ?), update_time = ? WHERE id = ?",
                    docId, TimeUtil.now(), docId);
        }
        return AjaxResult.success();
    }

    /* ============================== 检索测试 ============================== */

    @PostMapping("/connect/kb/test/search")
    public AjaxResult testSearch(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> payload = body == null ? Map.of() : body;
        String keyword = str(payload.get("keyword"));
        if (keyword == null) {
            keyword = str(payload.get("query"));
        }
        if (keyword == null) {
            keyword = str(payload.get("text"));
        }
        List<String> keywords = splitKeywords(keyword);
        if (keywords.isEmpty()) {
            return AjaxResult.success(new ArrayList<>());
        }
        Long kbId = resolveKbId(str(payload.get("kbCode")));
        if (kbId == null) {
            long raw = longVal(payload.get("kbId"), 0);
            kbId = raw > 0 ? Long.valueOf(raw) : null;
        }
        int topK = intVal(payload.get("topK"), intVal(payload.get("limit"), 10));
        topK = Math.min(Math.max(topK, 1), 50);

        StringBuilder where = new StringBuilder(" WHERE " + KB_ACTIVE);
        List<Object> args = new ArrayList<>();
        if (kbId != null) {
            where.append(" AND d.kb_id = ?");
            args.add(kbId);
        }
        where.append(" AND (");
        for (int i = 0; i < keywords.size(); i++) {
            if (i > 0) {
                where.append(" OR ");
            }
            where.append("LOWER(CAST(c.content AS NVARCHAR(MAX))) LIKE ?");
            args.add("%" + keywords.get(i).toLowerCase(Locale.ROOT) + "%");
        }
        where.append(")");
        String sql = "SELECT c.id, c.doc_id, c.seq_no, c.content, c.create_time, d.title, d.update_time, "
                + "d.kb_id, k.name AS kb_name FROM dbo.connect_kb_chunk c "
                + "JOIN dbo.connect_kb_doc d ON d.id = c.doc_id "
                + "JOIN dbo.connect_kb k ON k.id = d.kb_id" + where + " ORDER BY c.id";
        List<Map<String, Object>> rows = jdbc.queryForList(sql, args.toArray());
        List<Map<String, Object>> hits = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String content = str(row.get("content"));
            if (content == null || content.isEmpty()) {
                continue;
            }
            int hitCount = 0;
            String lower = content.toLowerCase(Locale.ROOT);
            for (String word : keywords) {
                hitCount += countOccurrences(lower, word.toLowerCase(Locale.ROOT));
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", row.get("id"));
            item.put("chunkId", row.get("id"));
            item.put("chunkIndex", row.get("seq_no"));
            item.put("docId", row.get("doc_id"));
            item.put("docTitle", row.get("title"));
            item.put("title", row.get("title"));
            item.put("kbId", row.get("kb_id"));
            item.put("kbCode", String.valueOf(row.get("kb_id")));
            item.put("kbName", row.get("kb_name"));
            item.put("content", content);
            item.put("hitCount", hitCount);
            item.put("score", Math.round(hitCount * 10000.0 / content.length()) / 10000.0);
            item.put("updateTime", row.get("update_time"));
            hits.add(item);
        }
        hits.sort((a, b) -> {
            int scoreCompare = Double.compare(
                    ((Number) b.get("score")).doubleValue(), ((Number) a.get("score")).doubleValue());
            return scoreCompare != 0 ? scoreCompare
                    : Integer.compare(((Number) b.get("hitCount")).intValue(),
                    ((Number) a.get("hitCount")).intValue());
        });
        if (hits.size() > topK) {
            hits = new ArrayList<>(hits.subList(0, topK));
        }
        return AjaxResult.success(hits);
    }

    /* ============================== 嵌入服务 ============================== */

    @PostMapping("/connect/kb/embed/usage")
    public AjaxResult embedUsage() {
        long docs = count("SELECT COUNT(1) FROM dbo.connect_kb_doc");
        long chunks = count("SELECT COUNT(1) FROM dbo.connect_kb_chunk");
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("calls", 0);
        data.put("callCount", 0);
        data.put("tokens", 0);
        data.put("tokenCount", 0);
        data.put("promptTokens", 0);
        data.put("totalTokens", 0);
        data.put("docCount", docs);
        data.put("chunkCount", chunks);
        data.put("detail", new ArrayList<>());
        return AjaxResult.success(data);
    }

    @PostMapping("/connect/kb/embed/providers")
    public AjaxResult embedProviders() {
        return AjaxResult.success(providerList());
    }

    @PostMapping("/connect/kb/embed/providers/save")
    public AjaxResult saveEmbedProviders(@RequestBody(required = false) List<Map<String, Object>> list) {
        if (list == null) {
            return AjaxResult.error("提交内容为空");
        }
        List<Long> keepIds = new ArrayList<>();
        for (Map<String, Object> item : list) {
            long id = longVal(item.get("id"), 0);
            if (id > 0) {
                keepIds.add(id);
            }
        }
        if (keepIds.isEmpty()) {
            jdbc.update("DELETE FROM dbo.connect_kb_embed_provider");
        } else {
            String placeholders = String.join(",", java.util.Collections.nCopies(keepIds.size(), "?"));
            jdbc.update("DELETE FROM dbo.connect_kb_embed_provider WHERE id NOT IN (" + placeholders + ")",
                    keepIds.toArray());
        }
        String now = TimeUtil.now();
        for (Map<String, Object> item : list) {
            long id = longVal(item.get("id"), 0);
            String name = str(item.get("name"));
            String baseUrl = str(item.get("baseUrl"));
            if (baseUrl == null) {
                baseUrl = str(item.get("base_url"));
            }
            String model = str(item.get("model"));
            int dimension = intVal(item.get("dimensions"), intVal(item.get("dimension"), 0));
            String apiKey = str(item.get("apiKey"));
            if (apiKey == null) {
                apiKey = str(item.get("api_key"));
            }
            boolean keepKey = apiKey == null || apiKey.isBlank() || apiKey.startsWith("****");
            if (id > 0) {
                if (keepKey) {
                    jdbc.update("UPDATE dbo.connect_kb_embed_provider SET name = ?, base_url = ?, model = ?, "
                                    + "dimension = ?, update_time = ? WHERE id = ?",
                            name, baseUrl, model, dimension, now, id);
                } else {
                    jdbc.update("UPDATE dbo.connect_kb_embed_provider SET name = ?, base_url = ?, api_key = ?, "
                                    + "model = ?, dimension = ?, update_time = ? WHERE id = ?",
                            name, baseUrl, apiKey, model, dimension, now, id);
                }
            } else {
                jdbc.update("INSERT INTO dbo.connect_kb_embed_provider (name, base_url, api_key, model, dimension, "
                                + "create_time, update_time) VALUES (?, ?, ?, ?, ?, ?, ?)",
                        name, baseUrl, keepKey ? "" : apiKey, model, dimension, now, now);
            }
        }
        return AjaxResult.success(providerList());
    }

    @PostMapping("/connect/kb/embed/test")
    public AjaxResult embedTest(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> payload = body == null ? Map.of() : body;
        long id = longVal(payload.get("id"), 0);
        String baseUrl = str(payload.get("baseUrl"));
        if (baseUrl == null) {
            baseUrl = str(payload.get("base_url"));
        }
        String apiKey = str(payload.get("apiKey"));
        if (apiKey == null) {
            apiKey = str(payload.get("api_key"));
        }
        String model = str(payload.get("model"));
        int dimension = intVal(payload.get("dimensions"), intVal(payload.get("dimension"), 0));
        if ((apiKey == null || apiKey.isBlank() || apiKey.startsWith("****")) && id > 0) {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT api_key FROM dbo.connect_kb_embed_provider WHERE id = ?", id);
            if (!rows.isEmpty()) {
                apiKey = str(rows.get(0).get("api_key"));
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        if (baseUrl == null || baseUrl.isBlank() || model == null || model.isBlank()) {
            result.put("ok", false);
            result.put("message", "请先填写 Base URL 与模型名称");
            return AjaxResult.success(result);
        }
        if (apiKey == null || apiKey.isBlank()) {
            result.put("ok", false);
            result.put("message", "请先填写 API Key");
            return AjaxResult.success(result);
        }
        String url = embedEndpoint(baseUrl);
        try {
            var payloadNode = objectMapper.createObjectNode();
            payloadNode.put("model", model);
            payloadNode.putArray("input").add("连接测试");
            if (dimension > 0) {
                payloadNode.put("dimensions", dimension);
            }
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(30))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + apiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(
                            objectMapper.writeValueAsString(payloadNode), StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> response = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(15)).build()
                    .send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            int status = response.statusCode();
            if (status < 200 || status >= 300) {
                result.put("ok", false);
                result.put("message", "HTTP " + status + "：" + excerpt(response.body()));
                result.put("status", status);
                return AjaxResult.success(result);
            }
            JsonNode root = objectMapper.readTree(response.body());
            int actual = embeddingDimension(root);
            result.put("status", status);
            result.put("dimension", actual);
            result.put("dimensions", actual);
            if (actual <= 0) {
                result.put("ok", false);
                result.put("message", "接口返回成功，但未解析到向量维度");
            } else if (actual != 1024 && actual != 2048) {
                result.put("ok", false);
                result.put("message", "模型返回 " + actual + " 维，仅支持 1024 / 2048");
            } else {
                result.put("ok", true);
                result.put("message", "连接成功，返回 " + actual + " 维向量");
            }
        } catch (Exception error) {
            result.put("ok", false);
            result.put("message", "连接失败：" + rootMessage(error));
        }
        return AjaxResult.success(result);
    }

    @PostMapping("/connect/kb/embed/switch")
    public AjaxResult embedSwitch(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> payload = body == null ? Map.of() : body;
        long kbId = longVal(payload.get("kbId"), 0);
        if (kbId <= 0) {
            return AjaxResult.error("知识库 ID 为空");
        }
        Object rawProvider = payload.get("providerId");
        long providerId = longVal(rawProvider, 0);
        long dimension = 1024;
        String protocol = "local";
        if (providerId > 0) {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT * FROM dbo.connect_kb_embed_provider WHERE id = ?", providerId);
            if (rows.isEmpty()) {
                return AjaxResult.error("嵌入服务不存在");
            }
            Map<String, Object> provider = rows.get(0);
            dimension = longVal(provider.get("dimension"), 1024);
            if (dimension <= 0) {
                dimension = 1024;
            }
            protocol = protocolOf(str(provider.get("base_url")));
            jdbc.update("UPDATE dbo.connect_kb SET embed_provider_id = ?, embed_dim = ?, update_time = ? WHERE id = ?",
                    providerId, dimension, TimeUtil.now(), kbId);
        } else {
            jdbc.update("UPDATE dbo.connect_kb SET embed_provider_id = NULL, embed_dim = ?, update_time = ? WHERE id = ?",
                    dimension, TimeUtil.now(), kbId);
        }
        long docCount = count("SELECT COUNT(1) FROM dbo.connect_kb_doc WHERE kb_id = ?", kbId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("skipped", docCount == 0);
        data.put("docCount", docCount);
        data.put("embedProvider", protocol);
        data.put("embedProviderId", providerId > 0 ? (Object) providerId : "");
        data.put("embedDim", dimension);
        return AjaxResult.success(data);
    }

    /** 无真实向量引擎，重构任务即时完成，供页面轮询/续嵌调用。 */
    @PostMapping("/connect/kb/embed/rebuild/status")
    public AjaxResult rebuildStatus(@RequestBody(required = false) Map<String, Object> body) {
        Long kbId = resolveKbId(str(body == null ? null : body.get("kbCode")));
        long total = kbId == null ? 0 : count(
                "SELECT COUNT(1) FROM dbo.connect_kb_chunk WHERE kb_id = ?", kbId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("running", false);
        data.put("total", total);
        data.put("done", total);
        data.put("failed", 0);
        data.put("error", null);
        data.put("ok", true);
        return AjaxResult.success(data);
    }

    @PostMapping("/connect/kb/embed/rebuild/resume")
    public AjaxResult rebuildResume(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("started", true);
        data.put("message", "当前为关键词检索模式，无需续嵌");
        return AjaxResult.success(data);
    }

    @PostMapping("/connect/kb/embed/rebuild/docs")
    public AjaxResult rebuildDocs(@RequestBody(required = false) Map<String, Object> body) {
        List<Long> docIds = idsOf(body == null ? null : body.get("ids"));
        long total = 0;
        if (!docIds.isEmpty()) {
            String placeholders = String.join(",", java.util.Collections.nCopies(docIds.size(), "?"));
            total = count("SELECT COUNT(1) FROM dbo.connect_kb_chunk WHERE doc_id IN (" + placeholders + ")",
                    docIds.toArray());
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("total", total);
        data.put("done", total);
        data.put("skipped", total == 0);
        return AjaxResult.success(data);
    }

    private Map<String, Object> docDto(Map<String, Object> row) {
        String fileType = str(row.get("file_type"));
        String fileName = str(row.get("file_name"));
        boolean manual = "manual".equalsIgnoreCase(fileType) || fileName == null || fileName.isBlank();
        Map<String, Object> dto = new LinkedHashMap<>();
        dto.put("id", row.get("id"));
        dto.put("title", row.get("title"));
        dto.put("updateTime", row.get("update_time"));
        dto.put("createTime", row.get("create_time"));
        dto.put("sourceType", manual ? "manual" : "file");
        dto.put("filePath", fileName == null ? "" : fileName);
        dto.put("fileName", fileName);
        dto.put("fileType", fileType);
        dto.put("chunkCount", row.get("chunk_count"));
        dto.put("actualChunks", row.get("chunk_count"));
        return dto;
    }

    /** 删除旧分块 → 按段落/500 字重新切分 → 回写文档分块数。 */
    private int reindex(long kbId, long docId, String content) {
        jdbc.update("DELETE FROM dbo.connect_kb_chunk WHERE doc_id = ?", docId);
        List<String> chunks = splitChunks(content);
        String now = TimeUtil.now();
        int seq = 1;
        for (String chunk : chunks) {
            jdbc.update("INSERT INTO dbo.connect_kb_chunk (kb_id, doc_id, seq_no, content, create_time) "
                    + "VALUES (?, ?, ?, ?, ?)", kbId, docId, seq++, chunk, now);
        }
        jdbc.update("UPDATE dbo.connect_kb_doc SET chunk_count = ?, update_time = ? WHERE id = ?",
                chunks.size(), now, docId);
        return chunks.size();
    }

    private List<String> splitChunks(String content) {
        List<String> out = new ArrayList<>();
        if (content == null) {
            return out;
        }
        String text = content.replace("\r\n", "\n").replace('\r', '\n').trim();
        if (text.isEmpty()) {
            return out;
        }
        StringBuilder buffer = new StringBuilder();
        for (String raw : text.split("\n\\s*\n")) {
            String para = raw.trim();
            if (para.isEmpty()) {
                continue;
            }
            if (para.length() > CHUNK_MAX) {
                if (buffer.length() > 0) {
                    out.add(buffer.toString());
                    buffer.setLength(0);
                }
                int start = 0;
                while (start < para.length()) {
                    int end = Math.min(start + CHUNK_MAX, para.length());
                    if (end < para.length()) {
                        int newline = para.lastIndexOf('\n', end);
                        if (newline > start + CHUNK_MAX / 2) {
                            end = newline;
                        }
                    }
                    String piece = para.substring(start, end).trim();
                    if (!piece.isEmpty()) {
                        out.add(piece);
                    }
                    start = end;
                }
            } else if (buffer.length() > 0 && buffer.length() + para.length() + 2 > CHUNK_MAX) {
                out.add(buffer.toString());
                buffer.setLength(0);
                buffer.append(para);
            } else {
                if (buffer.length() > 0) {
                    buffer.append("\n\n");
                }
                buffer.append(para);
            }
        }
        if (buffer.length() > 0) {
            out.add(buffer.toString());
        }
        return out;
    }

    private Path saveKbFile(long kbId, String originalName, byte[] bytes) {
        try {
            Path dir = KB_DIR.resolve("kb_" + kbId);
            Files.createDirectories(dir);
            String name = safeName(originalName);
            Path target = dir.resolve(name);
            if (Files.exists(target)) {
                target = dir.resolve(System.currentTimeMillis() + "_" + name);
            }
            Files.write(target, bytes);
            return target;
        } catch (Exception ignored) {
            return null;
        }
    }

    private String readDocx(byte[] bytes) {
        String xml = readZipEntry(bytes, "word/document.xml");
        if (xml == null) {
            return "";
        }
        xml = xml.replaceAll("(?i)</w:p>", "\n")
                .replaceAll("(?i)</w:tr>", "\n")
                .replaceAll("(?i)<w:tab[^>]*/>", "\t")
                .replaceAll("(?i)<w:br[^>]*/>", "\n");
        return unescapeXml(xml.replaceAll("<[^>]+>", "")).trim();
    }

    private String readXlsx(byte[] bytes) {
        String source = readZipEntry(bytes, "xl/sharedStrings.xml");
        if (source == null || source.isBlank()) {
            source = readFirstSheet(bytes);
        }
        if (source == null || source.isBlank()) {
            return "";
        }
        Matcher matcher = Pattern.compile("<t[^>]*>(.*?)</t>", Pattern.DOTALL).matcher(source);
        List<String> parts = new ArrayList<>();
        while (matcher.find()) {
            String value = unescapeXml(matcher.group(1)).trim();
            if (!value.isEmpty()) {
                parts.add(value);
            }
        }
        return String.join("\n", parts);
    }

    private String readZipEntry(byte[] bytes, String entryName) {
        try (java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(
                new java.io.ByteArrayInputStream(bytes))) {
            java.util.zip.ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entryName.equals(entry.getName())) {
                    return new String(readAll(zip), StandardCharsets.UTF_8);
                }
            }
        } catch (Exception ignored) {
            // 压缩包损坏时按空内容处理
        }
        return null;
    }

    private String readFirstSheet(byte[] bytes) {
        try (java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(
                new java.io.ByteArrayInputStream(bytes))) {
            java.util.zip.ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                if (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml")) {
                    return new String(readAll(zip), StandardCharsets.UTF_8);
                }
            }
        } catch (Exception ignored) {
            // 压缩包损坏时按空内容处理
        }
        return null;
    }

    private static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = in.read(buffer)) != -1) {
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    private static String unescapeXml(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        Matcher matcher = Pattern.compile("&#(x?)([0-9a-fA-F]+);").matcher(value);
        StringBuilder sb = new StringBuilder();
        while (matcher.find()) {
            int code = Integer.parseInt(matcher.group(2), "x".equalsIgnoreCase(matcher.group(1)) ? 16 : 10);
            matcher.appendReplacement(sb, Matcher.quoteReplacement(String.valueOf((char) code)));
        }
        matcher.appendTail(sb);
        return sb.toString()
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
                .replace("&amp;", "&");
    }

    private static List<String> splitKeywords(String keyword) {
        List<String> words = new ArrayList<>();
        if (keyword == null || keyword.isBlank()) {
            return words;
        }
        Set<String> unique = new LinkedHashSet<>();
        for (String part : keyword.split("[\\s,，;；、]+")) {
            String word = part.trim();
            if (!word.isEmpty()) {
                unique.add(word);
            }
        }
        words.addAll(unique);
        return words;
    }

    private static int countOccurrences(String text, String word) {
        if (text == null || word == null || word.isEmpty()) {
            return 0;
        }
        int count = 0;
        int index = 0;
        while ((index = text.indexOf(word, index)) >= 0) {
            count++;
            index += word.length();
        }
        return count;
    }

    private static List<Long> idsOf(Object raw) {
        List<Long> ids = new ArrayList<>();
        if (raw instanceof List<?> list) {
            for (Object item : list) {
                long id = longVal(item, 0);
                if (id > 0) {
                    ids.add(id);
                }
            }
        } else if (raw != null) {
            for (String part : String.valueOf(raw).split(",")) {
                long id = longVal(part, 0);
                if (id > 0) {
                    ids.add(id);
                }
            }
        }
        return ids;
    }

    private static int intVal(Object value, int fallback) {
        if (value == null) {
            return fallback;
        }
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private List<Map<String, Object>> providerList() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM dbo.connect_kb_embed_provider ORDER BY id");
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String baseUrl = str(row.get("base_url"));
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", row.get("id"));
            item.put("name", row.get("name"));
            item.put("protocol", protocolOf(baseUrl));
            item.put("baseUrl", baseUrl);
            item.put("apiKeyMasked", maskKey(str(row.get("api_key"))));
            item.put("model", row.get("model"));
            item.put("dimensions", row.get("dimension"));
            item.put("dimension", row.get("dimension"));
            item.put("createTime", row.get("create_time"));
            item.put("updateTime", row.get("update_time"));
            out.add(item);
        }
        return out;
    }

    private static String maskKey(String apiKey) {
        if (apiKey == null || apiKey.isBlank()) {
            return "";
        }
        String value = apiKey.trim();
        if (value.length() <= 4) {
            return "****";
        }
        return "****" + value.substring(value.length() - 4);
    }

    private static String embedEndpoint(String baseUrl) {
        String base = baseUrl.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        if (base.endsWith("/embeddings")) {
            return base;
        }
        if (base.endsWith("/v1")) {
            return base + "/embeddings";
        }
        return base + "/v1/embeddings";
    }

    private static int embeddingDimension(JsonNode root) {
        if (root == null) {
            return 0;
        }
        JsonNode data = root.path("data");
        if (data.isArray() && data.size() > 0) {
            JsonNode embedding = data.get(0).path("embedding");
            if (embedding.isArray()) {
                return embedding.size();
            }
        }
        JsonNode output = root.path("output").path("embeddings");
        if (output.isArray() && output.size() > 0) {
            JsonNode embedding = output.get(0).path("embedding");
            if (embedding.isArray()) {
                return embedding.size();
            }
        }
        JsonNode embeddings = root.path("embeddings");
        if (embeddings.isArray() && embeddings.size() > 0) {
            JsonNode first = embeddings.get(0);
            if (first.isArray()) {
                return first.size();
            }
            if (first.path("embedding").isArray()) {
                return first.path("embedding").size();
            }
        }
        return 0;
    }

    private static String excerpt(String body) {
        if (body == null) {
            return "";
        }
        String text = body.replaceAll("\\s+", " ").trim();
        return text.length() > 300 ? text.substring(0, 300) : text;
    }

    private static String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }

    /* ============================== 通用工具 ============================== */

    private List<Map<String, Object>> kbCards(boolean withRecent) {
        List<Map<String, Object>> kbs = jdbc.queryForList(
                "SELECT k.* FROM dbo.connect_kb k WHERE " + KB_ACTIVE + " ORDER BY k.id DESC");
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> kb : kbs) {
            long id = longVal(kb.get("id"), 0);
            Map<String, Object> dto = kbDto(id, withRecent);
            out.add(dto);
        }
        return out;
    }

    private Map<String, Object> kbDto(long id, boolean withRecent) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM dbo.connect_kb WHERE id = ?", id);
        Map<String, Object> dto = new LinkedHashMap<>();
        if (rows.isEmpty()) {
            return dto;
        }
        Map<String, Object> row = rows.get(0);
        long docCount = count("SELECT COUNT(1) FROM dbo.connect_kb_doc WHERE kb_id = ?", id);
        long chunkCount = count("SELECT COUNT(1) FROM dbo.connect_kb_chunk WHERE kb_id = ?", id);
        Object providerId = row.get("embed_provider_id");
        String protocol = "local";
        if (providerId != null) {
            List<Map<String, Object>> providers = jdbc.queryForList(
                    "SELECT base_url FROM dbo.connect_kb_embed_provider WHERE id = ?", providerId);
            if (!providers.isEmpty()) {
                protocol = protocolOf(str(providers.get(0).get("base_url")));
            } else {
                protocol = "openai";
            }
        }
        dto.put("id", id);
        dto.put("code", String.valueOf(id));
        dto.put("name", row.get("name"));
        dto.put("describe", row.get("description"));
        dto.put("description", row.get("description"));
        dto.put("icon", row.get("icon"));
        dto.put("docCount", docCount);
        dto.put("chunkCount", chunkCount);
        dto.put("embedProvider", protocol);
        dto.put("embedProviderId", providerId == null ? "" : providerId);
        dto.put("embedDim", row.get("embed_dim"));
        dto.put("embedStatus", 1);
        dto.put("createTime", row.get("create_time"));
        dto.put("updateTime", row.get("update_time"));
        if (withRecent) {
            List<Map<String, Object>> docs = jdbc.queryForList(
                    "SELECT TOP 5 id, title, update_time FROM dbo.connect_kb_doc WHERE kb_id = ? "
                            + "ORDER BY update_time DESC, id DESC", id);
            List<Map<String, Object>> recent = new ArrayList<>();
            for (Map<String, Object> doc : docs) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", doc.get("id"));
                item.put("title", doc.get("title"));
                item.put("t", doc.get("update_time"));
                item.put("updateTime", doc.get("update_time"));
                recent.add(item);
            }
            dto.put("recentDocs", recent);
        }
        return dto;
    }

    private Long resolveKbId(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        String text = code.trim();
        if (text.startsWith("kb_")) {
            text = text.substring(3);
        }
        long id = longVal(text, 0);
        if (id <= 0) {
            return null;
        }
        Long count = jdbc.queryForObject("SELECT COUNT(1) FROM dbo.connect_kb WHERE id = ?", Long.class, id);
        return count != null && count > 0 ? Long.valueOf(id) : null;
    }

    private long count(String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }

    private static String protocolOf(String baseUrl) {
        if (baseUrl == null) {
            return "openai";
        }
        String url = baseUrl.toLowerCase(Locale.ROOT);
        if (url.contains("compatible-mode")) {
            return "openai";
        }
        return url.contains("dashscope") ? "dashscope" : "openai";
    }

    private static AjaxResult success(Object data, String msg) {
        AjaxResult result = AjaxResult.success(data);
        if (msg != null) {
            result.put("msg", msg);
        }
        return result;
    }

    private static String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static long longVal(Object value, long fallback) {
        if (value == null) {
            return fallback;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static String extension(String name) {
        if (name == null) {
            return "";
        }
        int index = name.lastIndexOf('.');
        return index < 0 ? "" : name.substring(index + 1).toLowerCase(Locale.ROOT);
    }

    private static String baseName(String name) {
        if (name == null) {
            return "";
        }
        int index = name.lastIndexOf('.');
        return index <= 0 ? name : name.substring(0, index);
    }

    private static String safeName(String name) {
        String value = name == null || name.isBlank() ? "file" : name;
        value = value.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        return value.isEmpty() ? "file" : value;
    }
}
