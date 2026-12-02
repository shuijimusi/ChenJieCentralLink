package com.ruoyi.web.controller.monitor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.system.service.RyJobService;

/**
 * 定时任务调度日志（若依 /monitor/jobLog）。
 */
@RestController("rySysJobLogController")
@RequestMapping("/monitor/jobLog")
public class SysJobLogController extends BaseController
{
    private final RyJobService jobService;

    public SysJobLogController(RyJobService jobService)
    {
        this.jobService = jobService;
    }

    /** 查询调度日志列表。 */
    @GetMapping("/list")
    public TableDataInfo list(@RequestParam(value = "pageNum", defaultValue = "1") Integer pageNum,
            @RequestParam(value = "pageSize", defaultValue = "10") Integer pageSize,
            @RequestParam(value = "jobName", required = false) String jobName,
            @RequestParam(value = "jobGroup", required = false) String jobGroup,
            @RequestParam(value = "status", required = false) String status)
    {
        long total = jobService.countJobLog(jobName, jobGroup, status);
        List<Map<String, Object>> rows = jobService.selectJobLogList(jobName, jobGroup, status, pageNum, pageSize);
        TableDataInfo dataTable = new TableDataInfo();
        dataTable.setCode(HttpStatus.SUCCESS);
        dataTable.setMsg("查询成功");
        dataTable.setRows(rows);
        dataTable.setTotal(total);
        return dataTable;
    }

    /** 清空调度日志。 */
    @DeleteMapping("/clean")
    public AjaxResult clean()
    {
        jobService.cleanJobLog();
        return success();
    }

    /** 删除调度日志，支持逗号分隔多个编号。 */
    @DeleteMapping("/{jobLogIds}")
    public AjaxResult remove(@PathVariable("jobLogIds") String jobLogIds)
    {
        if (StringUtils.isEmpty(jobLogIds))
        {
            return error("日志编号不能为空");
        }
        try
        {
            List<Long> ids = new ArrayList<>();
            for (String item : jobLogIds.split(","))
            {
                if (StringUtils.isNotEmpty(item))
                {
                    ids.add(Long.valueOf(item.trim()));
                }
            }
            jobService.deleteJobLogByIds(ids);
            return success();
        }
        catch (Exception e)
        {
            return error(e.getMessage());
        }
    }
}
