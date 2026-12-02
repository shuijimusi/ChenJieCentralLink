package com.ruoyi.web.controller.tool;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.ruoyi.common.utils.StringUtils;

/**
 * 代码生成模板渲染：preview 与 zip 下载共用，按若依模板键返回源码文本。
 *
 * @author ruoyi
 */
final class GenTemplateRenderer
{
    private GenTemplateRenderer()
    {
    }

    static Map<String, String> render(Map<String, Object> info, List<Map<String, Object>> columns)
    {
        Map<String, String> files = new LinkedHashMap<>();
        files.put("vm/java/domain.java.vm", domain(info, columns));
        files.put("vm/java/mapper.java.vm", mapper(info, columns));
        files.put("vm/java/service.java.vm", service(info, columns));
        files.put("vm/java/serviceImpl.java.vm", serviceImpl(info, columns));
        files.put("vm/java/controller.java.vm", controller(info, columns));
        files.put("vm/sql/sql.sql.vm", sql(info, columns));
        files.put("vm/js/api.js.vm", api(info, columns));
        files.put("vm/vue/index.vue.vm", vue(info, columns));
        return files;
    }

    private static String domain(Map<String, Object> info, List<Map<String, Object>> columns)
    {
        String className = className(info);
        String packageName = packageName(info) + "." + moduleName(info) + ".domain";
        Set<String> imports = new TreeSet<>();
        for (Map<String, Object> column : columns)
        {
            String javaType = javaType(column);
            if ("BigDecimal".equals(javaType))
            {
                imports.add("java.math.BigDecimal");
            }
            else if ("Date".equals(javaType))
            {
                imports.add("java.util.Date");
            }
        }
        StringBuilder sb = new StringBuilder();
        sb.append("package ").append(packageName).append(";\n\n");
        for (String item : imports)
        {
            sb.append("import ").append(item).append(";\n");
        }
        if (!imports.isEmpty())
        {
            sb.append('\n');
        }
        sb.append("import java.io.Serializable;\n\n");
        sb.append("/**\n * ").append(comment(info)).append("对象 ").append(tableName(info)).append("\n *\n");
        sb.append(" * @author ").append(functionAuthor(info)).append("\n */\n");
        sb.append("public class ").append(className).append(" implements Serializable\n{\n");
        sb.append("    private static final long serialVersionUID = 1L;\n\n");
        for (Map<String, Object> column : columns)
        {
            String field = javaField(column);
            sb.append("    /** ").append(columnComment(column)).append(" */\n");
            sb.append("    private ").append(javaType(column)).append(" ").append(field).append(";\n\n");
        }
        for (Map<String, Object> column : columns)
        {
            String field = javaField(column);
            String type = javaType(column);
            String cap = GenUtils.upperFirst(field);
            sb.append("    public ").append(type).append(" get").append(cap).append("()\n    {\n");
            sb.append("        return ").append(field).append(";\n    }\n\n");
            sb.append("    public void set").append(cap).append("(").append(type).append(" ").append(field).append(")\n    {\n");
            sb.append("        this.").append(field).append(" = ").append(field).append(";\n    }\n\n");
        }
        sb.append("}\n");
        return sb.toString();
    }

    private static String mapper(Map<String, Object> info, List<Map<String, Object>> columns)
    {
        String className = className(info);
        String mapperName = className + "Mapper";
        String packageName = packageName(info) + "." + moduleName(info) + ".mapper";
        Map<String, Object> idColumn = idColumn(columns);
        StringBuilder sb = new StringBuilder();
        sb.append("package ").append(packageName).append(";\n\n");
        sb.append("import java.util.List;\n\n");
        sb.append("import org.apache.ibatis.annotations.Mapper;\n\n");
        sb.append("import ").append(packageName(info)).append('.').append(moduleName(info))
                .append(".domain.").append(className).append(";\n\n");
        sb.append("/**\n * ").append(comment(info)).append("Mapper接口\n *\n");
        sb.append(" * @author ").append(functionAuthor(info)).append("\n */\n");
        sb.append("@Mapper\npublic interface ").append(mapperName).append("\n{\n");
        sb.append("    public List<").append(className).append("> select").append(className).append("List(")
                .append(className).append(" ").append(businessName(info)).append(");\n\n");
        if (idColumn != null)
        {
            String idType = javaType(idColumn);
            String idField = javaField(idColumn);
            String methodSuffix = "select" + className + "By" + GenUtils.upperFirst(idField);
            sb.append("    public ").append(className).append(" ").append(methodSuffix).append("(")
                    .append(idType).append(" ").append(idField).append(");\n\n");
        }
        sb.append("    public int insert").append(className).append("(").append(className).append(" ")
                .append(businessName(info)).append(");\n\n");
        sb.append("    public int update").append(className).append("(").append(className).append(" ")
                .append(businessName(info)).append(");\n\n");
        if (idColumn != null)
        {
            String idType = javaType(idColumn);
            String idField = javaField(idColumn);
            sb.append("    public int delete").append(className).append("By").append(GenUtils.upperFirst(idField))
                    .append("(").append(idType).append(" ").append(idField).append(");\n\n");
            sb.append("    public int delete").append(className).append("By").append(GenUtils.upperFirst(idField))
                    .append("s(").append(idType).append("[] ").append(idField).append("s);\n");
        }
        sb.append("}\n");
        return sb.toString();
    }

