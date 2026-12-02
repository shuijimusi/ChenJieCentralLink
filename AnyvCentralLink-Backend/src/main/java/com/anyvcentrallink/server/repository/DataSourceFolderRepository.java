package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.DataSourceFolderEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DataSourceFolderRepository extends JpaRepository<DataSourceFolderEntity, String> {

    List<DataSourceFolderEntity> findByDatabaseNameOrderByPath(String databaseName);
}
