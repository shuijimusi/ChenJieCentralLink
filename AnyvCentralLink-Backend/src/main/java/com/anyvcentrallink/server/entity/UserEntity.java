package com.anyvcentrallink.server.entity;

import com.anyvcentrallink.server.common.StringListConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
public class UserEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    private String username;
    private String realname;

    /** 平台登录密码，默认等于用户名；仅后端使用。 */
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
    private String password;
    private String mobile;
    private String email;
    private String department;

    @Convert(converter = StringListConverter.class)
    @Column(name = "roles_json")
    private List<String> roles;

    /** spec177：管理员标记。管理员独立于角色体系，拥有全部权限。 */
    @Column(name = "is_admin")
    private Boolean admin;

    private String status;

    @Column(name = "last_login")
    private String lastLogin;

    @Column(name = "created_at")
    private String createdAt;
}