    private static String service(Map<String, Object> info, List<Map<String, Object>> columns)
    {
        String className = className(info);
        String serviceName = "I" + className + "Service";
        String packageName = packageName(info) + "." + moduleName(info) + ".service";
        Map<String, Object> idColumn = idColumn(columns);
        StringBuilder sb = new StringBuilder();
        sb.append("package ").append(packageName).append(";\n\n");
        sb.append("import java.util.List;\n\n");
        sb.append("import ").append(packageName(info)).append('.').append(moduleName(info))
                .append(".domain.").append(className).append(";\n\n");
        sb.append("/**\n * ").append(comment(info)).append("Service接口\n *\n");
        sb.append(" * @author ").append(functionAuthor(info)).append("\n */\n");
        sb.append("public interface ").append(serviceName).append("\n{\n");
        sb.append("    public List<").append(className).append("> select").append(className).append("List(")
                .append(className).append(" ").append(businessName(info)).append(");\n\n");
        if (idColumn != null)
        {
            String idType = javaType(idColumn);
            String idField = javaField(idColumn);
            sb.append("    public ").append(className).append(" select").append(className).append("By")
                    .append(GenUtils.upperFirst(idField)).append("(").append(idType).append(" ").append(idField)
                    .append(");\n\n");
        }
        sb.append("    public int insert").append(className).append("(").append(className).append(" ")
                .append(businessName(info)).append(");\n\n");
        sb.append("    public int update").append(className).append("(").append(className).append(" ")
                .append(businessName(info)).append(");\n\n");
        if (idColumn != null)
        {
            String idType = javaType(idColumn);
            String idField = javaField(idColumn);
            sb.append("    public int delete").append(className).append("By").append(GenUtils.upperFirst(idField))
                    .append("s(").append(idType).append("[] ").append(idField).append("s);\n");
        }
        sb.append("}\n");
        return sb.toString();
    }

