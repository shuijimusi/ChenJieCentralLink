package com.anyvcentrallink.server.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.concurrent.TimeUnit;

/**
 * spec110：静态资源缓存策略。
 * <p>带哈希的 /assets/** 可以长期缓存（一年、immutable），index.html 必须不缓存，
 * 否则升级后浏览器会拿旧的入口文件去找已经不存在的旧哈希资源，导致白屏。</p>
 * <p>spec148：支持 anyvcentrallink.static.dir 指向外部前端构建目录（本地开发免重打 jar，
 * 只重新构建前端即可刷新页面）；为空时仍读 jar 内 classpath:/static。</p>
 */
@Configuration
public class WebPerformanceConfig implements WebMvcConfigurer {

    /** 外部前端构建目录（Vue dist 绝对路径），为空表示使用 jar 内置静态资源。 */
    @Value("${anyvcentrallink.static.dir:}")
    private String staticDir;

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String base = resolveStaticBase();
        registry.addResourceHandler("/index.html")
                .addResourceLocations(base + "index.html")
                .setCacheControl(CacheControl.noStore());
        registry.addResourceHandler("/assets/**")
                .addResourceLocations(base + "assets/")
                .setCacheControl(CacheControl.maxAge(365, TimeUnit.DAYS).cachePublic().immutable());
    }

    private String resolveStaticBase() {
        if (staticDir == null || staticDir.isBlank()) {
            return "classpath:/static/";
        }
        String dir = staticDir.trim().replace('\\', '/');
        if (!dir.endsWith("/")) {
            dir = dir + "/";
        }
        return dir.startsWith("file:") ? dir : "file:" + dir;
    }
}
