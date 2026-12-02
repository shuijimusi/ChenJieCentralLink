package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "audit_logs")
@Getter
@Setter
@NoArgsConstructor
public class AuditLogEntity {

    @Id
    private String id;

    @Column(name = "log_time")
    private String time;

    @Column(name = "user_name")
    private String user;

    @Column(name = "module_name")
    private String module;

    @Column(name = "action_name")
    private String action;

    @Column(name = "target_name")
    private String target;

    private String result;
    private Integer duration;
    private String detail;
    private String orgName;
}
