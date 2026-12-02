package com.anyvcentrallink.server.web.legacy;

import com.anyvcentrallink.server.legacy.AjaxResult;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * C# 开放平台「平台 → 子产品 → 版本」配置页的旧接口兼容层。
 * <p>页面来自 {@code csharp/views/connect/platform/index.vue}，字段使用 camelCase
 * （orderNum / remark），这里与三张表的 snake_case 字段互转后返回三级树结构。</p>
 * <p>注意：{@code /connect/platform/options} 已由 {@link LegacyConnectConfigController}
 * 提供，为避免同路径重复映射导致启动失败，本类不再重复注册该方法。</p>
 */
@RestController
@RequiredArgsConstructor
public class LegacyConnectPlatformController {

    private final JdbcTemplate jdbc;

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final String DDL_PLATFORM =
            "IF OBJECT_ID(N'dbo.connect_platform', N'U') IS NULL "
                    + "CREATE TABLE dbo.connect_platform ("
                    + " id BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_connect_platform PRIMARY KEY,"
                    + " name NVARCHAR(255) NOT NULL,"
                    + " description NVARCHAR(1000) NULL,"
                    + " status NVARCHAR(16) NULL CONSTRAINT DF_connect_platform_status DEFAULT '0',"
                    + " [sort] INT NULL CONSTRAINT DF_connect_platform_sort DEFAULT 0,"
                    + " create_time NVARCHAR(32) NULL,"
                    + " update_time NVARCHAR(32) NULL)";

    private static final String DDL_SUB =
            "IF OBJECT_ID(N'dbo.connect_platform_sub', N'U') IS NULL "
                    + "CREATE TABLE dbo.connect_platform_sub ("
                    + " id BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_connect_platform_sub PRIMARY KEY,"
                    + " platform_id BIGINT NOT NULL,"
                    + " name NVARCHAR(255) NOT NULL,"
                    + " description NVARCHAR(1000) NULL,"
                    + " status NVARCHAR(16) NULL CONSTRAINT DF_connect_platform_sub_status DEFAULT '0',"
                    + " [sort] INT NULL CONSTRAINT DF_connect_platform_sub_sort DEFAULT 0,"
                    + " create_time NVARCHAR(32) NULL,"
                    + " update_time NVARCHAR(32) NULL)";

    private static final String DDL_VERSION =
            "IF OBJECT_ID(N'dbo.connect_platform_version', N'U') IS NULL "
                    + "CREATE TABLE dbo.connect_platform_version ("
                    + " id BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_connect_platform_version PRIMARY KEY,"
                    + " sub_id BIGINT NOT NULL,"
                    + " version NVARCHAR(64) NOT NULL,"
                    + " description NVARCHAR(1000) NULL,"
                    + " status NVARCHAR(16) NULL CONSTRAINT DF_connect_platform_version_status DEFAULT '0',"
                    + " [sort] INT NULL CONSTRAINT DF_connect_platform_version_sort DEFAULT 0,"
                    + " create_time NVARCHAR(32) NULL,"
                    + " update_time NVARCHAR(32) NULL)";

    @PostConstruct
    public void initTables() {
        jdbc.execute(DDL_PLATFORM);
        jdbc.execute(DDL_SUB);
        jdbc.execute(DDL_VERSION);
    }

    /* ============================ 查询 ============================ */

    @GetMapping("/connect/platform/list")
    public AjaxResult list() {
        List<Map<String, Object>> platformRows = jdbc.queryForList(
                "SELECT id, name, description AS remark, status, [sort] AS orderNum "
                        + "FROM dbo.connect_platform ORDER BY [sort], id");
        List<Map<String, Object>> subRows = jdbc.queryForList(
                "SELECT id, platform_id AS platformId, name, description AS remark, status, [sort] AS orderNum "
                        + "FROM dbo.connect_platform_sub ORDER BY [sort], id");
        List<Map<String, Object>> versionRows = jdbc.queryForList(
                "SELECT id, sub_id AS subId, version AS name, description AS remark, status, [sort] AS orderNum "
                        + "FROM dbo.connect_platform_version ORDER BY [sort], id");

        Map<Long, List<Map<String, Object>>> versionsBySub = new LinkedHashMap<>();
        for (Map<String, Object> row : versionRows) {
            long subId = longVal(row.get("subId"), 0);
            versionsBySub.computeIfAbsent(subId, key -> new ArrayList<>()).add(toVersionDto(row));
        }

        Map<Long, List<Map<String, Object>>> subsByPlatform = new LinkedHashMap<>();
        for (Map<String, Object> row : subRows) {
            long platformId = longVal(row.get("platformId"), 0);
            long subId = longVal(row.get("id"), 0);
            Map<String, Object> dto = toSubDto(row);
            dto.put("versions", versionsBySub.getOrDefault(subId, new ArrayList<>()));
            subsByPlatform.computeIfAbsent(platformId, key -> new ArrayList<>()).add(dto);
        }

        List<Map<String, Object>> platforms = new ArrayList<>();
        for (Map<String, Object> row : platformRows) {
            long id = longVal(row.get("id"), 0);
            Map<String, Object> dto = toPlatformDto(row);
            dto.put("children", subsByPlatform.getOrDefault(id, new ArrayList<>()));
            platforms.add(dto);
        }
        return AjaxResult.success(platforms);
    }

