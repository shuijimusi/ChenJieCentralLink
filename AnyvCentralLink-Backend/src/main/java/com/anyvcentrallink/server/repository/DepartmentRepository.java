package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.DepartmentEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface DepartmentRepository extends JpaRepository<DepartmentEntity, String> {

    Optional<DepartmentEntity> findFirstByNameIgnoreCase(String name);
}
