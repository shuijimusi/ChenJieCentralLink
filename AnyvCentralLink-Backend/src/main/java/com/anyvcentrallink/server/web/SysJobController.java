package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.MergeUtil;
import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.SysJobEntity;
import com.anyvcentrallink.server.entity.SysJobLogEntity;
import com.anyvcentrallink.server.repository.SysJobLogRepository;
import com.anyvcentrallink.server.repository.SysJobRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.lang.reflect.Method;
import java.util.List;

/** 定时任务（若依 sys_job / sys_job_log）。 */
@RestController
@RequestMapping("/api/system/jobs")
@RequiredArgsConstructor
public class SysJobController {

    private final SysJobRepository jobRepo;
    private final SysJobLogRepository logRepo;
    private final ApplicationContext applicationContext;

    @GetMapping
    public List<SysJobEntity> list() {
        return jobRepo.findAllByOrderByJobIdAsc();
    }

    @PostMapping
    public SysJobEntity create(@RequestBody SysJobEntity body) {
        body.setJobId(null);
        if (body.getJobName() == null || body.getJobName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "任务名称不能为空");
        }
        if (body.getStatus() == null) body.setStatus("1");
        if (body.getJobGroup() == null) body.setJobGroup("DEFAULT");
        if (body.getConcurrent() == null) body.setConcurrent("1");
        body.setCreateTime(TimeUtil.now());
        return jobRepo.save(body);
    }

    @PutMapping("/{id}")
    public SysJobEntity update(@PathVariable Integer id, @RequestBody SysJobEntity body) {
        SysJobEntity existing = jobRepo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "任务不存在: " + id));
        body.setJobId(existing.getJobId());
        body.setCreateTime(existing.getCreateTime());
        body.setCreateBy(existing.getCreateBy());
        body.setUpdateTime(TimeUtil.now());
        return jobRepo.save(MergeUtil.copyNonNull(body, existing));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Integer id) {
        jobRepo.deleteById(id);
    }

    /** 手动执行一次：按 invokeTarget（bean.method）尝试反射调用，结果写 sys_job_log。 */
    @PostMapping("/{id}/run")
    public SysJobLogEntity run(@PathVariable Integer id) {
        SysJobEntity job = jobRepo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "任务不存在: " + id));
        return execute(job);
    }

    @GetMapping("/logs")
    public List<SysJobLogEntity> logs() {
        return logRepo.findTop200ByOrderByJobLogIdDesc();
    }

    public SysJobLogEntity execute(SysJobEntity job) {
        SysJobLogEntity log = new SysJobLogEntity();
        log.setJobName(job.getJobName());
        log.setJobGroup(job.getJobGroup());
        log.setInvokeTarget(job.getInvokeTarget());
        log.setCreateTime(TimeUtil.now());
        try {
            invoke(job.getInvokeTarget());
            log.setStatus("0");
            log.setJobMessage("执行成功");
        } catch (Exception ex) {
            log.setStatus("1");
            log.setJobMessage("执行失败");
            log.setExceptionInfo(String.valueOf(ex.getMessage()));
        }
        return logRepo.save(log);
    }

    private void invoke(String target) throws Exception {
        if (target == null || target.isBlank()) {
            throw new IllegalArgumentException("invokeTarget 为空");
        }
        String cleaned = target.replace("()", "");
        String beanName = cleaned;
        String methodName = "run";
        int dot = cleaned.lastIndexOf('.');
        if (dot > 0) {
            beanName = cleaned.substring(0, dot);
            methodName = cleaned.substring(dot + 1);
            int lastDot = beanName.lastIndexOf('.');
            if (lastDot > 0) {
                beanName = beanName.substring(lastDot + 1);
            }
        }
        Object bean = applicationContext.getBean(beanName);
        Method method = bean.getClass().getMethod(methodName);
        method.invoke(bean);
    }
}
