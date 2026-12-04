package com.anyvcentrallink.server.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 单端口部署：前端路由（history 模式）刷新或深链接时回退到 index.html。
 * 仅处理接受 HTML 的 GET 请求，不干扰 /api、/mcp、/publish 及静态资源。
 */
@Component
public class SpaForwardFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        boolean backendPath = path.equals("/api")
                || path.startsWith("/api/")
                || path.startsWith("/publish/")
                || path.startsWith("/app-publish/")
                || path.equals("/download")
                || path.startsWith("/download/")
                || path.equals("/mcp")
                || path.startsWith("/mcp/")
                || path.equals("/error")
                // 接口文档（springdoc）：Swagger UI 与 OpenAPI JSON 不能回退到前端首页
                || path.startsWith("/swagger-ui")
                || path.startsWith("/v3/api-docs")
                || path.startsWith("/webjars/");
        boolean htmlRequest = request.getHeader("Accept") != null
                && request.getHeader("Accept").contains("text/html");
        boolean entry = path.equals("/") || path.equals("/index.html");

        // 内嵌的 C# Vue 前端：/legacy/** 的 history 路由统一回退到 /legacy/index.html
        boolean legacyPath = path.equals("/legacy") || path.startsWith("/legacy/");
        String lastSegment = path.substring(path.lastIndexOf('/') + 1);
        boolean legacyAsset = lastSegment.contains(".");
        if ("GET".equalsIgnoreCase(request.getMethod()) && legacyPath && !legacyAsset) {
            request.getRequestDispatcher("/legacy/index.html").forward(request, response);
            return;
        }

        if ("GET".equalsIgnoreCase(request.getMethod()) && !backendPath && !entry && htmlRequest) {
            request.getRequestDispatcher("/index.html").forward(request, response);
            return;
        }
        chain.doFilter(request, response);
    }
}