    private static String serviceImpl(Map<String, Object> info, List<Map<String, Object>> columns)
    {
        String className = className(info);
        String business = businessName(info);
        String serviceName = "I" + className + "Service";
        String implName = className + "ServiceImpl";
        String mapperName = className + "Mapper";
        String packageName = packageName(info) + "." + moduleName(info) + ".service.impl";
        Map<String, Object> idColumn = idColumn(columns);
        StringBuilder sb = new StringBuilder();
        sb.append("package ").append(packageName).append(";\n\n");
        sb.append("import java.util.List;\n\n");
        sb.append("import org.springframework.beans.factory.annotation.Autowired;\n");
        sb.append("import org.springframework.stereotype.Service;\n\n");
        sb.append("import ").append(packageName(info)).append('.').append(moduleName(info))
                .append(".domain.").append(className).append(";\n");
        sb.append("import ").append(packageName(info)).append('.').append(moduleName(info))
                .append(".mapper.").append(mapperName).append(";\n");
        sb.append("import ").append(packageName(info)).append('.').append(moduleName(info))
                .append(".service.").append(serviceName).append(";\n\n");
        sb.append("/**\n * ").append(comment(info)).append("Service业务层处理\n *\n");
        sb.append(" * @author ").append(functionAuthor(info)).append("\n */\n");
        sb.append("@Service\npublic class ").append(implName).append(" implements ").append(serviceName).append("\n{\n");
        sb.append("    @Autowired\n    private ").append(mapperName).append(" ").append(business).append("Mapper;\n\n");
        sb.append("    @Override\n    public List<").append(className).append("> select").append(className)
                .append("List(").append(className).append(" ").append(business).append(")\n    {\n");
        sb.append("        return ").append(business).append("Mapper.select").append(className).append("List(")
                .append(business).append(");\n    }\n\n");
        if (idColumn != null)
        {
            String idType = javaType(idColumn);
            String idField = javaField(idColumn);
            String cap = GenUtils.upperFirst(idField);
            sb.append("    @Override\n    public ").append(className).append(" select").append(className)
                    .append("By").append(cap).append("(").append(idType).append(" ").append(idField)
                    .append(")\n    {\n");
            sb.append("        return ").append(business).append("Mapper.select").append(className).append("By")
                    .append(cap).append("(").append(idField).append(");\n    }\n\n");
        }
        sb.append("    @Override\n    public int insert").append(className).append("(").append(className).append(" ")
                .append(business).append(")\n    {\n");
        sb.append("        return ").append(business).append("Mapper.insert").append(className).append("(")
                .append(business).append(");\n    }\n\n");
        sb.append("    @Override\n    public int update").append(className).append("(").append(className).append(" ")
                .append(business).append(")\n    {\n");
        sb.append("        return ").append(business).append("Mapper.update").append(className).append("(")
                .append(business).append(");\n    }\n\n");
        if (idColumn != null)
        {
            String idType = javaType(idColumn);
            String idField = javaField(idColumn);
            String cap = GenUtils.upperFirst(idField);
            sb.append("    @Override\n    public int delete").append(className).append("By").append(cap)
                    .append("s(").append(idType).append("[] ").append(idField).append("s)\n    {\n");
            sb.append("        return ").append(business).append("Mapper.delete").append(className).append("By")
                    .append(cap).append("s(").append(idField).append("s);\n    }\n");
        }
        sb.append("}\n");
        return sb.toString();
    }

    private static String controller(Map<String, Object> info, List<Map<String, Object>> columns)
    {
        String className = className(info);
        String business = businessName(info);
        String serviceName = "I" + className + "Service";
        String packageName = packageName(info) + "." + moduleName(info) + ".controller";
        String path = "/" + moduleName(info) + "/" + business;
        Map<String, Object> idColumn = idColumn(columns);
        StringBuilder sb = new StringBuilder();
        sb.append("package ").append(packageName).append(";\n\n");
        sb.append("import java.util.List;\n\n");
        sb.append("import org.springframework.beans.factory.annotation.Autowired;\n");
        sb.append("import org.springframework.web.bind.annotation.DeleteMapping;\n");
        sb.append("import org.springframework.web.bind.annotation.GetMapping;\n");
        sb.append("import org.springframework.web.bind.annotation.PathVariable;\n");
        sb.append("import org.springframework.web.bind.annotation.PostMapping;\n");
        sb.append("import org.springframework.web.bind.annotation.PutMapping;\n");
        sb.append("import org.springframework.web.bind.annotation.RequestBody;\n");
        sb.append("import org.springframework.web.bind.annotation.RequestMapping;\n");
        sb.append("import org.springframework.web.bind.annotation.RestController;\n\n");
        sb.append("import com.ruoyi.common.core.controller.BaseController;\n");
        sb.append("import com.ruoyi.common.core.domain.AjaxResult;\n");
        sb.append("import com.ruoyi.common.core.page.TableDataInfo;\n\n");
        sb.append("import ").append(packageName(info)).append('.').append(moduleName(info))
                .append(".domain.").append(className).append(";\n");
        sb.append("import ").append(packageName(info)).append('.').append(moduleName(info))
                .append(".service.").append(serviceName).append(";\n\n");
        sb.append("/**\n * ").append(comment(info)).append("Controller\n *\n");
        sb.append(" * @author ").append(functionAuthor(info)).append("\n */\n");
        sb.append("@RestController\n@RequestMapping(\"").append(path).append("\")\n");
        sb.append("public class ").append(className).append("Controller extends BaseController\n{\n");
        sb.append("    @Autowired\n    private ").append(serviceName).append(" ").append(business).append("Service;\n\n");
        sb.append("    /**\n     * 查询").append(comment(info)).append("列表\n     */\n");
        sb.append("    @GetMapping(\"/list\")\n");
        sb.append("    public TableDataInfo list(").append(className).append(" ").append(business).append(")\n    {\n");
        sb.append("        startPage();\n");
        sb.append("        List<").append(className).append("> list = ").append(business).append("Service.select")
                .append(className).append("List(").append(business).append(");\n");
        sb.append("        return getDataTable(list);\n    }\n\n");
        if (idColumn != null)
        {
            String idType = javaType(idColumn);
            String idField = javaField(idColumn);
            String cap = GenUtils.upperFirst(idField);
            sb.append("    /**\n     * 获取").append(comment(info)).append("详细信息\n     */\n");
            sb.append("    @GetMapping(\"/{").append(idField).append("}\")\n");
            sb.append("    public AjaxResult getInfo(@PathVariable ").append(idType).append(" ").append(idField)
                    .append(")\n    {\n");
            sb.append("        return success(").append(business).append("Service.select").append(className)
                    .append("By").append(cap).append("(").append(idField).append("));\n    }\n\n");
        }
        sb.append("    /**\n     * 新增").append(comment(info)).append("\n     */\n");
        sb.append("    @PostMapping\n");
        sb.append("    public AjaxResult add(@RequestBody ").append(className).append(" ").append(business)
                .append(")\n    {\n");
        sb.append("        return toAjax(").append(business).append("Service.insert").append(className).append("(")
                .append(business).append("));\n    }\n\n");
        sb.append("    /**\n     * 修改").append(comment(info)).append("\n     */\n");
        sb.append("    @PutMapping\n");
        sb.append("    public AjaxResult edit(@RequestBody ").append(className).append(" ").append(business)
                .append(")\n    {\n");
        sb.append("        return toAjax(").append(business).append("Service.update").append(className).append("(")
                .append(business).append("));\n    }\n\n");
        if (idColumn != null)
        {
            String idType = javaType(idColumn);
            String idField = javaField(idColumn);
            String cap = GenUtils.upperFirst(idField);
            sb.append("    /**\n     * 删除").append(comment(info)).append("\n     */\n");
            sb.append("    @DeleteMapping(\"/{").append(idField).append("s}\")\n");
            sb.append("    public AjaxResult remove(@PathVariable ").append(idType).append("[] ").append(idField)
                    .append("s)\n    {\n");
            sb.append("        return toAjax(").append(business).append("Service.delete").append(className).append("By")
                    .append(cap).append("s(").append(idField).append("s));\n    }\n");
        }
        sb.append("}\n");
        return sb.toString();
    }

