package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.LoginLogEntity;
import com.anyvcentrallink.server.entity.UserEntity;
import com.anyvcentrallink.server.repository.LoginLogRepository;
import com.anyvcentrallink.server.repository.UserRepository;
import com.anyvcentrallink.server.security.JwtService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 平台账号登录：用户名 + 密码，密码默认等于用户名；首次登录自动开户。
 * 登录 / 登出都写真实 login_logs。
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final UserRepository userRepository;
    private final LoginLogRepository loginLogRepository;
    private final JwtService jwtService;
    private final JdbcTemplate jdbcTemplate;

    /** spec110：口令统一用 BCrypt 校验；历史明文口令在登录成功时自动升级。 */
    private static final org.springframework.security.crypto.password.PasswordEncoder PASSWORD_ENCODER =
            new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder();

    /** 连续登录失败次数上限与锁定时长（分钟）。 */
    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final long LOCK_MINUTES = 10;

    /** 用户名 → 失败次数 / 首次失败时间，用于锁定暴力破解。 */
    private static final Map<String, int[]> FAILED_ATTEMPTS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<String, Long> LOCKED_UNTIL = new java.util.concurrent.ConcurrentHashMap<>();

    public record LoginRequest(String username, String password) {
    }

    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody LoginRequest body, HttpServletRequest request) {
        String username = body.username() == null ? "" : body.username().trim();
        String password = body.password() == null ? "" : body.password().trim();
        if (username.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请输入用户名");
        }
        if (password.isEmpty()) {
            writeLog(username, "fail", "未输入密码", request);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请输入密码");
        }
        // spec110：连续失败锁定，避免暴力破解
        Long lockedUntil = LOCKED_UNTIL.get(username);
        if (lockedUntil != null && lockedUntil > System.currentTimeMillis()) {
            long minutes = Math.max(1, (lockedUntil - System.currentTimeMillis()) / 60000 + 1);
            writeLog(username, "fail", "账号已锁定", request);
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "密码错误次数过多，账号已锁定 " + minutes + " 分钟");
        }
        UserEntity user = userRepository.findFirstByUsername(username).orElse(null);
        if (user == null) {
            // 平台账号只能由 MCP 管理 / 应用管理的同步请求创建，登录页不允许自助开户
            writeLog(username, "fail", "用户不存在", request);
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "用户不存在");
        }
        String stored = user.getPassword() == null ? "" : user.getPassword().trim();
        boolean hashed = stored.startsWith("$2a$") || stored.startsWith("$2b$") || stored.startsWith("$2y$");
        boolean matched;
        if (stored.isBlank()) {
            // 历史约定：口令为空时等于用户名
            matched = password.equals(username);
        } else if (hashed) {
            matched = PASSWORD_ENCODER.matches(password, stored);
        } else {
            // 历史明文口令：先按明文比对，成功后立刻升级为 BCrypt
            matched = stored.equals(password);
        }
        if (!matched) {
            int failed = recordFailure(username);
            writeLog(username, "fail", "密码错误", request);
            if (failed >= MAX_FAILED_ATTEMPTS) {
                LOCKED_UNTIL.put(username, System.currentTimeMillis() + LOCK_MINUTES * 60000L);
                FAILED_ATTEMPTS.remove(username);
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                        "密码错误次数过多，账号已锁定 " + LOCK_MINUTES + " 分钟");
            }
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "密码错误");
        }
        FAILED_ATTEMPTS.remove(username);
        LOCKED_UNTIL.remove(username);
        if (!hashed) {
            // 明文口令一次性升级为 BCrypt，库里不再留明文
            user.setPassword(PASSWORD_ENCODER.encode(password));
        }
        user.setLastLogin(TimeUtil.now());
        userRepository.save(user);
        writeLog(username, "success", "登录成功", request);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("token", jwtService.create(username));
        result.put("user", user);
        return result;
    }

    @PostMapping("/logout")
    public Map<String, Object> logout(@RequestParam(name = "username", required = false) String username,
                                      HttpServletRequest request) {
        if (username != null && !username.isBlank()) {
            loginLogRepository.findFirstByUserOrderByTimeDesc(username.trim()).ifPresent(log -> {
                log.setExitTime(TimeUtil.now());
                loginLogRepository.save(log);
            });
            writeLog(username.trim(), "success", "退出登录", request);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ok", true);
        return result;
    }

    @GetMapping("/me")
    public UserEntity me(@RequestParam String username) {
        return userRepository.findFirstByUsername(username)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "用户不存在"));
    }

    /** 当前用户按钮权限码：来自 sys_user_role → sys_role_menu → sys_menu.perms。 */
    @GetMapping("/permissions")
    public java.util.List<String> permissions(@RequestParam String username) {
        UserEntity user = userRepository.findFirstByUsername(username).orElse(null);
        if (user == null) {
            return java.util.List.of();
        }
        // spec177：管理员是用户标记，拥有全部权限
        if ("admin".equalsIgnoreCase(user.getUsername()) || Boolean.TRUE.equals(user.getAdmin())) {
            return java.util.List.of("*:*:*");
        }
        return jdbcTemplate.queryForList(
                "SELECT DISTINCT m.perms FROM sys_menu m "
                        + "JOIN sys_role_menu rm ON rm.menu_id = m.menu_id "
                        + "JOIN sys_user_role ur ON ur.role_id = rm.role_id "
                        + "WHERE ur.user_id = ? AND m.perms IS NOT NULL AND m.perms <> ''",
                String.class, user.getId());
    }

    /** 记录一次登录失败，返回累计失败次数。 */
    private int recordFailure(String username) {
        int[] counter = FAILED_ATTEMPTS.computeIfAbsent(username, key -> new int[1]);
        synchronized (counter) {
            counter[0] = counter[0] + 1;
            return counter[0];
        }
    }

    private void writeLog(String username, String result, String message, HttpServletRequest request) {
        LoginLogEntity log = new LoginLogEntity();
        log.setId("lg" + System.currentTimeMillis() + Math.abs(username.hashCode() % 1000));
        log.setTime(TimeUtil.now());
        log.setUser(username);
        log.setAccount(username);
        log.setRealName(username);
        log.setIp(request == null ? "" : String.valueOf(request.getRemoteAddr()));
        log.setLocation("");
        String device = request == null ? "" : String.valueOf(request.getHeader("User-Agent"));
        log.setDevice(device.length() > 40 ? device.substring(0, 40) : device);
        log.setResult(result);
        log.setMessage(message);
        log.setLoginType("平台登录");
        loginLogRepository.save(log);
    }
}
