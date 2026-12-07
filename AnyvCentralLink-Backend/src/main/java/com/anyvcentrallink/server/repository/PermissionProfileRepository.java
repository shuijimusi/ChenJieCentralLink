package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.PermissionProfileEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PermissionProfileRepository extends JpaRepository<PermissionProfileEntity, String> {

    List<PermissionProfileEntity> findAllByOrderByUpdatedAtDesc();

    Optional<PermissionProfileEntity> findFirstByBrandAndDatabaseName(String brand, String databaseName);

    List<PermissionProfileEntity> findByConnectionId(String connectionId);
}
