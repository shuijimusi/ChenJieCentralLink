package com.ruoyi.web.controller.tool;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSetMetaData;
import java.sql.Timestamp;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.ruoyi.common.constant.GenConstants;
import com.ruoyi.common.constant.HttpStatus;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;

/**
 * 代码生成 操作处理（若依 /tool/gen 后端实现，SQL Server + JdbcTemplate）。
 *
 * @author ruoyi
 */
@RestController("rySysGenController")
@RequestMapping("/tool/gen")
public class SysGenController
{
    private static final Logger log = LoggerFactory.getLogger(SysGenController.class);

    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final JdbcTemplate jdbc;

    private static final String GEN_TABLE_SELECT = "SELECT table_id AS tableId, table_name AS tableName, "
            + "table_comment AS tableComment, class_name AS className, tpl_category AS tplCategory, "
            + "package_name AS packageName, module_name AS moduleName, business_name AS businessName, "
            + "function_name AS functionName, function_author AS functionAuthor, gen_type AS genType, "
            + "gen_path AS genPath, create_by AS createBy, create_time AS createTime, update_by AS updateBy, "
            + "update_time AS updateTime, remark FROM dbo.gen_table";

    private static final String GEN_COLUMN_SELECT = "SELECT column_id AS columnId, table_id AS tableId, "
            + "column_name AS columnName, column_comment AS columnComment, column_type AS columnType, "
            + "java_type AS javaType, java_field AS javaField, is_pk AS isPk, is_increment AS isIncrement, "
            + "is_required AS isRequired, is_insert AS isInsert, is_edit AS isEdit, is_list AS isList, "
            + "is_query AS isQuery, query_type AS queryType, html_type AS htmlType, dict_type AS dictType, "
            + "sort AS sort, create_by AS createBy, create_time AS createTime, update_by AS updateBy, "
            + "update_time AS updateTime FROM dbo.gen_table_column";

    private static final String CREATE_GEN_TABLE = "IF OBJECT_ID('dbo.gen_table') IS NULL BEGIN "
            + "CREATE TABLE dbo.gen_table ("
            + "table_id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY, "
            + "table_name NVARCHAR(200) NOT NULL, "
            + "table_comment NVARCHAR(500) NULL, "
            + "class_name NVARCHAR(200) NULL, "
            + "tpl_category NVARCHAR(50) NULL DEFAULT 'crud', "
            + "package_name NVARCHAR(255) NULL DEFAULT 'com.ruoyi.system', "
            + "module_name NVARCHAR(100) NULL, "
            + "business_name NVARCHAR(100) NULL, "
            + "function_name NVARCHAR(200) NULL, "
            + "function_author NVARCHAR(100) NULL, "
            + "gen_type NVARCHAR(10) NULL DEFAULT '0', "
            + "gen_path NVARCHAR(255) NULL DEFAULT '/', "
            + "create_by NVARCHAR(64) NULL, "
            + "create_time DATETIME NULL, "
            + "update_by NVARCHAR(64) NULL, "
            + "update_time DATETIME NULL, "
            + "remark NVARCHAR(500) NULL"
            + ") END";

    private static final String CREATE_GEN_TABLE_COLUMN = "IF OBJECT_ID('dbo.gen_table_column') IS NULL BEGIN "
            + "CREATE TABLE dbo.gen_table_column ("
            + "column_id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY, "
            + "table_id BIGINT NULL, "
            + "column_name NVARCHAR(200) NULL, "
            + "column_comment NVARCHAR(500) NULL, "
            + "column_type NVARCHAR(100) NULL, "
            + "java_type NVARCHAR(50) NULL, "
            + "java_field NVARCHAR(200) NULL, "
            + "is_pk CHAR(1) NULL DEFAULT '0', "
            + "is_increment CHAR(1) NULL DEFAULT '0', "
            + "is_required CHAR(1) NULL DEFAULT '0', "
            + "is_insert CHAR(1) NULL DEFAULT '0', "
            + "is_edit CHAR(1) NULL DEFAULT '0', "
            + "is_list CHAR(1) NULL DEFAULT '0', "
            + "is_query CHAR(1) NULL DEFAULT '0', "
            + "query_type NVARCHAR(20) NULL DEFAULT 'EQ', "
            + "html_type NVARCHAR(50) NULL, "
            + "dict_type NVARCHAR(200) NULL, "
            + "sort INT NULL, "
            + "create_by NVARCHAR(64) NULL, "
            + "create_time DATETIME NULL, "
            + "update_by NVARCHAR(64) NULL, "
            + "update_time DATETIME NULL"
            + ") END";

