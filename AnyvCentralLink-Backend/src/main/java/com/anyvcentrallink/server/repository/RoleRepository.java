package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.RoleEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RoleRepository extends JpaRepository<RoleEntity, String> {

    Optional<RoleEntity> findFirstByNameIgnoreCase(String name);
}
