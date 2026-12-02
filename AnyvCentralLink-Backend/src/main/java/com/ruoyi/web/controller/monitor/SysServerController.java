package com.ruoyi.web.controller.monitor;

import java.io.File;
import java.lang.management.ManagementFactory;
import java.lang.management.RuntimeMXBean;
import java.lang.management.ThreadMXBean;
import java.net.InetAddress;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.ruoyi.common.core.domain.AjaxResult;

/**
 * 服务器监控。
 * <p>基于 ManagementFactory / InetAddress / File.listRoots 采集，任何指标获取失败时返回 0，
 * 不向上抛异常。</p>
 *
 * @author ruoyi
 */
@RestController("rySysServerController")
@RequestMapping("/monitor/server")
public class SysServerController {

    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    private static final double GB = 1024.0 * 1024.0 * 1024.0;

    private static final double MB = 1024.0 * 1024.0;

    @GetMapping
    public AjaxResult getInfo() {
        Map<String, Object> server = new LinkedHashMap<>();
        server.put("cpu", cpuInfo());
        server.put("mem", memInfo());
        server.put("jvm", jvmInfo());
        server.put("sys", sysInfo());
        server.put("sysFiles", sysFiles());
        return AjaxResult.success(server);
    }

    private Map<String, Object> cpuInfo() {
        Map<String, Object> cpu = new LinkedHashMap<>();
        double used = 0D;
        double sys = 0D;
        int cpuNum = Runtime.getRuntime().availableProcessors();
        try {
            java.lang.management.OperatingSystemMXBean osBean = ManagementFactory.getOperatingSystemMXBean();
            if (osBean instanceof com.sun.management.OperatingSystemMXBean sunOs) {
                double processLoad = sunOs.getProcessCpuLoad();
                double systemLoad = sunOs.getSystemCpuLoad();
                used = normalizeLoad(processLoad);
                sys = normalizeLoad(systemLoad);
            }
        } catch (Exception ignored) {
            // 部分 JDK / 容器环境不支持，降级为 0
        }
        cpu.put("cpuNum", cpuNum);
        cpu.put("used", round2(used));
        cpu.put("sys", round2(sys));
        cpu.put("free", round2(Math.max(0D, 100D - round2(used))));
        return cpu;
    }

    private Map<String, Object> memInfo() {
        Map<String, Object> mem = new LinkedHashMap<>();
        long total = 0L;
        long free = 0L;
        try {
            java.lang.management.OperatingSystemMXBean osBean = ManagementFactory.getOperatingSystemMXBean();
            if (osBean instanceof com.sun.management.OperatingSystemMXBean sunOs) {
                total = sunOs.getTotalMemorySize();
                free = sunOs.getFreeMemorySize();
            }
        } catch (Exception ignored) {
            // 降级为 0
        }
        long used = Math.max(0L, total - free);
        double totalG = round2(total / GB);
        double usedG = round2(used / GB);
        double freeG = round2(free / GB);
        mem.put("total", totalG);
        mem.put("used", usedG);
        mem.put("free", freeG);
        mem.put("usage", total > 0 ? round2(used * 100D / total) : 0D);
        return mem;
    }

    private Map<String, Object> jvmInfo() {
        Map<String, Object> jvm = new LinkedHashMap<>();
        Runtime runtime = Runtime.getRuntime();
        long max = runtime.maxMemory();
        long free = runtime.freeMemory();
        long total = max;
        long used = Math.max(0L, total - free);
        jvm.put("total", round2(total / MB));
        jvm.put("used", round2(used / MB));
        jvm.put("free", round2(Math.max(0L, total - used) / MB));
        jvm.put("usage", total > 0 ? round2(used * 100D / total) : 0D);

        RuntimeMXBean runtimeBean = ManagementFactory.getRuntimeMXBean();
        jvm.put("name", runtimeBean.getVmName());
        jvm.put("version", runtimeBean.getVmVersion());
        jvm.put("startTime", DATE_TIME.format(Instant.ofEpochMilli(runtimeBean.getStartTime())));
        jvm.put("runTime", formatRunTime(runtimeBean.getUptime()));
        jvm.put("home", System.getProperty("java.home", ""));
        jvm.put("userDir", System.getProperty("user.dir", ""));
        jvm.put("inputArgs", String.join(" ", runtimeBean.getInputArguments()));

        try {
            ThreadMXBean threadBean = ManagementFactory.getThreadMXBean();
            jvm.put("threadCount", threadBean.getThreadCount());
            jvm.put("peakCount", threadBean.getPeakThreadCount());
            jvm.put("daemonCount", threadBean.getDaemonThreadCount());
            jvm.put("totalStartedCount", threadBean.getTotalStartedThreadCount());
        } catch (Exception ignored) {
            // 不可用时忽略线程信息
        }
        return jvm;
    }

    private Map<String, Object> sysInfo() {
        Map<String, Object> sys = new LinkedHashMap<>();
        String computerName = "unknown";
        String computerIp = "unknown";
        try {
            InetAddress local = InetAddress.getLocalHost();
            computerName = local.getHostName();
            computerIp = local.getHostAddress();
        } catch (Exception ignored) {
            // 保留 unknown
        }
        sys.put("computerName", computerName);
        sys.put("computerIp", computerIp);
        sys.put("osName", System.getProperty("os.name", "unknown"));
        sys.put("osArch", System.getProperty("os.arch", "unknown"));
        sys.put("userDir", System.getProperty("user.dir", ""));
        return sys;
    }

    private List<Map<String, Object>> sysFiles() {
        List<Map<String, Object>> files = new ArrayList<>();
        try {
            File[] roots = File.listRoots();
            if (roots != null) {
                for (File root : roots) {
                    long total = root.getTotalSpace();
                    long free = root.getFreeSpace();
                    if (total <= 0) {
                        continue;
                    }
                    long used = total - free;
                    Map<String, Object> file = new LinkedHashMap<>();
                    file.put("dirName", root.getAbsolutePath());
                    file.put("sysTypeName", System.getProperty("os.name", "unknown"));
                    file.put("typeName", "本地磁盘");
                    file.put("total", round2(total / GB));
                    file.put("free", round2(free / GB));
                    file.put("used", round2(used / GB));
                    file.put("usage", round2(used * 100D / total));
                    files.add(file);
                }
            }
        } catch (Exception ignored) {
            // 忽略磁盘采集失败
        }
        return files;
    }

    private static double normalizeLoad(double load) {
        if (Double.isNaN(load) || load < 0D) {
            return 0D;
        }
        return Math.min(load * 100D, 100D);
    }

    private static String formatRunTime(long uptimeMillis) {
        long seconds = uptimeMillis / 1000;
        long days = seconds / (24 * 3600);
        long hours = (seconds % (24 * 3600)) / 3600;
        long minutes = (seconds % 3600) / 60;
        return days + "天" + hours + "小时" + minutes + "分钟";
    }

    private static double round2(double value) {
        return Math.round(value * 100D) / 100D;
    }
}
