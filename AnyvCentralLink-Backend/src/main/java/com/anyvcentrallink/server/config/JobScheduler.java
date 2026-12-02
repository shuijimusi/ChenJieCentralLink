package com.anyvcentrallink.server.config;

import com.anyvcentrallink.server.entity.SysJobEntity;
import com.anyvcentrallink.server.repository.SysJobRepository;
import com.anyvcentrallink.server.web.SysJobController;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 定时任务调度（对齐若依 quartz 的调度职责）：
 * 每 20 秒扫描启用的 sys_job，按 cron 到期执行并写 sys_job_log。
 */
@Component
@RequiredArgsConstructor
public class JobScheduler {

    private final SysJobRepository jobRepository;
    private final SysJobController jobController;

    private final Map<Integer, Instant> nextRuns = new ConcurrentHashMap<>();
    private final Map<Integer, String> cronCache = new ConcurrentHashMap<>();

    @Scheduled(fixedDelay = 20000, initialDelay = 30000)
    public void poll() {
        Instant now = Instant.now();
        for (SysJobEntity job : jobRepository.findAll()) {
            if (!"0".equals(job.getStatus()) || !StringUtils.hasText(job.getCronExpression())) {
                nextRuns.remove(job.getJobId());
                cronCache.remove(job.getJobId());
                continue;
            }
            String cron = job.getCronExpression().trim();
            if (!cron.equals(cronCache.get(job.getJobId()))) {
                cronCache.put(job.getJobId(), cron);
                nextRuns.put(job.getJobId(), next(cron, now));
                continue;
            }
            Instant next = nextRuns.get(job.getJobId());
            if (next == null) {
                nextRuns.put(job.getJobId(), next(cron, now));
                continue;
            }
            if (!next.isAfter(now)) {
                jobController.execute(job);
                nextRuns.put(job.getJobId(), next(cron, now));
            }
        }
    }

    private Instant next(String cron, Instant now) {
        try {
            LocalDateTime base = LocalDateTime.ofInstant(now, ZoneId.systemDefault());
            LocalDateTime next = CronExpression.parse(cron).next(base);
            return next == null ? null : next.atZone(ZoneId.systemDefault()).toInstant();
        } catch (Exception ex) {
            return null;
        }
    }
}