    private static String sql(Map<String, Object> info, List<Map<String, Object>> columns)
    {
        String table = tableName(info);
        Map<String, Object> idColumn = idColumn(columns);
        StringBuilder sb = new StringBuilder();
        sb.append("-- ").append(comment(info)).append("\n");
        sb.append("DROP TABLE IF EXISTS [").append(table).append("];\n");
        sb.append("CREATE TABLE [").append(table).append("] (\n");
        List<String> lines = new ArrayList<>();
        for (Map<String, Object> column : columns)
        {
            StringBuilder line = new StringBuilder();
            line.append("    [").append(columnName(column)).append("] ").append(GenUtils.sqlServerType(javaType(column)));
            if ("1".equals(str(column, "isIncrement", "0")))
            {
                line.append(" IDENTITY(1,1)");
            }
            if ("1".equals(str(column, "isRequired", "0")))
            {
                line.append(" NOT NULL");
            }
            lines.add(line.toString());
        }
        if (lines.isEmpty())
        {
            lines.add("    [id] bigint NOT NULL");
        }
        if (idColumn != null)
        {
            lines.add("    CONSTRAINT [PK_" + table + "] PRIMARY KEY ([" + columnName(idColumn) + "])");
        }
        sb.append(String.join(",\n", lines));
        sb.append("\n);\n");
        return sb.toString();
    }

