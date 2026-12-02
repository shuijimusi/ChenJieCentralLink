package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.DataPermissionSourceEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface DataPermissionSourceRepository extends JpaRepository<DataPermissionSourceEntity, String> {

    Optional<DataPermissionSourceEntity> findFirstByTargetDatabaseAndTargetTable(String targetDatabase, String targetTable);
}
