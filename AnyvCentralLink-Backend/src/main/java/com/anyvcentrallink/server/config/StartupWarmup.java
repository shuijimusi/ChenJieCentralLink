package com.anyvcentrallink.server.config;

import com.anyvcentrallink.server.repository.AppDownloadRepository;
import com.anyvcentrallink.server.repository.DataConnectionRepository;
import com.anyvcentrallink.server.repository.DataSourceTableRepository;
import com.anyvcentrallink.server.repository.McpToolRepository;
import com.anyvcentrallink.server.repository.SysMenuRepository;
import com.anyvcentrallink.server.repository.SystemSettingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * spec110：启动预热。
 * <p>冷启动后第一个请求要同时承担 JIT 编译、Hibernate 查询计划生成与连接池预热，
 * 实测首屏接口要 28 秒、后续只要 50 毫秒。这里在启动完成后主动跑一遍热点查询，
 * 把这段开销挪到启动阶段，用户侧不再感知。</p>
 */
@Slf4j
@Component
@Order(300)
@RequiredArgsConstructor
public class StartupWarmup implements ApplicationRunner {

    private final SysMenuRepository menuRepository;
    private final DataConnectionRepository connectionRepository;
    private final McpToolRepository toolRepository;
    private final DataSourceTableRepository tableRepository;
    private final AppDownloadRepository downloadRepository;
    private final SystemSettingRepository settingRepository;
    private final JdbcTemplate jdbcTemplate;

    /** spec110：默认口令已从配置里移除，这里给出明确提示而不是让 SQL 报「登录失败」。 */
    @org.springframework.beans.factory.annotation.Value("${spring.datasource.password:}")
    private String dbPassword;

    @Override
    public void run(ApplicationArguments args) {
        long start = System.currentTimeMillis();
        if (dbPassword == null || dbPassword.isBlank()) {
            log.error("未配置数据库口令（DB_PASSWORD 环境变量），数据库连接会失败："
                    + "请在启动脚本 / 安装包中注入该口令，仓库不再内置默认口令。");
        }
        warm("菜单树", () -> menuRepository.findAll());
        warm("数据库连接", () -> connectionRepository.findAll());
        warm("MCP 工具", () -> toolRepository.findAll());
        warm("数据源表", () -> tableRepository.findAll());
        warm("应用下载", () -> downloadRepository.findAll());
        warm("系统参数", () -> settingRepository.findAll());
        warm("数据库连通", () -> jdbcTemplate.queryForObject("SELECT 1", Integer.class));
        log.info("启动预热完成，耗时 {} ms", System.currentTimeMillis() - start);
    }

    private void warm(String name, Runnable action) {
        long begin = System.currentTimeMillis();
        try {
            action.run();
            log.debug("预热 {} 用时 {} ms", name, System.currentTimeMillis() - begin);
        } catch (Exception e) {
            log.warn("预热 {} 失败: {}", name, e.getMessage());
        }
    }
}
