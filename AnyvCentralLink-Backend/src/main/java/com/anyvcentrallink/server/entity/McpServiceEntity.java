package com.anyvcentrallink.server.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "mcp_services")
@Getter
@Setter
@NoArgsConstructor
public class McpServiceEntity {

    @Id
    private String id;

    private String name;
    private String endpoint;
    private Integer toolCount;
    private String status;
    private String publishedAt;
    private String description;
}
