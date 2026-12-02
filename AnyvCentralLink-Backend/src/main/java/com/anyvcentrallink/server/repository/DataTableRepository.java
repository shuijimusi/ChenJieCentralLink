package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.DataTableEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface DataTableRepository
        extends JpaRepository<DataTableEntity, String>, JpaSpecificationExecutor<DataTableEntity> {
}
