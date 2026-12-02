package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.DataConnectionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface DataConnectionRepository
        extends JpaRepository<DataConnectionEntity, String>, JpaSpecificationExecutor<DataConnectionEntity> {
}
