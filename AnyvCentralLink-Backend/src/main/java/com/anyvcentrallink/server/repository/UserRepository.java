package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.UserEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;

public interface UserRepository extends JpaRepository<UserEntity, Integer>, JpaSpecificationExecutor<UserEntity> {

    long countByStatus(String status);

    Optional<UserEntity> findFirstByUsername(String username);

    Optional<UserEntity> findFirstByRealnameIgnoreCase(String realname);

    boolean existsByUsernameIgnoreCase(String username);
}