    public SysGenController(JdbcTemplate jdbc)
    {
        this.jdbc = jdbc;
    }

    /**
     * 启动时幂等创建代码生成元数据表。
     */
    @PostConstruct
    public void initTables()
    {
        jdbc.execute(CREATE_GEN_TABLE);
        jdbc.execute(CREATE_GEN_TABLE_COLUMN);
    }

    /**
     * 查询生成表数据。
     */
    @GetMapping("/list")
    public TableDataInfo list(@RequestParam(value = "pageNum", defaultValue = "1") Integer pageNum,
            @RequestParam(value = "pageSize", defaultValue = "10") Integer pageSize,
            @RequestParam(value = "tableName", required = false) String tableName,
            @RequestParam(value = "tableComment", required = false) String tableComment,
            @RequestParam(value = "orderByColumn", required = false) String orderByColumn,
            @RequestParam(value = "isAsc", required = false) String isAsc)
    {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (StringUtils.isNotEmpty(tableName))
        {
            where.append(" AND table_name LIKE ?");
            args.add("%" + tableName.trim() + "%");
        }
        if (StringUtils.isNotEmpty(tableComment))
        {
            where.append(" AND table_comment LIKE ?");
            args.add("%" + tableComment.trim() + "%");
        }
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM dbo.gen_table" + where, Long.class, args.toArray());

        int page = pageNum == null || pageNum < 1 ? 1 : pageNum;
        int size = pageSize == null || pageSize < 1 ? 10 : pageSize;
        int offset = (page - 1) * size;

        String orderColumn = resolveOrderColumn(orderByColumn);
        String direction = resolveDirection(orderByColumn, isAsc);
        List<Object> queryArgs = new ArrayList<>(args);
        queryArgs.add(offset);
        queryArgs.add(size);
        String sql = GEN_TABLE_SELECT + where + " ORDER BY " + orderColumn + " " + direction
                + " OFFSET ? ROWS FETCH NEXT ? ROWS ONLY";
        List<Map<String, Object>> rows = queryRows(sql, queryArgs.toArray());
        return dataTable(rows, total == null ? 0L : total);
    }

    /**
     * 查询数据库表列表（未导入 gen_table 的物理表）。
     */
    @GetMapping("/db/list")
    public TableDataInfo dbList(@RequestParam(value = "pageNum", defaultValue = "1") Integer pageNum,
            @RequestParam(value = "pageSize", defaultValue = "10") Integer pageSize,
            @RequestParam(value = "tableName", required = false) String tableName,
            @RequestParam(value = "tableComment", required = false) String tableComment)
    {
        StringBuilder where = new StringBuilder(" WHERE t.TABLE_TYPE = 'BASE TABLE' AND t.TABLE_SCHEMA = 'dbo'"
                + " AND t.TABLE_NAME NOT LIKE 'gen[_]%'");
        List<Object> args = new ArrayList<>();
        if (StringUtils.isNotEmpty(tableName))
        {
            where.append(" AND t.TABLE_NAME LIKE ?");
            args.add("%" + tableName.trim() + "%");
        }
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES t" + where,
                Long.class, args.toArray());

        int page = pageNum == null || pageNum < 1 ? 1 : pageNum;
        int size = pageSize == null || pageSize < 1 ? 10 : pageSize;
        int offset = (page - 1) * size;

