package com.anyvcentrallink.server.config;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.AuditLogEntity;
import com.anyvcentrallink.server.repository.AuditLogRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Locale;
import java.util.UUID;

/**
 * 操作日志（对齐若依 @Log）：记录 /api/** 下的写操作（POST/PUT/DELETE/PATCH），
 * 写入 audit_logs，供「操作日志」页面查询。
 */
@Slf4j
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
@RequiredArgsConstructor
public class AuditLogFilter extends OncePerRequestFilter {

    private final AuditLogRepository auditLogRepository;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long start = System.currentTimeMillis();
        try {
            chain.doFilter(request, response);
        } finally {
            if (shouldRecord(request)) {
                record(request, response, System.currentTimeMillis() - start);
            }
        }
    }

    private boolean shouldRecord(HttpServletRequest request) {
        String method = request.getMethod().toUpperCase(Locale.ROOT);
        if (!("POST".equals(method) || "PUT".equals(method) || "DELETE".equals(method) || "PATCH".equals(method))) {
            return false;
        }
        String path = request.getRequestURI();
        return path.startsWith("/api/") && !path.startsWith("/api/auth/");
    }

    private void record(HttpServletRequest request, HttpServletResponse response, long duration) {
        try {
            AuditLogEntity entity = new AuditLogEntity();
            entity.setId(UUID.randomUUID().toString());
            entity.setTime(TimeUtil.now());
            entity.setUser(currentUser());
            entity.setModule(moduleOf(request.getRequestURI()));
            entity.setAction(request.getMethod());
            entity.setTarget(request.getRequestURI());
            entity.setResult(response.getStatus() < 400 ? "成功" : "失败");
            entity.setDuration((int) duration);
            entity.setDetail("status=" + response.getStatus());
            auditLogRepository.save(entity);
        } catch (Exception ex) {
            log.warn("写入操作日志失败: {}", ex.getMessage());
        }
    }

    private String currentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication == null ? "anonymous" : String.valueOf(authentication.getPrincipal());
    }

    private String moduleOf(String uri) {
        String path = uri.startsWith("/api/") ? uri.substring(5) : uri;
        String[] parts = path.split("/");
        if (parts.length >= 2) {
            return parts[0] + "/" + parts[1];
        }
        return parts.length == 1 ? parts[0] : "api";
    }
}
