package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "data_connections")
@Getter
@Setter
@NoArgsConstructor
public class DataConnectionEntity {

    @Id
    private String id;

    private String name;
    private String type;
    private String host;
    private String port;

    @Column(name = "db_name")
    private String database;

    private String username;

    /** 数据库密码 / 第三方应用密钥，仅后端使用，不主动回传前端。 */
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
    private String password;

    /** database：数据库连接；kingdee：金蝶等第三方应用连接。 */
    private String category;

    @Column(name = "config_json", columnDefinition = "NVARCHAR(MAX)")
    private String configJson;

    /** 增量同步方式：CDC / PUBSUB（订阅发布）。 */
    @Column(name = "sync_mode")
    private String syncMode;

    /** 订阅发布的具体实现：SUB_TRIGGER / SUB_REPLICATION。 */
    @Column(name = "pubsub_type")
    private String pubsubType;

    /** 同步配置（JSON）：采集间隔、变更表保留天数、副本库名、增量字段等。 */
    @Column(name = "sync_options", columnDefinition = "NVARCHAR(MAX)")
    private String syncOptions;

    /** 账套编码：同公司多账套（JHYH / LST / THYH）唯一标识，MCP 靠它定位。 */
    @Column(name = "account_set_code")
    private String accountSetCode;

    /** 账套名称：金华亚虎 / 罗赛特 / 泰国亚虎。 */
    @Column(name = "account_set_name")
    private String accountSetName;

    /** 表别名前缀（仅数据源数据生效）：如「金华亚虎」，表显示名 = 前缀 + 字典别名/表名 */
    @Column(name = "table_prefix")
    private String tablePrefix;

    private String status;
    private String creator;
    private String updatedAt;
}
