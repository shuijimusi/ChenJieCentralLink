package com.anyvcentrallink.server.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "roles")
@Getter
@Setter
@NoArgsConstructor
public class RoleEntity {

    @Id
    private String id;

    private String name;
    private String code;
    private String description;
    private Integer memberCount;
    private Integer permissionCount;
    private Boolean builtin;
    private String updatedAt;
}
