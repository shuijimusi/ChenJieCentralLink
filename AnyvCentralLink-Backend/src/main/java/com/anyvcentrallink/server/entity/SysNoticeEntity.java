package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 通知公告（对齐若依 sys_notice）。 */
@Entity
@Table(name = "sys_notice")
@Getter
@Setter
@NoArgsConstructor
public class SysNoticeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "notice_id")
    private Integer noticeId;

    @Column(name = "notice_title")
    private String noticeTitle;

    @Column(name = "notice_type")
    private String noticeType;

    @Column(name = "notice_content")
    private String noticeContent;

    private String status;

    @Column(name = "create_by")
    private String createBy;

    @Column(name = "create_time")
    private String createTime;

    @Column(name = "update_by")
    private String updateBy;

    @Column(name = "update_time")
    private String updateTime;

    private String remark;
}
