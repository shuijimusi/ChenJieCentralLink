package com.ruoyi.web.controller.monitor;

import java.util.List;
import java.util.Map;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.ruoyi.common.constant.HttpStatus;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.framework.web.service.RyJobScheduler;
import com.ruoyi.system.domain.SysJob;
import com.ruoyi.system.service.RyJobService;

/**
 * 定时任务调度（若依 /monitor/job）。
 */
@RestController("rySysJobController")
@RequestMapping("/monitor/job")
public class SysJobController extends BaseController
{
    private final RyJobService jobService;

    private final RyJobScheduler jobScheduler;

    public SysJobController(RyJobService jobService, RyJobScheduler jobScheduler)
    {
        this.jobService = jobService;
        this.jobScheduler = jobScheduler;
    }

    /** 查询定时任务列表。 */
    @GetMapping("/list")
    public TableDataInfo list(@RequestParam(value = "pageNum", defaultValue = "1") Integer pageNum,
            @RequestParam(value = "pageSize", defaultValue = "10") Integer pageSize,
            @RequestParam(value = "jobName", required = false) String jobName,
            @RequestParam(value = "jobGroup", required = false) String jobGroup,
            @RequestParam(value = "status", required = false) String status)
    {
        long total = jobService.countJob(jobName, jobGroup, status);
        List<Map<String, Object>> rows = jobService.selectJobList(jobName, jobGroup, status, pageNum, pageSize);
        TableDataInfo dataTable = new TableDataInfo();
        dataTable.setCode(HttpStatus.SUCCESS);
        dataTable.setMsg("查询成功");
        dataTable.setRows(rows);
        dataTable.setTotal(total);
        return dataTable;
    }

    /** 查询任务详情。 */
    @GetMapping("/{jobId}")
    public AjaxResult getInfo(@PathVariable("jobId") Long jobId)
    {
        Map<String, Object> job = jobService.selectJobMapById(jobId);
        if (job == null)
        {
            return error("任务不存在");
        }
        return success(job);
    }

    /** 新增定时任务。 */
    @PostMapping
    public AjaxResult add(@RequestBody SysJob job)
    {
        AjaxResult checked = validate(job);
        if (checked != null)
        {
            return checked;
        }
        if (StringUtils.isEmpty(job.getJobGroup()))
        {
            job.setJobGroup("DEFAULT");
        }
        if (StringUtils.isEmpty(job.getMisfirePolicy()))
        {
            job.setMisfirePolicy("3");
        }
        if (StringUtils.isEmpty(job.getConcurrent()))
        {
            job.setConcurrent("1");
        }
        if (StringUtils.isEmpty(job.getStatus()))
        {
            job.setStatus("0");
        }
        if (StringUtils.isEmpty(job.getCreateBy()))
        {
            job.setCreateBy("admin");
        }
        try
        {
            Long jobId = jobService.insertJob(job);
            if (jobId != null && "0".equals(job.getStatus()))
            {
                jobScheduler.refresh(jobId);
            }
            return success();
        }
        catch (Exception e)
        {
            return error(e.getMessage());
        }
    }

    /** 修改定时任务。 */
    @PutMapping
    public AjaxResult edit(@RequestBody SysJob job)
    {
        if (job.getJobId() == null)
        {
            return error("任务编号不能为空");
        }
        SysJob existing = jobService.selectJobById(job.getJobId());
        if (existing == null)
        {
            return error("任务不存在");
        }
        fillMissing(job, existing);
        AjaxResult checked = validate(job);
        if (checked != null)
        {
            return checked;
        }
        job.setUpdateBy("admin");
        try
        {
            jobService.updateJob(job);
            jobScheduler.refresh(job.getJobId());
            return success();
        }
        catch (Exception e)
        {
            return error(e.getMessage());
        }
    }

    /** 删除定时任务，支持逗号分隔多个编号。 */
    @DeleteMapping("/{jobIds}")
    public AjaxResult remove(@PathVariable("jobIds") String jobIds)
    {
        if (StringUtils.isEmpty(jobIds))
        {
            return error("任务编号不能为空");
        }
        try
        {
            for (String item : jobIds.split(","))
            {
                if (StringUtils.isEmpty(item))
                {
                    continue;
                }
                Long jobId = Long.valueOf(item.trim());
                jobScheduler.cancel(jobId);
                jobService.deleteJobById(jobId);
            }
            return success();
        }
        catch (Exception e)
        {
            return error(e.getMessage());
        }
    }

    /** 修改任务状态，0 正常启用、1 暂停。 */
    @PutMapping("/changeStatus")
    public AjaxResult changeStatus(@RequestBody Map<String, Object> body)
    {
        Long jobId = parseLong(body.get("jobId"));
        String status = body.get("status") == null ? null : String.valueOf(body.get("status"));
        if (jobId == null || StringUtils.isEmpty(status))
        {
            return error("参数错误");
        }
        if (!"0".equals(status) && !"1".equals(status))
        {
            return error("任务状态只能是 0 或 1");
        }
        try
        {
            jobService.updateJobStatus(jobId, status);
            jobScheduler.refresh(jobId);
            return success();
        }
        catch (Exception e)
        {
            return error(e.getMessage());
        }
    }

    /** 立即执行一次，异步执行并写调度日志。 */
    @PutMapping("/run")
    public AjaxResult run(@RequestBody Map<String, Object> body)
    {
        Long jobId = parseLong(body.get("jobId"));
        if (jobId == null)
        {
            return error("任务编号不能为空");
        }
        SysJob job = jobService.selectJobById(jobId);
        if (job == null)
        {
            return error("任务不存在");
        }
        jobScheduler.runOnce(jobId);
        return success();
    }

    private AjaxResult validate(SysJob job)
    {
        if (StringUtils.isEmpty(job.getJobName()))
        {
            return error("任务名称不能为空");
        }
        if (StringUtils.isEmpty(job.getInvokeTarget()))
        {
            return error("调用目标字符串不能为空");
        }
        if (StringUtils.isEmpty(job.getCronExpression()))
        {
            return error("cron执行表达式不能为空");
        }
        try
        {
            CronExpression.parse(job.getCronExpression().trim());
        }
        catch (Exception e)
        {
            return error("cron执行表达式格式错误");
        }
        return null;
    }

    private void fillMissing(SysJob job, SysJob existing)
    {
        if (StringUtils.isEmpty(job.getJobName()))
        {
            job.setJobName(existing.getJobName());
        }
        if (StringUtils.isEmpty(job.getJobGroup()))
        {
            job.setJobGroup(existing.getJobGroup());
        }
        if (StringUtils.isEmpty(job.getInvokeTarget()))
        {
            job.setInvokeTarget(existing.getInvokeTarget());
        }
        if (StringUtils.isEmpty(job.getCronExpression()))
        {
            job.setCronExpression(existing.getCronExpression());
        }
        if (StringUtils.isEmpty(job.getMisfirePolicy()))
        {
            job.setMisfirePolicy(existing.getMisfirePolicy());
        }
        if (StringUtils.isEmpty(job.getConcurrent()))
        {
            job.setConcurrent(existing.getConcurrent());
        }
        if (StringUtils.isEmpty(job.getStatus()))
        {
            job.setStatus(existing.getStatus());
        }
    }

    private Long parseLong(Object value)
    {
        if (value == null)
        {
            return null;
        }
        if (value instanceof Number)
        {
            return ((Number) value).longValue();
        }
        try
        {
            return Long.valueOf(String.valueOf(value).trim());
        }
        catch (NumberFormatException e)
        {
            return null;
        }
    }
}
