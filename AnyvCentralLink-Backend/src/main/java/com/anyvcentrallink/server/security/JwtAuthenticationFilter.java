package com.anyvcentrallink.server.security;

import com.anyvcentrallink.server.entity.UserEntity;
import com.anyvcentrallink.server.repository.UserRepository;
import com.ruoyi.framework.web.service.OnlineSessionRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * 把 JWT（或兼容旧版纯用户名 token）解析成 SecurityContext 中的认证信息。
 */
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserRepository userRepository;
    private final OnlineSessionRegistry onlineSessionRegistry;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (SecurityContextHolder.getContext().getAuthentication() == null) {
            String header = request.getHeader("Authorization");
            String token = null;
            if (StringUtils.hasText(header) && header.startsWith("Bearer ")) {
                token = header.substring(7).trim();
            }
            if (!StringUtils.hasText(token)) {
                token = request.getParameter("token");
            }
            if (StringUtils.hasText(token)) {
                java.util.Optional<String> parsed = jwtService.parse(token);
                if (parsed.isPresent()) {
                    // 已被强制下线的 JWT 不再认证
                    if (onlineSessionRegistry.isRevoked(token)) {
                        chain.doFilter(request, response);
                        return;
                    }
                    authenticate(parsed.get());
                    onlineSessionRegistry.touch(token, parsed.get(), request);
                } else if (!isApiPath(request)) {
                    // 兼容旧版纯用户名 token：只给历史遗留路径（/connect/** 等）使用。
                    // spec110：/api/** 必须使用签名 JWT，否则「Bearer admin」这种纯用户名
                    // 就能直接冒充管理员拿到全部接口数据。
                    authenticate(token);
                }
            }
        }
        chain.doFilter(request, response);
    }

    /** 业务接口路径：这里只接受签名过的 JWT，不接受纯用户名 token。 */
    private boolean isApiPath(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.startsWith("/api/") || path.equals("/api");
    }

    /** 应用发布 / MCP 运行时传入的 UserName 也在这里落到同一套安全上下文。 */
    static void authenticate(UserEntity user) {
        List<SimpleGrantedAuthority> authorities = new ArrayList<>();
        if (user.getRoles() != null) {
            user.getRoles().forEach(role -> authorities.add(new SimpleGrantedAuthority("ROLE_" + role)));
        }
        if ("admin".equalsIgnoreCase(user.getUsername()) || Boolean.TRUE.equals(user.getAdmin())) {
            authorities.add(new SimpleGrantedAuthority("ROLE_admin"));
        }
        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(user.getUsername(), null, authorities);
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }

    private void authenticate(String username) {
        if (!StringUtils.hasText(username)) {
            return;
        }
        userRepository.findFirstByUsername(username).ifPresent(JwtAuthenticationFilter::authenticate);
    }
}
