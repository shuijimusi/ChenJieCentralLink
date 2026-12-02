package com.ruoyi.web.controller.tool;

import java.util.Locale;

import com.ruoyi.common.utils.StringUtils;

/**
 * 代码生成元数据推断工具：列名/类名转换、数据库类型到 Java 类型映射等。
 *
 * @author ruoyi
 */
final class GenUtils
{
    private GenUtils()
    {
    }

    /**
     * 下划线列名转驼峰字段名，如 user_name -> userName
     */
    static String toField(String columnName)
    {
        if (StringUtils.isEmpty(columnName))
        {
            return "field";
        }
        String camel = StringUtils.toCamelCase(columnName.trim().toLowerCase(Locale.ROOT));
        return StringUtils.isEmpty(camel) ? "field" : camel;
    }

    /**
     * 表名去前缀后转大驼峰类名，如 sys_user -> User
     */
    static String toClassName(String tableName)
    {
        String base = stripPrefix(tableName);
        String className = upperFirst(StringUtils.toCamelCase(base.toLowerCase(Locale.ROOT)));
        if (StringUtils.isEmpty(className))
        {
            className = "GenTable";
        }
        if (!Character.isJavaIdentifierStart(className.charAt(0)))
        {
            className = "T" + className;
        }
        return className;
    }

    /**
     * 去掉 schema 前缀与第一个下划线前面的模块前缀
     */
    static String stripPrefix(String tableName)
    {
        if (StringUtils.isEmpty(tableName))
        {
            return "";
        }
        String name = tableName.trim();
        int dot = name.lastIndexOf('.');
        if (dot >= 0 && dot < name.length() - 1)
        {
            name = name.substring(dot + 1);
        }
        int idx = name.indexOf('_');
        if (idx > 0 && idx < name.length() - 1)
        {
            return name.substring(idx + 1);
        }
        return name;
    }

    /**
     * 模块名取表名第一段，无下划线时返回 system
     */
    static String moduleName(String tableName)
    {
        if (StringUtils.isEmpty(tableName))
        {
            return "system";
        }
        String name = tableName.trim();
        int dot = name.lastIndexOf('.');
        if (dot >= 0 && dot < name.length() - 1)
        {
            name = name.substring(dot + 1);
        }
        int idx = name.indexOf('_');
        if (idx > 0)
        {
            return name.substring(0, idx).toLowerCase(Locale.ROOT);
        }
        return "system";
    }

    /**
     * 业务名：类名首字母小写
     */
    static String businessName(String className)
    {
        if (StringUtils.isEmpty(className))
        {
            return "business";
        }
        return Character.toLowerCase(className.charAt(0)) + className.substring(1);
    }

    static String upperFirst(String str)
    {
        if (StringUtils.isEmpty(str))
        {
            return "";
        }
        return Character.toUpperCase(str.charAt(0)) + str.substring(1);
    }

    /**
     * 数据库类型映射到 Java 类型
     */
    static String javaType(String dbType)
    {
        if (StringUtils.isEmpty(dbType))
        {
            return "String";
        }
        String type = dbType.toLowerCase(Locale.ROOT);
        if (type.contains("binary") || type.contains("image") || type.contains("rowversion")
                || type.contains("timestamp"))
        {
            return "byte[]";
        }
        if (type.contains("bigint"))
        {
            return "Long";
        }
        if (type.contains("smallint") || type.contains("tinyint") || type.contains("int"))
        {
            return "Integer";
        }
        if (type.contains("decimal") || type.contains("numeric") || type.contains("money")
                || type.contains("float") || type.contains("real") || type.contains("double"))
        {
            return "BigDecimal";
        }
        if (type.contains("bit"))
        {
            return "Boolean";
        }
        if (type.contains("date") || type.contains("time"))
        {
            return "Date";
        }
        return "String";
    }

    /**
     * Java 类型映射回 SQL Server 类型
     */
    static String sqlServerType(String javaType)
    {
        if ("Long".equals(javaType))
        {
            return "bigint";
        }
        if ("Integer".equals(javaType))
        {
            return "int";
        }
        if ("BigDecimal".equals(javaType))
        {
            return "decimal(18,2)";
        }
        if ("Boolean".equals(javaType))
        {
            return "bit";
        }
        if ("Date".equals(javaType))
        {
            return "datetime";
        }
        if ("byte[]".equals(javaType))
        {
            return "varbinary(max)";
        }
        return "nvarchar(255)";
    }

    /**
     * 推断表单控件类型
     */
    static String htmlType(String dbType, String javaType)
    {
        if ("Date".equals(javaType))
        {
            return "datetime";
        }
        if ("Boolean".equals(javaType))
        {
            return "radio";
        }
        if ("byte[]".equals(javaType))
        {
            return "fileUpload";
        }
        String type = dbType == null ? "" : dbType.toLowerCase(Locale.ROOT);
        if (type.contains("text"))
        {
            return "textarea";
        }
        return "input";
    }

    static boolean contains(String[] values, String target)
    {
        if (values == null || target == null)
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