    private static String api(Map<String, Object> info, List<Map<String, Object>> columns)
    {
        String className = className(info);
        String business = businessName(info);
        String url = "/" + moduleName(info) + "/" + business;
        Map<String, Object> idColumn = idColumn(columns);
        StringBuilder sb = new StringBuilder();
        sb.append("import request from '@/utils/request'\n\n");
        sb.append("// 查询").append(comment(info)).append("列表\nexport function list").append(className)
                .append("(query) {\n  return request({\n    url: '").append(url).append("/list',\n");
        sb.append("    method: 'get',\n    params: query\n  })\n}\n\n");
        if (idColumn != null)
        {
            String idField = javaField(idColumn);
            sb.append("// 查询").append(comment(info)).append("详细\nexport function get").append(className)
                    .append("(").append(idField).append(") {\n  return request({\n    url: '").append(url)
                    .append("/' + ").append(idField).append(",\n    method: 'get'\n  })\n}\n\n");
        }
        sb.append("// 新增").append(comment(info)).append("\nexport function add").append(className)
                .append("(data) {\n  return request({\n    url: '").append(url).append("',\n");
        sb.append("    method: 'post',\n    data: data\n  })\n}\n\n");
        sb.append("// 修改").append(comment(info)).append("\nexport function update").append(className)
                .append("(data) {\n  return request({\n    url: '").append(url).append("',\n");
        sb.append("    method: 'put',\n    data: data\n  })\n}\n\n");
        if (idColumn != null)
        {
            String idField = javaField(idColumn);
            sb.append("// 删除").append(comment(info)).append("\nexport function del").append(className).append("(")
                    .append(idField).append(") {\n  return request({\n    url: '").append(url).append("/' + ")
                    .append(idField).append(",\n    method: 'delete'\n  })\n}\n");
        }
        return sb.toString();
    }

    private static String vue(Map<String, Object> info, List<Map<String, Object>> columns)
    {
        String className = className(info);
        String business = businessName(info);
        StringBuilder sb = new StringBuilder();
        sb.append("<template>\n  <div class=\"app-container\">\n");
        sb.append("    <el-table v-loading=\"loading\" :data=\"list\">\n");
        for (Map<String, Object> column : listColumns(columns))
        {
            sb.append("      <el-table-column label=\"").append(columnComment(column))
                    .append("\" prop=\"").append(javaField(column)).append("\" />\n");
        }
        sb.append("    </el-table>\n  </div>\n</template>\n\n");
        sb.append("<script setup name=\"").append(className).append("\">\n");
        sb.append("import { ref } from 'vue'\n");
        sb.append("import { list").append(className).append(" } from '@/api/").append(moduleName(info))
                .append('/').append(business).append("'\n\n");
        sb.append("const list = ref([])\nconst loading = ref(false)\n\n");
        sb.append("function getList() {\n  loading.value = true\n  list").append(className)
                .append("({}).then(res => {\n    list.value = res.rows\n    loading.value = false\n  })\n}\n");
        sb.append("getList()\n</script>\n");
        return sb.toString();
    }

    private static List<Map<String, Object>> listColumns(List<Map<String, Object>> columns)
    {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> column : columns)
        {
            if (!"0".equals(str(column, "isList", "1")))
            {
                result.add(column);
            }
        }
        return result;
    }

    private static Map<String, Object> idColumn(List<Map<String, Object>> columns)
    {
        for (Map<String, Object> column : columns)
        {
            if ("1".equals(str(column, "isPk", "0")))
            {
                return column;
            }
        }
        return columns.isEmpty() ? null : columns.get(0);
    }

    private static String className(Map<String, Object> info)
    {
        return str(info, "className", GenUtils.toClassName(tableName(info)));
    }

    private static String businessName(Map<String, Object> info)
    {
        return str(info, "businessName", GenUtils.businessName(className(info)));
    }

    private static String moduleName(Map<String, Object> info)
    {
        return str(info, "moduleName", GenUtils.moduleName(tableName(info)));
    }

    private static String packageName(Map<String, Object> info)
    {
        return str(info, "packageName", "com.ruoyi.system");
    }

    private static String functionAuthor(Map<String, Object> info)
    {
        return str(info, "functionAuthor", "ruoyi");
    }

    private static String tableName(Map<String, Object> info)
    {
        return str(info, "tableName", "gen_table");
    }

    private static String comment(Map<String, Object> info)
    {
        return str(info, "tableComment", str(info, "functionName", tableName(info)));
    }

    private static String columnName(Map<String, Object> column)
    {
        return str(column, "columnName", "column");
    }

    private static String columnComment(Map<String, Object> column)
    {
        return str(column, "columnComment", columnName(column));
    }

    private static String javaField(Map<String, Object> column)
    {
        return str(column, "javaField", GenUtils.toField(columnName(column)));
    }

    private static String javaType(Map<String, Object> column)
    {
        return str(column, "javaType", GenUtils.javaType(str(column, "columnType", "nvarchar")));
    }

    private static String str(Map<String, Object> map, String key, String defaultValue)
    {
        if (map == null)
        {
            return defaultValue;
        }
        Object value = map.get(key);
        if (value == null || StringUtils.isEmpty(String.valueOf(value)))
        {
            return defaultValue;
        }
        return String.valueOf(value);
    }
}
