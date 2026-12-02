package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.CustomTableFieldEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CustomTableFieldRepository extends JpaRepository<CustomTableFieldEntity, String> {

    List<CustomTableFieldEntity> findByTableIdOrderByFieldOrderAsc(String tableId);

    void deleteByTableId(String tableId);
}
