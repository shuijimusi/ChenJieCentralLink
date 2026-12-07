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

    /** 前端展示用：已保存密码时返回 ......，不返回明文。 */
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
    public String getPasswordMask() {
        return password == null || password.isBlank() ? "" : "......";
    }

    /** database：数据库连接；kingdee：金蝶等第三方应用连接。 */
    private String category;

    /** 扩展配置已从界面移除，仅保留字段兼容历史数据，不再回传前端。 */
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
    @Column(name = "config_json", columnDefinition = "NVARCHAR(MAX)")
    private String configJson;

    /** 增量同步方式：CDC。 */
    @Column(name = "sync_mode")
    private String syncMode;

    /** 允许的 SQL 类型：SELECT 固定开启，INSERT/UPDATE/DELETE 可勾选。 */
    @Column(name = "sql_types")
    private String sqlTypes;

    /** 同步配置（JSON）：采集间隔、变更表保留天数、副本库名、增量字段等。 */
    @Column(name = "sync_options", columnDefinition = "NVARCHAR(MAX)")
    private String syncOptions;

    /** 账套编码：同公司多账套（JHYH / LST / THYH）唯一标识，MCP 靠它定位。 */
    @Column(name = "account_set_code")
    private String accountSetCode;

    /** 账套名称：金华亚虎 / 罗赛特 / 泰国亚虎。 */
    @Column(name = "account_set_name")
    private String accountSetName;

    private String status;
    private String creator;
    private String updatedAt;
}
