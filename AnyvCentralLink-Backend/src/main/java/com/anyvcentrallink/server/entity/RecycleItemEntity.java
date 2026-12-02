package com.anyvcentrallink.server.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "recycle_items")
@Getter
@Setter
@NoArgsConstructor
public class RecycleItemEntity {

    @Id
    private String id;

    private String name;
    private String type;
    private String origin;
    private String deletedBy;
    private String deletedAt;
    private Integer expireDays;
    private String creator;
    private String path;
}