    /* ============================ 平台 ============================ */

    @PostMapping("/connect/platform/addPlatform")
    public AjaxResult addPlatform(@RequestBody Map<String, Object> body) {
        return savePlatform(body, 0);
    }

    @PostMapping("/connect/platform/editPlatform")
    public AjaxResult editPlatform(@RequestBody Map<String, Object> body) {
        return savePlatform(body, longVal(body.get("id"), 0));
    }

    @PostMapping("/connect/platform/removePlatform")
    public AjaxResult removePlatform(@RequestBody Map<String, Object> body) {
        long id = longVal(body.get("id"), 0);
        if (id <= 0) {
            return AjaxResult.error("平台 ID 为空");
        }
        jdbc.update("DELETE FROM dbo.connect_platform_version "
                + "WHERE sub_id IN (SELECT id FROM dbo.connect_platform_sub WHERE platform_id = ?)", id);
        jdbc.update("DELETE FROM dbo.connect_platform_sub WHERE platform_id = ?", id);
        jdbc.update("DELETE FROM dbo.connect_platform WHERE id = ?", id);
        return AjaxResult.success();
    }

    /* ============================ 子产品 ============================ */

    @PostMapping("/connect/platform/addSub")
    public AjaxResult addSub(@RequestBody Map<String, Object> body) {
        return saveSub(body, 0);
    }

    @PostMapping("/connect/platform/editSub")
    public AjaxResult editSub(@RequestBody Map<String, Object> body) {
        return saveSub(body, longVal(body.get("id"), 0));
    }

    @PostMapping("/connect/platform/removeSub")
    public AjaxResult removeSub(@RequestBody Map<String, Object> body) {
        long id = longVal(body.get("id"), 0);
        if (id <= 0) {
            return AjaxResult.error("子产品 ID 为空");
        }
        jdbc.update("DELETE FROM dbo.connect_platform_version WHERE sub_id = ?", id);
        jdbc.update("DELETE FROM dbo.connect_platform_sub WHERE id = ?", id);
        return AjaxResult.success();
    }

    /* ============================ 版本 ============================ */

    @PostMapping("/connect/platform/addVersion")
    public AjaxResult addVersion(@RequestBody Map<String, Object> body) {
        return saveVersion(body, 0);
    }

    @PostMapping("/connect/platform/editVersion")
    public AjaxResult editVersion(@RequestBody Map<String, Object> body) {
        return saveVersion(body, longVal(body.get("id"), 0));
    }

    @PostMapping("/connect/platform/removeVersion")
    public AjaxResult removeVersion(@RequestBody Map<String, Object> body) {
        long id = longVal(body.get("id"), 0);
        if (id <= 0) {
            return AjaxResult.error("版本 ID 为空");
        }
        jdbc.update("DELETE FROM dbo.connect_platform_version WHERE id = ?", id);
        return AjaxResult.success();
    }

    /* ============================ 内部方法 ============================ */

    private AjaxResult savePlatform(Map<String, Object> body, long id) {
        String name = trimToNull(body.get("name"));
        if (name == null) {
            return AjaxResult.error("平台名称不能为空");
        }
        String now = now();
        if (id <= 0) {
            jdbc.update("INSERT INTO dbo.connect_platform (name, description, status, [sort], create_time, update_time) "
                            + "VALUES (?, ?, ?, ?, ?, ?)",
                    name, str(body.get("remark")), statusString(body.get("status")),
                    intVal(body.get("orderNum"), 0), now, now);
        } else {
            jdbc.update("UPDATE dbo.connect_platform SET name = ?, description = ?, status = ?, [sort] = ?, "
                            + "update_time = ? WHERE id = ?",
                    name, str(body.get("remark")), statusString(body.get("status")),
                    intVal(body.get("orderNum"), 0), now, id);
        }
        return AjaxResult.success();
    }

