package com.ruoyi.framework.web.service;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 在线会话注册表（本地内存实现）。
 * <p>JWT 认证通过后由 {@code JwtAuthenticationFilter} 写入，供「在线用户」页面查询与强退。
 * 超过 30 分钟无访问的会话自动过期；强退的 token 进入撤销集合，重启后失效可接受。</p>
 *
 * @author ruoyi
 */
@Component
public class OnlineSessionRegistry {

    /** 超过 30 分钟无访问视为离线。 */
    private static final long EXPIRE_MILLIS = 30L * 60 * 1000;

    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    private final Map<String, Session> sessions = new ConcurrentHashMap<>();

    private final Set<String> revoked = ConcurrentHashMap.newKeySet();

    private static final class Session {
        private String tokenId;
        private String userName;
        private String deptName;
        private String ipaddr;
        private String loginLocation;
        private String browser;
        private String os;
        private long loginTime;
        private long lastAccess;
    }

    /**
     * 记录或刷新一次在线会话。
     */
    public void touch(String tokenId, String username, HttpServletRequest request) {
        if (!StringUtils.hasText(tokenId) || !StringUtils.hasText(username)) {
            return;
        }
        long now = System.currentTimeMillis();
        Session session = sessions.get(tokenId);
        if (session == null) {
            session = new Session();
            session.tokenId = tokenId;
            session.userName = username;
            session.deptName = "";
            session.ipaddr = clientIp(request);
            session.loginLocation = resolveLocation(session.ipaddr);
            String userAgent = request == null ? null : request.getHeader("User-Agent");
            session.browser = parseBrowser(userAgent);
            session.os = parseOs(userAgent);
            session.loginTime = now;
        } else {
            session.userName = username;
        }
        session.lastAccess = now;
        sessions.put(tokenId, session);
    }

    /**
     * 查询在线会话（可按登录地址、用户名过滤，并可选分页）。
     *
     * @return 含 rows（camelCase 字段）与 total 的结果
     */
    public Map<String, Object> list(String ipaddr, String userName, Integer pageNum, Integer pageSize) {
        purgeExpired();
        List<Session> matched = new ArrayList<>();
        for (Session session : sessions.values()) {
            if (StringUtils.hasText(ipaddr) && !containsIgnoreCase(session.ipaddr, ipaddr)) {
                continue;
            }
            if (StringUtils.hasText(userName) && !containsIgnoreCase(session.userName, userName)) {
                continue;
            }
            matched.add(session);
        }
        matched.sort(Comparator.comparingLong((Session s) -> s.loginTime).reversed());

        List<Map<String, Object>> rows = new ArrayList<>();
        for (Session session : matched) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("tokenId", session.tokenId);
            row.put("userName", session.userName);
            row.put("deptName", session.deptName);
            row.put("ipaddr", session.ipaddr);
            row.put("loginLocation", session.loginLocation);
            row.put("browser", session.browser);
            row.put("os", session.os);
            row.put("loginTime", formatTime(session.loginTime));
            rows.add(row);
        }

        long total = rows.size();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("rows", paginate(rows, pageNum, pageSize));
        result.put("total", total);
        return result;
    }

    /**
     * 强制下线：撤销 token 并移除会话。
     */
    public void forceLogout(String tokenId) {
        if (!StringUtils.hasText(tokenId)) {
            return;
        }
        revoked.add(tokenId);
        sessions.remove(tokenId);
    }

    /**
     * token 是否已被强制下线。
     */
    public boolean isRevoked(String tokenId) {
        return StringUtils.hasText(tokenId) && revoked.contains(tokenId);
    }

    private void purgeExpired() {
        long deadline = System.currentTimeMillis() - EXPIRE_MILLIS;
        sessions.entrySet().removeIf(entry -> entry.getValue().lastAccess < deadline);
    }

    private static List<Map<String, Object>> paginate(List<Map<String, Object>> rows, Integer pageNum, Integer pageSize) {
        if (pageNum == null || pageSize == null || pageNum < 1 || pageSize < 1) {
            return rows;
        }
        int from = (pageNum - 1) * pageSize;
        if (from >= rows.size()) {
            return new ArrayList<>();
        }
        int to = Math.min(from + pageSize, rows.size());
        return new ArrayList<>(rows.subList(from, to));
    }

    private static boolean containsIgnoreCase(String source, String keyword) {
        if (source == null) {
            return false;
        }
        return source.toLowerCase(Locale.ROOT).contains(keyword.toLowerCase(Locale.ROOT));
    }

    private static String formatTime(long millis) {
        return DATE_TIME.format(Instant.ofEpochMilli(millis));
    }

    /** 取客户端 IP，兼容常见代理头。 */
    public static String clientIp(HttpServletRequest request) {
        if (request == null) {
            return "";
        }
        String ip = request.getHeader("X-Forwarded-For");
        if (StringUtils.hasText(ip) && !"unknown".equalsIgnoreCase(ip)) {
            int index = ip.indexOf(',');
            return index > 0 ? ip.substring(0, index).trim() : ip.trim();
        }
        ip = request.getHeader("X-Real-IP");
        if (StringUtils.hasText(ip) && !"unknown".equalsIgnoreCase(ip)) {
            return ip.trim();
        }
        return request.getRemoteAddr();
    }

    /** 内网地址给一个可读的登录地点，公网地址留空由前端展示。 */
    public static String resolveLocation(String ip) {
        if (!StringUtils.hasText(ip)) {
            return "";
        }
        if (ip.startsWith("127.") || ip.startsWith("10.") || ip.startsWith("192.168.")
                || "::1".equals(ip) || "localhost".equalsIgnoreCase(ip)) {
            return "内网IP";
        }
        if (ip.startsWith("172.")) {
            String[] parts = ip.split("\\.");
            if (parts.length > 1) {
                try {
                    int second = Integer.parseInt(parts[1]);
                    if (second >= 16 && second <= 31) {
                        return "内网IP";
                    }
                } catch (NumberFormatException ignored) {
                    // 非标准 IP，按公网处理
                }
            }
        }
        return "";
    }

    /** 简单 User-Agent 解析浏览器类型。 */
    public static String parseBrowser(String userAgent) {
        if (!StringUtils.hasText(userAgent)) {
            return "Unknown";
        }
        String ua = userAgent.toLowerCase(Locale.ROOT);
        if (ua.contains("edg")) {
            return "Edge";
        }
        if (ua.contains("chrome") && !ua.contains("edg")) {
            return "Chrome";
        }
        if (ua.contains("firefox")) {
            return "Firefox";
        }
        if (ua.contains("safari") && !ua.contains("chrome")) {
            return "Safari";
        }
        if (ua.contains("msie") || ua.contains("trident")) {
            return "Internet Explorer";
        }
        return "Unknown";
    }

    /** 简单 User-Agent 解析操作系统。 */
    public static String parseOs(String userAgent) {
        if (!StringUtils.hasText(userAgent)) {
            return "Unknown";
        }
        String ua = userAgent.toLowerCase(Locale.ROOT);
        if (ua.contains("windows nt 10") || ua.contains("windows nt 11")) {
            return "Windows 10/11";
        }
        if (ua.contains("windows")) {
            return "Windows";
        }
        if (ua.contains("android")) {
            return "Android";
        }
        if (ua.contains("iphone") || ua.contains("ipad") || ua.contains("ios")) {
            return "iOS";
        }
        if (ua.contains("mac os x") || ua.contains("macintosh")) {
            return "Mac OS";
        }
        if (ua.contains("linux")) {
            return "Linux";
        }
        return "Unknown";
    }
}
