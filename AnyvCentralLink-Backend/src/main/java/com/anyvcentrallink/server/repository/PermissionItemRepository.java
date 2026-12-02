package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.PermissionItemEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PermissionItemRepository extends JpaRepository<PermissionItemEntity, String> {

    List<PermissionItemEntity> findByModuleKeyOrderBySortOrderAsc(String moduleKey);
}
