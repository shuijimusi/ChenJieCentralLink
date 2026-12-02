package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 定时任务（对齐若依 sys_job）。 */
@Entity
@Table(name = "sys_job")
@Getter
@Setter
@NoArgsConstructor
public class SysJobEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "job_id")
    private Integer jobId;

    @Column(name = "job_name")
    private String jobName;

    @Column(name = "job_group")
    private String jobGroup;

    @Column(name = "invoke_target")
    private String invokeTarget;

    @Column(name = "cron_expression")
    private String cronExpression;

    @Column(name = "misfire_policy")
    private String misfirePolicy;

    private String concurrent;
    private String status;
    private String remark;

    @Column(name = "create_by")
    private String createBy;

    @Column(name = "create_time")
    private String createTime;

    @Column(name = "update_by")
    private String updateBy;

    @Column(name = "update_time")
    private String updateTime;
}
