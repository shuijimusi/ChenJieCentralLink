package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.AppDownloadEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;

public interface AppDownloadRepository extends JpaRepository<AppDownloadEntity, String>,
        JpaSpecificationExecutor<AppDownloadEntity> {

    List<AppDownloadEntity> findByStatusOrderByUpdatedAtDesc(String status);
}
