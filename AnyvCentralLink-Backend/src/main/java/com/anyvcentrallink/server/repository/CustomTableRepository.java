package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.CustomTableEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;

public interface CustomTableRepository extends JpaRepository<CustomTableEntity, String>,
        JpaSpecificationExecutor<CustomTableEntity> {

    boolean existsByNameIgnoreCase(String name);

    List<CustomTableEntity> findByFolder(String folder);
}
