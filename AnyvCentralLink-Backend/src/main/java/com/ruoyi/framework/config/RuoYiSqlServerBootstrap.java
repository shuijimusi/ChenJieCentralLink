package com.ruoyi.framework.config;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * 启动时执行若依 SQL Server 表结构与种子数据。
 * 脚本按 SQL Server 批处理编写，整体交给 JDBC 执行，避免被 Spring 的逐句分号切分破坏 IF/BEGIN 块。
 */
@Component("ruoYiSqlServerBootstrap")
public class RuoYiSqlServerBootstrap {

    private static final Logger log = LoggerFactory.getLogger(RuoYiSqlServerBootstrap.class);

    private final JdbcTemplate jdbc;

    public RuoYiSqlServerBootstrap(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @PostConstruct
    public void init() {
        ClassPathResource resource = new ClassPathResource("sql/ruoyi-sqlserver.sql");
        try (InputStream input = resource.getInputStream()) {
            String sql = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            jdbc.execute(sql);
            log.info("若依 SQL Server 表结构与基础数据检查完成");
        } catch (IOException error) {
            throw new IllegalStateException("读取若依数据库初始化脚本失败", error);
        }
    }
}
