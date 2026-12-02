package com.ruoyi.web.controller.monitor;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.redis.RedisCache;
import com.ruoyi.system.domain.SysCache;

/**
 * 缓存监控（本地内存 RedisCache 实现）。
 * <p>本平台未部署 Redis，这里对齐若依缓存监控页所需的数据结构，指标使用本地内存与 JVM 运行时信息。</p>
 *
 * @author ruoyi
 */
@RestController("rySysCacheController")
@RequestMapping("/monitor/cache")
public class SysCacheController {

    private final RedisCache redisCache;

    public SysCacheController(RedisCache redisCache) {
        this.redisCache = redisCache;
    }

    @GetMapping
    public AjaxResult getInfo() {
        Map<String, Object> cache = new LinkedHashMap<>();
        cache.put("info", info());
        cache.put("dbSize", redisCache.keys("*").size());
        cache.put("commandStats", new ArrayList<>());
        cache.put("memoryInfo", memoryInfo());
        return AjaxResult.success(cache);
    }

    @GetMapping("/getNames")
    public AjaxResult getNames() {
        Set<String> names = new LinkedHashSet<>();
        for (String key : redisCache.keys("*")) {
            int index = key.indexOf(':');
            names.add(index > 0 ? key.substring(0, index) : key);
        }
        List<SysCache> cacheNames = new ArrayList<>();
        for (String name : names) {
            cacheNames.add(new SysCache(name, ""));
        }
        return AjaxResult.success(cacheNames);
    }

    @GetMapping("/getKeys/{cacheName}")
    public AjaxResult getKeys(@PathVariable String cacheName) {
        Collection<String> keys = redisCache.keys(cacheName + "*");
        return AjaxResult.success(new ArrayList<>(keys));
    }

    @GetMapping("/getValue/{cacheName}/{cacheKey}")
    public AjaxResult getValue(@PathVariable String cacheName, @PathVariable String cacheKey) {
        Object value = redisCache.getCacheObject(cacheKey);
        return AjaxResult.success(value);
    }

    @DeleteMapping("/clearCacheName/{cacheName}")
    public AjaxResult clearCacheName(@PathVariable String cacheName) {
        Collection<String> keys = redisCache.keys(cacheName + "*");
        if (!keys.isEmpty()) {
            redisCache.deleteObject(keys);
        }
        return AjaxResult.success();
    }

    @DeleteMapping("/clearCacheKey/{cacheKey}")
    public AjaxResult clearCacheKey(@PathVariable String cacheKey) {
        redisCache.deleteObject(cacheKey);
        return AjaxResult.success();
    }

    @DeleteMapping("/clearCacheAll")
    public AjaxResult clearCacheAll() {
        Collection<String> keys = redisCache.keys("*");
        if (!keys.isEmpty()) {
            redisCache.deleteObject(keys);
        }
        return AjaxResult.success();
    }

    private Map<String, Object> info() {
        Map<String, Object> info = new LinkedHashMap<>();
        long uptimeMillis = ManagementFactory.getRuntimeMXBean().getUptime();
        long uptimeDays = uptimeMillis / (1000L * 60 * 60 * 24);
        info.put("redis_version", "local-memory");
        info.put("redis_mode", "standalone");
        info.put("tcp_port", "0");
        info.put("connected_clients", "1");
        info.put("uptime_in_days", String.valueOf(uptimeDays));
        info.put("used_memory_human", "N/A");
        info.put("used_cpu_user_children", "0.00");
        info.put("maxmemory_human", "N/A");
        info.put("aof_enabled", "0");
        info.put("rdb_last_bgsave_status", "ok");
        info.put("instantaneous_input_kbps", "0");
        info.put("instantaneous_output_kbps", "0");
        info.put("os", System.getProperty("os.name", "unknown"));
        info.put("arch_bits", System.getProperty("os.arch", "unknown"));
        try {
            info.put("process_id", String.valueOf(ManagementFactory.getRuntimeMXBean().getPid()));
        } catch (Exception ignored) {
            info.put("process_id", "0");
        }
        return info;
    }

    private List<Map<String, Object>> memoryInfo() {
        List<Map<String, Object>> memory = new ArrayList<>();
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("used_memory_human", "N/A");
        item.put("used_memory_rss_human", "N/A");
        item.put("used_memory_peak_human", "N/A");
        item.put("total_system_memory_human", "N/A");
        memory.add(item);
        return memory;
    }
}
