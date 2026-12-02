package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "login_logs")
@Getter
@Setter
@NoArgsConstructor
public class LoginLogEntity {

    @Id
    private String id;

    @Column(name = "log_time")
    private String time;

    @Column(name = "user_name")
    private String user;

    private String account;
    private String ip;
    private String location;
    private String device;
    private String result;
    private String message;
    private String realName;
    private String loginType;
    private String exitTime;
}
