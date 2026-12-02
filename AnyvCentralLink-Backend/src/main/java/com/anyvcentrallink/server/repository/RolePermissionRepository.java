package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.RolePermissionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RolePermissionRepository extends JpaRepository<RolePermissionEntity, Long> {

    List<RolePermissionEntity> findByRoleId(String roleId);

    void deleteByRoleId(String roleId);
}
