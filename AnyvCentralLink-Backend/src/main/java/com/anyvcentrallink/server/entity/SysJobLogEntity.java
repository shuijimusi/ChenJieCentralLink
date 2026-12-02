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

/** 定时任务日志（对齐若依 sys_job_log）。 */
@Entity
@Table(name = "sys_job_log")
@Getter
@Setter
@NoArgsConstructor
public class SysJobLogEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "job_log_id")
    private Integer jobLogId;

    @Column(name = "job_name")
    private String jobName;

    @Column(name = "job_group")
    private String jobGroup;

    @Column(name = "invoke_target")
    private String invokeTarget;

    @Column(name = "job_message")
    private String jobMessage;

    private String status;

    @Column(name = "exception_info")
    private String exceptionInfo;

    @Column(name = "create_time")
    private String createTime;
}
