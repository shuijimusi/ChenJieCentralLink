package com.anyvcentrallink.server.security;

import com.anyvcentrallink.server.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 应用发布（/publish/**）与 MCP 运行时（/mcp）通过 URL 参数传入用户身份，
 * 这里统一落到 Spring Security 上下文，和数据中台登录态共用一套权限判断。
 */
@Component
@RequiredArgsConstructor
public class RuntimeIdentityFilter extends OncePerRequestFilter {

    private final UserRepository userRepository;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI();
        boolean runtime = path.startsWith("/publish/")
                || path.startsWith("/app-publish/")
                || path.equals("/mcp")
                || path.startsWith("/mcp/");
        if (runtime && SecurityContextHolder.getContext().getAuthentication() == null) {
            String userName = firstNonBlank(request.getParameter("UserName"), request.getParameter("username"));
            if (StringUtils.hasText(userName)) {
                userRepository.findFirstByUsername(userName.trim())
                        .ifPresent(JwtAuthenticationFilter::authenticate);
            }
        }
        chain.doFilter(request, response);
    }

    private String firstNonBlank(String first, String second) {
        return StringUtils.hasText(first) ? first : second;
    }
}
