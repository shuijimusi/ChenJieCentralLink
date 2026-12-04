package com.anyvcentrallink.server.config;

import com.anyvcentrallink.server.security.JwtAuthenticationFilter;
import com.anyvcentrallink.server.security.RuntimeIdentityFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

/**
 * 若依式安全配置：JWT 无状态鉴权 + 按钮级权限（@PreAuthorize 可用），
 * 应用发布与 MCP 运行时通过 RuntimeIdentityFilter 复用同一套安全上下文。
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final RuntimeIdentityFilter runtimeIdentityFilter;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                // spec114：平台页面与 /publish 发布页需要被外部站点跨域 iframe 内嵌，
                // 关闭 X-Frame-Options（原 SAMEORIGIN 会让跨站内嵌显示「拒绝连接」）
                .headers(headers -> headers.frameOptions(frame -> frame.disable()))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/api/auth/login", "/api/auth/logout", "/api/auth/me").permitAll()
                        // spec110/S462：运行时身份用 ApiKey 换签名 JWT，接口本身不要求已有登录态
                        .requestMatchers("/api/auth/runtime-token").permitAll()
                        .requestMatchers("/api/system/init-status", "/api/system/init", "/api/system/activate").permitAll()
                        // 对外运行时：凭 ApiKey 校验（在控制器内做），与平台登录态是两条并行线路
                        .requestMatchers("/mcp", "/mcp/**", "/publish/**", "/app-publish/**", "/download", "/download/**")
                        .permitAll()
                        .requestMatchers("/api/**").authenticated()
                        // spec110：遗留若依 / C# 路径此前落在 anyRequest().permitAll() 里，
                        // 任何人无需凭据就能读用户、角色、在线会话与数据库连接配置，这里收口为必须登录。
                        .requestMatchers("/system/**", "/monitor/**", "/connect/**", "/tool/**", "/common/**")
                        .authenticated()
                        .requestMatchers("/getInfo", "/getRouters").authenticated()
                        .anyRequest().permitAll())
                .exceptionHandling(handler -> handler.authenticationEntryPoint((request, response, ex) -> {
                    response.setStatus(401);
                    response.setContentType("application/json;charset=UTF-8");
                    response.getWriter().write("{\"message\":\"未登录或登录已过期\"}");
                }))
                .addFilterBefore(runtimeIdentityFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(List.of(
                "http://127.0.0.1:5180",
                "http://127.0.0.1:5181",
                "http://127.0.0.1:5182",
                "http://localhost:5173"));
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
