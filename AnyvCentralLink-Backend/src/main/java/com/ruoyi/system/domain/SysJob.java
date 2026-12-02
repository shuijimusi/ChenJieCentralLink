package com.ruoyi.system.domain;

import java.io.Serializable;
import lombok.Data;

/**
 * 定时任务（ry_sys_job）。
 */
@Data
public class SysJob implements Serializable
{
    private static final long serialVersionUID = 1L;

    private Long jobId;
    private String jobName;
    private String jobGroup;
    private String invokeTarget;
    private String cronExpression;
    private String misfirePolicy;
    private String concurrent;
    private String status;
    private String createBy;
    private String createTime;
    private String updateBy;
    private String updateTime;
    private String remark;

    /** 下次执行时间（列表/详情计算，不落库）。 */
    private String nextValidTime;
}
