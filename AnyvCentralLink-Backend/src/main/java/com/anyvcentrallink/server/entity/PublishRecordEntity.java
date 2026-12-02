package com.anyvcentrallink.server.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "publish_records")
@Getter
@Setter
@NoArgsConstructor
public class PublishRecordEntity {

    @Id
    private String id;

    private String name;
    private String type;
    private String version;
    private String applicant;
    private String department;
    private String status;
    private String applyAt;
    private String publishedAt;
    private String description;
}
