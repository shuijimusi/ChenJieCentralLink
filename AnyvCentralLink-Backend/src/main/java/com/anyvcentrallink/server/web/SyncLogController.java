package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.entity.DataSourceTableEntity;
import com.anyvcentrallink.server.entity.SyncJobEntity;
import com.anyvcentrallink.server.repository.DataSourceTableRepository;
import com.anyvcentrallink.server.repository.SyncJobRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 同步增量日志：把 sync_jobs 流水按数据表补全名称后供页面统一查看。 */
@RestController
@RequestMapping("/api/sync-logs")
@RequiredArgsConstructor
public class SyncLogController {

    private final SyncJobRepository jobRepository;
    private final DataSourceTableRepository tableRepository;

    @GetMapping
    public List<Map<String, Object>> list(@RequestParam(required = false) String tableId,
                                          @RequestParam(required = false) String status,
                                          @RequestParam(required = false) String jobType,
                                          @RequestParam(required = false) String keyword,
                                          @RequestParam(defaultValue = "500") int limit) {
        List<SyncJobEntity> jobs = tableId == null || tableId.isBlank()
                ? jobRepository.findTop1000ByOrderByStartAtDesc()
                : jobRepository.findTop1000ByTableIdOrderByStartAtDesc(tableId);
        Map<String, DataSourceTableEntity> tables = tableRepository
                .findAllById(jobs.stream().map(SyncJobEntity::getTableId).distinct().toList())
                .stream()
                .collect(Collectors.toMap(DataSourceTableEntity::getId, Function.identity(), (a, b) -> a));
        String kw = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        List<Map<String, Object>> result = new ArrayList<>();
        int max = Math.max(1, Math.min(limit, 1000));
        for (SyncJobEntity job : jobs) {
            DataSourceTableEntity table = tables.get(job.getTableId());
            String display = table == null ? "" : (table.getDisplayName() == null || table.getDisplayName().isBlank()
                    ? table.getTableName() : table.getDisplayName());
            String raw = table == null ? "" : table.getTableName();
            String connection = table == null ? "" : table.getConnectionName();
            String database = table == null ? "" : table.getDatabaseName();
            String message = job.getMessage() == null ? "" : job.getMessage();
            if (status != null && !status.isBlank() && !"all".equalsIgnoreCase(status)
                    && !status.equalsIgnoreCase(job.getStatus())) {
                continue;
            }
            if (jobType != null && !jobType.isBlank() && !"all".equalsIgnoreCase(jobType)
                    && !jobType.equalsIgnoreCase(job.getJobType())) {
                continue;
            }
            if (!kw.isEmpty()) {
                String haystack = (display + " " + raw + " " + connection + " " + database + " " + message)
                        .toLowerCase(Locale.ROOT);
                if (!haystack.contains(kw)) {
                    continue;
                }
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", job.getId());
            item.put("tableId", job.getTableId());
            item.put("jobType", job.getJobType());
            item.put("status", job.getStatus());
            item.put("startAt", job.getStartAt());
            item.put("endAt", job.getEndAt());
            item.put("rowsAffected", job.getRowsAffected());
            item.put("message", message);
            item.put("tableName", raw);
            item.put("displayName", display);
            item.put("connectionName", connection);
            item.put("databaseName", database);
            result.add(item);
            if (result.size() >= max) {
                break;
            }
        }
        return result;
    }
}
