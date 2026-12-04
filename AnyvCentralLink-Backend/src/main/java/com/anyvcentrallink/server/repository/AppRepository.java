package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.AppEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;

public interface AppRepository extends JpaRepository<AppEntity, String>, JpaSpecificationExecutor<AppEntity> {

    Optional<AppEntity> findByRouteNameAndId(String routeName, String id);

    Optional<AppEntity> findByRouteName(String routeName);

    boolean existsByRouteName(String routeName);
}
