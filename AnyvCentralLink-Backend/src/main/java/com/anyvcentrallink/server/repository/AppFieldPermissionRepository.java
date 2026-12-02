package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.AppFieldPermissionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public interface AppFieldPermissionRepository extends JpaRepository<AppFieldPermissionEntity, String> {

    List<AppFieldPermissionEntity> findByAppIdOrderByTableNameAscFieldNameAsc(String appId);

    @Transactional
    void deleteByAppId(String appId);
}
