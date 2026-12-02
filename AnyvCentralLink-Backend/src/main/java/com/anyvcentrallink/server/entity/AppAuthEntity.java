package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "app_auths")
@Getter
@Setter
@NoArgsConstructor
public class AppAuthEntity {

    @Id
    private String id;

    private String appName;
    private String appId;

    @Column(name = "scope_text")
    private String scope;

    private String grantedBy;
    private String grantedAt;
    private String status;
}
