package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "permission_items")
@Getter
@Setter
@NoArgsConstructor
public class PermissionItemEntity {

    @Id
    @Column(name = "item_key")
    private String key;

    private String moduleKey;
    private String name;
    private String code;
    private Integer sortOrder;
}
