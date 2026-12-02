package com.ruoyi.web.controller.monitor;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.ruoyi.common.constant.HttpStatus;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.framework.web.service.OnlineSessionRegistry;

/**
 * 在线用户监控。
 * <p>优先使用内存中的 {@link OnlineSessionRegistry}；无会话时回退到 login_logs 最近 24 小时成功且未退出的记录，
 * 避免页面空白。</p>
 *
 * @author ruoyi
 */
@RestController("rySysOnlineController")
@RequestMapping("/monitor/online")
public class SysOnlineController extends BaseController {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final OnlineSessionRegistry onlineSessionRegistry;

    private final JdbcTemplate jdbcTemplate;

    public SysOnlineController(OnlineSessionRegistry onlineSessionRegistry, JdbcTemplate jdbcTemplate) {
        this.onlineSessionRegistry = onlineSessionRegistry;
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping("/list")
    public TableDataInfo list(@RequestParam(required = false) Integer pageNum,
                              @RequestParam(required = false) Integer pageSize,
                              @RequestParam(required = false) String ipaddr,
                              @RequestParam(required = false) String userName) {
        Map<String, Object> online = onlineSessionRegistry.list(ipaddr, userName, pageNum, pageSize);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) online.get("rows");
        long total = ((Number) online.get("total")).longValue();

        if (total == 0) {
            Map<String, Object> fallback = loginLogFallback(ipaddr, userName, pageNum, pageSize);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> fallbackRows = (List<Map<String, Object>>) fallback.get("rows");
            rows = fallbackRows;
            total = ((Number) fallback.get("total")).longValue();
        }

        TableDataInfo data = new TableDataInfo();
        data.setCode(HttpStatus.SUCCESS);
        data.setMsg("查询成功");
        data.setRows(rows);
        data.setTotal(total);
        return data;
    }

    @DeleteMapping("/{tokenId}")
    public AjaxResult forceLogout(@PathVariable String tokenId) {
        onlineSessionRegistry.forceLogout(tokenId);
        return AjaxResult.success();
    }

    /**
     * 回退：查询 login_logs 最近 24 小时 result='success' 且未退出的登录记录。
     */
    private Map<String, Object> loginLogFallback(String ipaddr, String userName,
                                                 Integer pageNum, Integer pageSize) {
        List<Map<String, Object>> rows = new ArrayList<>();
        long total = 0L;
        try {
            String cutoff = LocalDateTime.now().minusHours(24).format(DATE_TIME);
            List<Map<String, Object>> logs = jdbcTemplate.queryForList(
                    "SELECT id, user_name, ip, device, log_time FROM login_logs "
                            + "WHERE result = 'success' AND (exit_time IS NULL OR exit_time = '') "
                            + "AND log_time >= ? ORDER BY log_time DESC",
                    cutoff);
            for (Map<String, Object> log : logs) {
                String logIp = stringValue(log, "ip");
                String logUser = stringValue(log, "user_name", "userName");
                if (ipaddr != null && !ipaddr.isEmpty() && (logIp == null || !logIp.contains(ipaddr))) {
                    continue;
                }
                if (userName != null && !userName.isEmpty() && (logUser == null || !logUser.contains(userName))) {
                    continue;
                }
                String device = stringValue(log, "device");
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("tokenId", stringValue(log, "id"));
                row.put("userName", logUser == null ? "" : logUser);
                row.put("deptName", "");
                row.put("ipaddr", logIp == null ? "" : logIp);
                row.put("loginLocation", OnlineSessionRegistry.resolveLocation(logIp));
                row.put("browser", OnlineSessionRegistry.parseBrowser(device));
                row.put("os", OnlineSessionRegistry.parseOs(device));
                row.put("loginTime", stringValue(log, "log_time", "logTime"));
                rows.add(row);
            }
            total = rows.size();
            rows = paginate(rows, pageNum, pageSize);
        } catch (Exception ex) {
            logger.warn("查询 login_logs 在线用户回退数据失败: {}", ex.getMessage());
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("rows", rows);
        result.put("total", total);
        return result;
    }

    private static List<Map<String, Object>> paginate(List<Map<String, Object>> rows,
                                                      Integer pageNum, Integer pageSize) {
        if (pageNum == null || pageSize == null || pageNum < 1 || pageSize < 1) {
            return rows;
        }
        int from = (pageNum - 1) * pageSize;
        if (from >= rows.size()) {
            return Collections.emptyList();
        }
        int to = Math.min(from + pageSize, rows.size());
        return new ArrayList<>(rows.subList(from, to));
    }

    /**
     * 按列名（忽略大小写与下划线）从结果中取值。
     */
    private static String stringValue(Map<String, Object> row, String... names) {
        if (row == null) {
            return null;
        }
        for (String name : names) {
            String normalized = normalize(name);
            for (Map.Entry<String, Object> entry : row.entrySet()) {
                if (normalize(entry.getKey()).equals(normalized)) {
                    Object value = entry.getValue();
                    return value == null ? null : String.valueOf(value);
                }
            }
        }
        return null;
    }

    private static String normalize(String key) {
        return key == null ? "" : key.replace("_", "").toLowerCase();
    }
}
