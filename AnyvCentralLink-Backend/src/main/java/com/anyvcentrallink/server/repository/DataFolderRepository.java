package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.DataFolderEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DataFolderRepository extends JpaRepository<DataFolderEntity, String> {
}
