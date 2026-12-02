package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.ErpFieldPermissionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;

public interface ErpFieldPermissionRepository
        extends JpaRepository<ErpFieldPermissionEntity, String>, JpaSpecificationExecutor<ErpFieldPermissionEntity> {

    List<ErpFieldPermissionEntity> findBySourceDatabase(String sourceDatabase);

    long countBySourceDatabase(String sourceDatabase);
}
