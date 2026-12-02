package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.RoleEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoleRepository extends JpaRepository<RoleEntity, String> {
}