        List<Object> queryArgs = new ArrayList<>(args);
        queryArgs.add(offset);
        queryArgs.add(size);
        String sql = "SELECT t.TABLE_NAME AS tableName, '' AS tableComment, st.create_date AS createTime, "
                + "st.modify_date AS updateTime FROM INFORMATION_SCHEMA.TABLES t "
                + "LEFT JOIN sys.tables st ON st.name = t.TABLE_NAME "
                + "AND st.schema_id = SCHEMA_ID(t.TABLE_SCHEMA)"
                + where + " ORDER BY t.TABLE_NAME ASC OFFSET ? ROWS FETCH NEXT ? ROWS ONLY";
        List<Map<String, Object>> rows = queryRows(sql, queryArgs.toArray());
        return dataTable(rows, total == null ? 0L : total);
    }

    /**
     * 查询表详细信息（info + rows）。
     */
    @GetMapping("/{tableId}")
    public AjaxResult getInfo(@PathVariable("tableId") Long tableId)
    {
        List<Map<String, Object>> tables = queryRows(GEN_TABLE_SELECT + " WHERE table_id = ?", tableId);
        if (tables.isEmpty())
        {
            return AjaxResult.error("表信息不存在");
        }
        Map<String, Object> info = tables.get(0);
        List<Map<String, Object>> rows = queryRows(
                GEN_COLUMN_SELECT + " WHERE table_id = ? ORDER BY sort ASC, column_id ASC", tableId);
        info.put("columns", rows);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("info", info);
        data.put("rows", rows);
        data.put("tables", new ArrayList<>());
        return AjaxResult.success(data);
    }

    /**
     * 修改代码生成信息。
     */
    @PutMapping
    public AjaxResult edit(@RequestBody Map<String, Object> body)
    {
        Map<String, Object> info = asMap(body.get("info"));
        boolean flatBody = info == null;
        if (flatBody)
        {
            info = body;
        }
        List<Map<String, Object>> rows = asList(body.containsKey("rows") ? body.get("rows") : body.get("columns"));
        Long tableId = toLong(info.get("tableId"));
        if (tableId == null)
        {
            return AjaxResult.error("缺少表编号");
        }
        String user = currentUser();
        jdbc.update("UPDATE dbo.gen_table SET table_name = ?, table_comment = ?, class_name = ?, "
                + "tpl_category = ?, package_name = ?, module_name = ?, business_name = ?, function_name = ?, "
                + "function_author = ?, gen_type = ?, gen_path = ?, remark = ?, update_by = ?, update_time = GETDATE() "
                + "WHERE table_id = ?",
                strVal(info, "tableName"), strVal(info, "tableComment"), strVal(info, "className"),
                defaultStr(info, "tplCategory", GenConstants.TPL_CRUD),
                defaultStr(info, "packageName", "com.ruoyi.system"), strVal(info, "moduleName"),
                strVal(info, "businessName"), strVal(info, "functionName"), strVal(info, "functionAuthor"),
                defaultStr(info, "genType", "0"), defaultStr(info, "genPath", "/"), strVal(info, "remark"),
                user, tableId);
        if (rows != null)
        {
            jdbc.update("DELETE FROM dbo.gen_table_column WHERE table_id = ?", tableId);
            for (Map<String, Object> column : rows)
            {
                insertColumn(tableId, column);
            }
        }
        return AjaxResult.success();
    }

    /**
     * 导入数据表。
     */
    @PostMapping("/importTable")
    public AjaxResult importTable(@RequestParam(value = "tables", required = false) String tables)
    {
        if (StringUtils.isEmpty(tables))
        {
            return AjaxResult.error("请选择要导入的表");
        }
        String user = currentUser();
        for (String item : tables.split(","))
        {
            String tableName = item == null ? "" : item.trim();
            if (StringUtils.isEmpty(tableName))
            {
                continue;
            }
            Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM dbo.gen_table WHERE table_name = ?",
                    Integer.class, tableName);
            if (count != null && count > 0)
            {
                continue;
            }
            List<Map<String, Object>> physical = queryRows(
                    "SELECT TABLE_NAME AS tableName FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_TYPE = 'BASE TABLE' "
                            + "AND TABLE_SCHEMA = 'dbo' AND TABLE_NAME = ?", tableName);
            if (physical.isEmpty())
            {
                continue;
            }
            String tableComment = loadTableComment(tableName);
            String className = GenUtils.toClassName(tableName);
            Map<String, Object> info = new LinkedHashMap<>();
            info.put("tableName", tableName);
            info.put("tableComment", tableComment);
            info.put("className", className);
            info.put("tplCategory", GenConstants.TPL_CRUD);
            info.put("packageName", "com.ruoyi.system");
            info.put("moduleName", GenUtils.moduleName(tableName));
            info.put("businessName", GenUtils.businessName(className));
            info.put("functionName", StringUtils.isEmpty(tableComment) ? tableName : tableComment);
            info.put("functionAuthor", user);
            info.put("genType", "0");
            info.put("genPath", "/");
            info.put("remark", "");
            Long tableId = insertGenTable(info, user);
            List<Map<String, Object>> columns = buildColumnMeta(tableName);
            for (Map<String, Object> column : columns)
            {
                insertColumn(tableId, column, user);
            }
        }
        return AjaxResult.success("导入成功");
    }

    /**
     * 创建表（仅允许 CREATE TABLE 语句）。
     */
    @PostMapping("/createTable")
    public AjaxResult createTable(@RequestParam(value = "sql", required = false) String sql)
    {
        if (StringUtils.isEmpty(sql))
        {
            return AjaxResult.error("建表语句不能为空");
        }
        String trimmed = sql.trim();
        String upper = trimmed.toUpperCase(Locale.ROOT);
        if (!upper.startsWith("CREATE TABLE"))
        {
            return AjaxResult.error("仅允许执行 CREATE TABLE 语句");
        }
        if (upper.contains("DROP ") || upper.contains("TRUNCATE ") || upper.contains("EXEC ")
                || upper.contains("XP_"))
        {
            return AjaxResult.error("建表语句包含非法关键字");
        }
        try
        {
            jdbc.execute(trimmed);
            return AjaxResult.success("创建成功");
        }
        catch (Exception ex)
        {
            log.error("创建表失败", ex);
            return AjaxResult.error(ex.getMessage());
        }
    }

    /**
     * 预览生成代码。
     */
    @GetMapping("/preview/{tableId}")
    public AjaxResult preview(@PathVariable("tableId") Long tableId)
    {
        List<Map<String, Object>> tables = queryRows(GEN_TABLE_SELECT + " WHERE table_id = ?", tableId);
        if (tables.isEmpty())
        {
            return AjaxResult.error("表信息不存在");
        }
        List<Map<String, Object>> columns = queryRows(
                GEN_COLUMN_SELECT + " WHERE table_id = ? ORDER BY sort ASC, column_id ASC", tableId);
        return AjaxResult.success(GenTemplateRenderer.render(tables.get(0), columns));
    }

    /**
     * 生成代码（单表 zip）。
     */
    @GetMapping("/genCode/{tableName}")
    public void genCode(@PathVariable("tableName") String tableName, HttpServletResponse response)
    {
        List<String> names = new ArrayList<>();
        names.add(tableName);
        writeZip(response, names);
    }

    /**
     * 批量生成代码（zip）。
     */
    @GetMapping("/batchGenCode")
    public void batchGenCode(@RequestParam(value = "tables", required = false) String tables,
            HttpServletResponse response)
    {
        List<String> names = new ArrayList<>();
        if (StringUtils.isNotEmpty(tables))
        {
            for (String item : tables.split(","))
            {
                if (StringUtils.isNotEmpty(item))
                {
                    names.add(item.trim());
                }
            }
        }
        writeZip(response, names);
    }

    /**
     * 同步数据库表结构。
     */
    @GetMapping("/synchDb/{tableName}")
    public AjaxResult synchDb(@PathVariable("tableName") String tableName)
    {
        List<Map<String, Object>> tables = queryRows(GEN_TABLE_SELECT + " WHERE table_name = ?", tableName);
        if (tables.isEmpty())
        {
            return AjaxResult.error("表信息不存在");
        }
        Long tableId = toLong(tables.get(0).get("tableId"));
        List<Map<String, Object>> existing = queryRows(
                GEN_COLUMN_SELECT + " WHERE table_id = ? ORDER BY sort ASC, column_id ASC", tableId);
        Map<String, Long> existingIds = new LinkedHashMap<>();
        for (Map<String, Object> column : existing)
        {
            existingIds.put(strVal(column, "columnName").toLowerCase(Locale.ROOT), toLong(column.get("columnId")));
        }
        List<Map<String, Object>> fresh = buildColumnMeta(tableName);
        Set<String> freshNames = new LinkedHashSet<>();
        String user = currentUser();
        for (Map<String, Object> column : fresh)
        {
            String columnName = strVal(column, "columnName");
            String key = columnName.toLowerCase(Locale.ROOT);
            freshNames.add(key);
            Long columnId = existingIds.get(key);
            if (columnId != null)
            {
                jdbc.update("UPDATE dbo.gen_table_column SET column_comment = ?, column_type = ?, java_type = ?, "
                        + "java_field = ?, is_pk = ?, is_increment = ?, update_by = ?, update_time = GETDATE() "
                        + "WHERE column_id = ?",
                        strVal(column, "columnComment"), strVal(column, "columnType"), strVal(column, "javaType"),
                        strVal(column, "javaField"), strVal(column, "isPk"), strVal(column, "isIncrement"),
                        user, columnId);
            }
            else
            {
                insertColumn(tableId, column, user);
            }
        }
        for (Map<String, Object> column : existing)
        {
            String key = strVal(column, "columnName").toLowerCase(Locale.ROOT);
            if (!freshNames.contains(key))
            {
                jdbc.update("DELETE FROM dbo.gen_table_column WHERE column_id = ?", toLong(column.get("columnId")));
            }
        }
        jdbc.update("UPDATE dbo.gen_table SET update_by = ?, update_time = GETDATE() WHERE table_id = ?", user, tableId);
        return AjaxResult.success();
    }

    /**
     * 删除生成表数据（支持逗号分隔多个编号）。
     */
    @DeleteMapping("/{tableIds}")
    public AjaxResult remove(@PathVariable("tableIds") String tableIds)
    {
        List<Long> ids = new ArrayList<>();
        if (StringUtils.isNotEmpty(tableIds))
        {
            for (String item : tableIds.split(","))
            {
                Long id = toLong(item);
                if (id != null)
                {
                    ids.add(id);
                }
            }
        }
        if (ids.isEmpty())
        {
            return AjaxResult.error("缺少表编号");
        }
        StringBuilder placeholders = new StringBuilder();
        for (int i = 0; i < ids.size(); i++)
        {
            if (i > 0)
            {
                placeholders.append(",");
            }
            placeholders.append("?");
        }
        Object[] args = ids.toArray();
        jdbc.update("DELETE FROM dbo.gen_table_column WHERE table_id IN (" + placeholders + ")", args);
        jdbc.update("DELETE FROM dbo.gen_table WHERE table_id IN (" + placeholders + ")", args);
        return AjaxResult.success();
    }

    // ------------------------------------------------------------------
    // 内部工具方法
    // ------------------------------------------------------------------

    private Long insertGenTable(Map<String, Object> info, String user)
    {
        String sql = "INSERT INTO dbo.gen_table (table_name, table_comment, class_name, tpl_category, "
                + "package_name, module_name, business_name, function_name, function_author, gen_type, gen_path, "
                + "create_by, create_time, remark) OUTPUT INSERTED.table_id "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, GETDATE(), ?)";
        return jdbc.queryForObject(sql, Long.class,
                strVal(info, "tableName"), strVal(info, "tableComment"), strVal(info, "className"),
                defaultStr(info, "tplCategory", GenConstants.TPL_CRUD),
                defaultStr(info, "packageName", "com.ruoyi.system"), strVal(info, "moduleName"),
                strVal(info, "businessName"), strVal(info, "functionName"), strVal(info, "functionAuthor"),
                defaultStr(info, "genType", "0"), defaultStr(info, "genPath", "/"), user,
                strVal(info, "remark"));
    }

    private void insertColumn(Long tableId, Map<String, Object> column)
    {
        insertColumn(tableId, column, currentUser());
    }

    private void insertColumn(Long tableId, Map<String, Object> column, String user)
    {
        jdbc.update("INSERT INTO dbo.gen_table_column (table_id, column_name, column_comment, column_type, "
                + "java_type, java_field, is_pk, is_increment, is_required, is_insert, is_edit, is_list, "
                + "is_query, query_type, html_type, dict_type, sort, create_by, create_time) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, GETDATE())",
                tableId, strVal(column, "columnName"), strVal(column, "columnComment"),
                strVal(column, "columnType"), strVal(column, "javaType"), strVal(column, "javaField"),
                defaultStr(column, "isPk", "0"), defaultStr(column, "isIncrement", "0"),
                defaultStr(column, "isRequired", "0"), defaultStr(column, "isInsert", "1"),
                defaultStr(column, "isEdit", "1"), defaultStr(column, "isList", "1"),
                defaultStr(column, "isQuery", "0"), defaultStr(column, "queryType", GenConstants.QUERY_EQ),
                strVal(column, "htmlType"), strVal(column, "dictType"), toLong(column.get("sort")), user);
    }

    /**
     * 读取物理表列元数据，并推断 Java 类型、字段名、主键、自增等。
     */
    private List<Map<String, Object>> buildColumnMeta(String tableName)
    {
        List<Map<String, Object>> dbColumns = jdbc.query(
                "SELECT COLUMN_NAME AS columnName, DATA_TYPE AS dataType, CHARACTER_MAXIMUM_LENGTH AS maxLength, "
                        + "IS_NULLABLE AS nullable, ORDINAL_POSITION AS ordinal FROM INFORMATION_SCHEMA.COLUMNS "
                        + "WHERE TABLE_NAME = ? AND TABLE_SCHEMA = 'dbo' ORDER BY ORDINAL_POSITION",
                (rs, rowNum) -> {
                    Map<String, Object> map = new LinkedHashMap<>();
                    map.put("columnName", rs.getString(1));
                    map.put("dataType", rs.getString(2));
                    long maxLength = rs.getLong(3);
                    map.put("maxLength", rs.wasNull() ? 0L : maxLength);
                    map.put("nullable", rs.getString(4));
                    map.put("ordinal", rs.getInt(5));
                    return map;
                }, tableName);

        Set<String> pkColumns = loadPkColumns(tableName);
        Set<String> identityColumns = loadIdentityColumns(tableName);
        Map<String, String> comments = loadColumnComments(tableName);

        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> dbColumn : dbColumns)
        {
            String columnName = strVal(dbColumn, "columnName");
            String dataType = strVal(dbColumn, "dataType");
            Long maxLengthValue = toLong(dbColumn.get("maxLength"));
            long maxLength = maxLengthValue == null ? 0L : maxLengthValue;
            String javaType = GenUtils.javaType(dataType);
            boolean isPk = containsIgnoreCase(pkColumns, columnName);
            boolean isIncrement = containsIgnoreCase(identityColumns, columnName);
            Map<String, Object> column = new LinkedHashMap<>();
            column.put("columnName", columnName);
            column.put("columnComment", comments.getOrDefault(columnName, ""));
            column.put("columnType", displayType(dataType, maxLength));
            column.put("javaType", javaType);
            column.put("javaField", GenUtils.toField(columnName));
            column.put("isPk", isPk ? "1" : "0");
            column.put("isIncrement", isIncrement ? "1" : "0");
            column.put("isRequired", "NO".equalsIgnoreCase(strVal(dbColumn, "nullable")) ? "1" : "0");
            column.put("isInsert", isIncrement ? "0" : "1");
            column.put("isEdit", isPk || GenUtils.contains(GenConstants.COLUMNNAME_NOT_EDIT, columnName) ? "0" : "1");
            column.put("isList", GenUtils.contains(GenConstants.COLUMNNAME_NOT_LIST, columnName) ? "0" : "1");
            column.put("isQuery", GenUtils.contains(GenConstants.COLUMNNAME_NOT_QUERY, columnName) ? "0" : "1");
            column.put("queryType", GenConstants.QUERY_EQ);
            column.put("htmlType", GenUtils.htmlType(dataType, javaType));
            column.put("dictType", "");
            column.put("sort", dbColumn.get("ordinal"));
            result.add(column);
        }
        return result;
    }

    private String displayType(String dataType, long maxLength)
    {
        String type = dataType == null ? "" : dataType.toLowerCase(Locale.ROOT);
        if (maxLength > 0 && (type.contains("char") || type.contains("binary")))
        {
            return dataType + "(" + maxLength + ")";
        }
        return dataType;
    }

    private Set<String> loadPkColumns(String tableName)
    {
        Set<String> result = new LinkedHashSet<>();
        List<String> names = jdbc.queryForList("SELECT kcu.COLUMN_NAME AS columnName "
                + "FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc "
                + "JOIN INFORMATION_SCHEMA.KEY_COLUMN_USAGE kcu ON tc.CONSTRAINT_NAME = kcu.CONSTRAINT_NAME "
                + "AND tc.TABLE_NAME = kcu.TABLE_NAME AND tc.CONSTRAINT_SCHEMA = kcu.CONSTRAINT_SCHEMA "
                + "WHERE tc.TABLE_NAME = ? AND tc.CONSTRAINT_TYPE = 'PRIMARY KEY'", String.class, tableName);
        result.addAll(names);
        return result;
    }

    private Set<String> loadIdentityColumns(String tableName)
    {
        Set<String> result = new LinkedHashSet<>();
        List<String> names = jdbc.queryForList(
                "SELECT name FROM sys.identity_columns WHERE object_id = OBJECT_ID(?)", String.class,
                "dbo." + tableName);
        result.addAll(names);
        return result;
    }

    private String loadTableComment(String tableName)
    {
        List<String> values = jdbc.queryForList("SELECT CAST(ep.value AS NVARCHAR(500)) AS comment "
                + "FROM sys.extended_properties ep JOIN sys.tables t ON t.object_id = ep.major_id "
                + "WHERE t.name = ? AND SCHEMA_NAME(t.schema_id) = 'dbo' AND ep.minor_id = 0 "
                + "AND ep.name = 'MS_Description'", String.class, tableName);
        return values.isEmpty() || values.get(0) == null ? "" : values.get(0);
    }

    private Map<String, String> loadColumnComments(String tableName)
    {
        Map<String, String> result = new LinkedHashMap<>();
        List<Map<String, Object>> rows = queryRows(
                "SELECT c.name AS columnName, CAST(ep.value AS NVARCHAR(500)) AS comment "
                        + "FROM sys.extended_properties ep JOIN sys.tables t ON t.object_id = ep.major_id "
                        + "JOIN sys.columns c ON c.object_id = t.object_id AND c.column_id = ep.minor_id "
                        + "WHERE t.name = ? AND SCHEMA_NAME(t.schema_id) = 'dbo' AND ep.name = 'MS_Description'",
                tableName);
        for (Map<String, Object> row : rows)
        {
            result.put(strVal(row, "columnName"), strVal(row, "comment"));
        }
        return result;
    }

    private void writeZip(HttpServletResponse response, List<String> tableNames)
    {
        try
        {
        List<Map<String, Object>> resolved = new ArrayList<>();
        List<List<Map<String, Object>>> resolvedColumns = new ArrayList<>();
        for (String name : tableNames)
        {
            if (StringUtils.isEmpty(name))
            {
                continue;
            }
            List<Map<String, Object>> tables = queryRows(GEN_TABLE_SELECT + " WHERE table_name = ?", name.trim());
            if (tables.isEmpty())
            {
                continue;
            }
            resolved.add(tables.get(0));
            resolvedColumns.add(queryRows(GEN_COLUMN_SELECT
                    + " WHERE table_id = ? ORDER BY sort ASC, column_id ASC", toLong(tables.get(0).get("tableId"))));
        }
        if (resolved.isEmpty())
        {
            writeError(response, "未找到可生成的表");
            return;
        }
            response.reset();
            response.setContentType("application/octet-stream");
            response.setCharacterEncoding("UTF-8");
            response.setHeader("Content-Disposition", "attachment;filename=\"ruoyi.zip\"");
            OutputStream output = response.getOutputStream();
            ZipOutputStream zip = new ZipOutputStream(output, StandardCharsets.UTF_8);
            for (int i = 0; i < resolved.size(); i++)
            {
                Map<String, Object> info = resolved.get(i);
                String folder = strVal(info, "businessName");
                if (StringUtils.isEmpty(folder))
                {
                    folder = strVal(info, "className");
                }
                if (StringUtils.isEmpty(folder))
                {
                    folder = strVal(info, "tableName");
                }
                if (StringUtils.isEmpty(folder))
                {
                    folder = "gen";
                }
                Map<String, String> files = GenTemplateRenderer.render(info, resolvedColumns.get(i));
                for (Map.Entry<String, String> entry : files.entrySet())
                {
                    String fileName = entry.getKey();
                    fileName = fileName.substring(fileName.lastIndexOf('/') + 1).replace(".vm", "");
                    zip.putNextEntry(new ZipEntry(folder + "/" + fileName));
                    zip.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                    zip.closeEntry();
                }
            }
            zip.finish();
            zip.flush();
        }
        catch (Exception ex)
        {
            log.error("生成代码失败", ex);
            writeError(response, "生成代码失败: " + ex.getMessage());
        }
    }

    private void writeError(HttpServletResponse response, String message)
    {
        try
        {
            response.reset();
            response.setStatus(HttpStatus.ERROR);
            response.setContentType("text/plain;charset=UTF-8");
            response.getWriter().write(message);
        }
        catch (Exception ex)
        {
            log.error("输出错误信息失败", ex);
        }
    }

    private TableDataInfo dataTable(List<Map<String, Object>> rows, long total)
    {
        TableDataInfo table = new TableDataInfo();
        table.setCode(HttpStatus.SUCCESS);
        table.setMsg("查询成功");
        table.setRows(rows);
        table.setTotal(total);
        return table;
    }

    private List<Map<String, Object>> queryRows(String sql, Object... args)
    {
        return jdbc.query(sql, (rs, rowNum) -> {
            ResultSetMetaData metaData = rs.getMetaData();
            Map<String, Object> row = new LinkedHashMap<>();
            for (int i = 1; i <= metaData.getColumnCount(); i++)
            {
                String label = metaData.getColumnLabel(i);
                Object value = rs.getObject(i);
                if (value instanceof Timestamp timestamp)
                {
                    value = timestamp.toLocalDateTime().format(DATE_TIME_FORMATTER);
                }
                else if (value instanceof java.sql.Date date)
                {
                    value = date.toLocalDate().toString();
                }
                row.put(label, value);
            }
            return row;
        }, args);
    }

    private String resolveOrderColumn(String orderByColumn)
    {
        if (StringUtils.isEmpty(orderByColumn))
        {
            return "create_time";
        }
        switch (orderByColumn)
        {
            case "tableName":
            case "table_name":
                return "table_name";
            case "tableComment":
            case "table_comment":
                return "table_comment";
            case "updateTime":
            case "update_time":
                return "update_time";
            case "createTime":
            case "create_time":
            default:
                return "create_time";
        }
    }

    private String resolveDirection(String orderByColumn, String isAsc)
    {
        if (StringUtils.isEmpty(orderByColumn))
        {
            return "DESC";
        }
        if (StringUtils.isEmpty(isAsc))
        {
            return "DESC";
        }
        String value = isAsc.trim().toLowerCase(Locale.ROOT);
        return value.startsWith("asc") ? "ASC" : "DESC";
    }

    private String currentUser()
    {
        try
        {
            String username = SecurityUtils.getUsername();
            return StringUtils.isEmpty(username) ? "ruoyi" : username;
        }
        catch (Exception ex)
        {
            return "ruoyi";
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> asMap(Object value)
    {
        return value instanceof Map ? (Map<String, Object>) value : null;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> asList(Object value)
    {
        if (!(value instanceof List))
        {
            return null;
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Object item : (List<Object>) value)
        {
            if (item instanceof Map)
            {
                result.add((Map<String, Object>) item);
            }
        }
        return result;
    }

    private String strVal(Map<String, Object> map, String key)
    {
        if (map == null)
        {
            return null;
        }
        Object value = map.get(key);
        return value == null ? null : String.valueOf(value);
    }

    private String defaultStr(Map<String, Object> map, String key, String defaultValue)
    {
        String value = strVal(map, key);
        return StringUtils.isEmpty(value) ? defaultValue : value;
    }

    private Long toLong(Object value)
    {
        if (value == null)
        {
            return null;
        }
        if (value instanceof Number number)
        {
            return number.longValue();
        }
        try
        {
            String text = String.valueOf(value).trim();
            return StringUtils.isEmpty(text) ? null : Long.valueOf(text);
        }
        catch (NumberFormatException ex)
        {
            return null;
        }
    }

    private boolean containsIgnoreCase(Set<String> values, String target)
    {
        if (target == null)
        {
            return false;
        }
        for (String value : values)
        {
            if (value.equalsIgnoreCase(target))
            {
                return true;
            }
        }
        return false;
    }
}
