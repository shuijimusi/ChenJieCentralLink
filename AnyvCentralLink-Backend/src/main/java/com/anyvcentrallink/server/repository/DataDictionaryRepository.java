package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.DataDictionaryEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public interface DataDictionaryRepository extends JpaRepository<DataDictionaryEntity, String> {

    List<DataDictionaryEntity> findByTableIdOrderByFieldNameAsc(String tableId);

    List<DataDictionaryEntity> findByDatabaseName(String databaseName);

    @Transactional
    void deleteByTableId(String tableId);
}