    private AjaxResult saveSub(Map<String, Object> body, long id) {
        String name = trimToNull(body.get("name"));
        if (name == null) {
            return AjaxResult.error("子产品名称不能为空");
        }
        long platformId = longVal(body.get("platformId"), 0);
        if (id <= 0) {
            if (platformId <= 0) {
                return AjaxResult.error("所属平台为空");
            }
            String now = now();
            jdbc.update("INSERT INTO dbo.connect_platform_sub "
                            + "(platform_id, name, description, status, [sort], create_time, update_time) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?)",
                    platformId, name, str(body.get("remark")), statusString(body.get("status")),
                    intVal(body.get("orderNum"), 0), now, now);
        } else {
            String now = now();
            if (platformId > 0) {
                jdbc.update("UPDATE dbo.connect_platform_sub SET platform_id = ?, name = ?, description = ?, "
                                + "status = ?, [sort] = ?, update_time = ? WHERE id = ?",
                        platformId, name, str(body.get("remark")), statusString(body.get("status")),
                        intVal(body.get("orderNum"), 0), now, id);
            } else {
                jdbc.update("UPDATE dbo.connect_platform_sub SET name = ?, description = ?, status = ?, "
                                + "[sort] = ?, update_time = ? WHERE id = ?",
                        name, str(body.get("remark")), statusString(body.get("status")),
                        intVal(body.get("orderNum"), 0), now, id);
            }
        }
        return AjaxResult.success();
    }

    private AjaxResult saveVersion(Map<String, Object> body, long id) {
        String name = trimToNull(body.get("name"));
        if (name == null) {
            return AjaxResult.error("版本名称不能为空");
        }
        long subId = longVal(body.get("subProductId"), 0);
        if (id <= 0) {
            if (subId <= 0) {
                return AjaxResult.error("所属子产品为空");
            }
            String now = now();
            jdbc.update("INSERT INTO dbo.connect_platform_version "
                            + "(sub_id, version, description, status, [sort], create_time, update_time) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?)",
                    subId, name, str(body.get("remark")), statusString(body.get("status")),
                    intVal(body.get("orderNum"), 0), now, now);
        } else {
            String now = now();
            if (subId > 0) {
                jdbc.update("UPDATE dbo.connect_platform_version SET sub_id = ?, version = ?, description = ?, "
                                + "status = ?, [sort] = ?, update_time = ? WHERE id = ?",
                        subId, name, str(body.get("remark")), statusString(body.get("status")),
                        intVal(body.get("orderNum"), 0), now, id);
            } else {
                jdbc.update("UPDATE dbo.connect_platform_version SET version = ?, description = ?, status = ?, "
                                + "[sort] = ?, update_time = ? WHERE id = ?",
                        name, str(body.get("remark")), statusString(body.get("status")),
                        intVal(body.get("orderNum"), 0), now, id);
            }
        }
        return AjaxResult.success();
    }

    private Map<String, Object> toPlatformDto(Map<String, Object> row) {
        Map<String, Object> dto = new LinkedHashMap<>();
        dto.put("id", longVal(row.get("id"), 0));
        dto.put("name", str(row.get("name")));
        dto.put("orderNum", intVal(row.get("orderNum"), 0));
        dto.put("status", intVal(row.get("status"), 0));
        dto.put("remark", str(row.get("remark")));
        return dto;
    }

    private Map<String, Object> toSubDto(Map<String, Object> row) {
        Map<String, Object> dto = new LinkedHashMap<>();
        dto.put("id", longVal(row.get("id"), 0));
        dto.put("platformId", longVal(row.get("platformId"), 0));
        dto.put("name", str(row.get("name")));
        dto.put("orderNum", intVal(row.get("orderNum"), 0));
        dto.put("status", intVal(row.get("status"), 0));
        dto.put("remark", str(row.get("remark")));
        return dto;
    }

    private Map<String, Object> toVersionDto(Map<String, Object> row) {
        Map<String, Object> dto = new LinkedHashMap<>();
        dto.put("id", longVal(row.get("id"), 0));
        dto.put("subId", longVal(row.get("subId"), 0));
        dto.put("name", str(row.get("name")));
        dto.put("orderNum", intVal(row.get("orderNum"), 0));
        dto.put("status", intVal(row.get("status"), 0));
        dto.put("remark", str(row.get("remark")));
        return dto;
    }

    private static String now() {
        return LocalDateTime.now().format(TS);
    }

    private static String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static String trimToNull(Object value) {
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : text;
    }

    private static String statusString(Object value) {
        return String.valueOf(intVal(value, 0));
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
}
