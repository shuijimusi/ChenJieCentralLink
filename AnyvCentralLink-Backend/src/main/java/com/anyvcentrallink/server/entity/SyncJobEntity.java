package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 同步任务流水：轻量 MQ 消费结果的持久化记录。 */
@Entity
@Table(name = "sync_jobs")
@Getter
@Setter
@NoArgsConstructor
public class SyncJobEntity {

    @Id
    private String id;

    @Column(name = "table_id")
    private String tableId;

    @Column(name = "job_type")
    private String jobType;

    private String status;

    @Column(name = "start_at")
    private String startAt;

    @Column(name = "end_at")
    private String endAt;

    @Column(name = "rows_affected")
    private Integer rowsAffected;

    private String message;
}
