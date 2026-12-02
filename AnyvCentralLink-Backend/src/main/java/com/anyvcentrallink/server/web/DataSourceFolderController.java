package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.DataSourceFolderEntity;
import com.anyvcentrallink.server.entity.DataSourceTableEntity;
import com.anyvcentrallink.server.repository.DataSourceFolderRepository;
import com.anyvcentrallink.server.repository.DataSourceTableRepository;
import com.anyvcentrallink.server.service.PklService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

/** 数据源数据目录树：按数据库隔离文件夹，重命名/移动/删除会同步更新数据源表与磁盘上的 pkl。 */
@Slf4j
@RestController
@RequestMapping("/api/data-source-folders")
@RequiredArgsConstructor
public class DataSourceFolderController {

    private final DataSourceFolderRepository repo;
    private final DataSourceTableRepository tableRepo;
    private final PklService pklService;

    @GetMapping
    public List<DataSourceFolderEntity> list(@RequestParam(required = false) String database) {
        String db = normalizeDatabase(database);
        if (db.isEmpty()) {
            return repo.findAll(Sort.by("databaseName").and(Sort.by("path")));
        }
        return repo.findByDatabaseNameOrderByPath(db);
    }

    @PostMapping
    @Transactional
    public List<DataSourceFolderEntity> add(@RequestBody PathRequest body) {
        String database = normalizeDatabase(body.database());
        String path = normalize(body.path());
        if (!database.isEmpty() && !path.isEmpty()) {
            ensureParents(database, path);
        }
        return list(database);
    }

    @PutMapping("/rename")
    @Transactional
    public List<DataSourceFolderEntity> rename(@RequestBody RenameRequest body) {
        String database = normalizeDatabase(body.database());
        String oldPath = normalize(body.oldPath());
        String name = normalizeName(body.newName());
        if (database.isEmpty() || oldPath.isEmpty() || name.isEmpty()) {
            return list(database);
        }
        String parent = parentOf(oldPath);
        String newPath = parent.isEmpty() ? name : parent + "/" + name;
        if (!oldPath.equals(newPath)) {
            replacePath(database, oldPath, newPath);
        }
        return list(database);
    }

    @PutMapping("/move")
    @Transactional
    public List<DataSourceFolderEntity> move(@RequestBody MoveRequest body) {
        String database = normalizeDatabase(body.database());
        String oldPath = normalize(body.oldPath());
        String target = normalize(body.targetPath());
        if (database.isEmpty() || oldPath.isEmpty()
                || target.equals(oldPath) || target.startsWith(oldPath + "/")) {
            return list(database);
        }
        String name = leafOf(oldPath);
        String newPath = target.isEmpty() ? name : target + "/" + name;
        if (!oldPath.equals(newPath)) {
            replacePath(database, oldPath, newPath);
        }
        return list(database);
    }

    @DeleteMapping
    @Transactional
    public List<DataSourceFolderEntity> remove(@RequestParam String database,
                                               @RequestParam String path) {
        String db = normalizeDatabase(database);
        String normalized = normalize(path);
        if (db.isEmpty() || normalized.isEmpty()) {
            return list(db);
        }
        List<DataSourceFolderEntity> folders = repo.findByDatabaseNameOrderByPath(db).stream()
                .filter(item -> sameOrChild(item.getPath(), normalized))
                .toList();
        repo.deleteAll(folders);
        List<DataSourceTableEntity> tables = tableRepo.findByDatabaseName(db).stream()
                .filter(item -> sameOrChild(item.getFolder(), normalized))
                .toList();
        for (DataSourceTableEntity table : tables) {
            deletePkl(table);
        }
        tableRepo.deleteAll(tables);
        return list(db);
    }

    private void replacePath(String database, String oldPath, String newPath) {
        List<DataSourceFolderEntity> folders = repo.findByDatabaseNameOrderByPath(database).stream()
                .filter(item -> sameOrChild(item.getPath(), oldPath))
                .toList();
        for (DataSourceFolderEntity folder : folders) {
            folder.setPath(newPath + folder.getPath().substring(oldPath.length()));
        }
        repo.saveAll(folders);
        List<DataSourceTableEntity> tables = tableRepo.findByDatabaseName(database).stream()
                .filter(item -> sameOrChild(item.getFolder(), oldPath))
                .toList();
        for (DataSourceTableEntity table : tables) {
            String newFolder = newPath + table.getFolder().substring(oldPath.length());
            movePkl(table, newFolder);
            table.setFolder(newFolder);
        }
        tableRepo.saveAll(tables);
    }

    /** 目录迁移时把磁盘上的 pkl 一起挪到新层级，保持「目录树 = 磁盘目录」一致。 */
    private void movePkl(DataSourceTableEntity table, String newFolder) {
        try {
            Path from = pklService.resolve(table.getDatabaseName(), table.getTableName());
            Path to = pklService.resolveForFolder(table.getDatabaseName(), table.getTableName(), newFolder);
            if (!from.equals(to) && Files.exists(from)) {
                Files.createDirectories(to.getParent());
                Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
            }
            if (Files.exists(to)) {
                table.setPklPath(pklService.relative(to));
            }
        } catch (Exception e) {
            log.warn("迁移 pkl 失败 {}.{}: {}", table.getDatabaseName(), table.getTableName(), e.getMessage());
        }
    }

    /** 目录删除时同步删除该目录下所有表的 pkl。 */
    private void deletePkl(DataSourceTableEntity table) {
        try {
            Files.deleteIfExists(pklService.resolve(table.getDatabaseName(), table.getTableName()));
        } catch (Exception e) {
            log.warn("删除 pkl 失败 {}.{}: {}", table.getDatabaseName(), table.getTableName(), e.getMessage());
        }
    }

    private void ensureParents(String database, String path) {
        String[] parts = path.split("/");
        StringBuilder current = new StringBuilder();
        for (String part : parts) {
            if (part.isBlank()) {
                continue;
            }
            if (current.length() > 0) {
                current.append('/');
            }
            current.append(part);
            String value = current.toString();
            boolean exists = repo.findByDatabaseNameOrderByPath(database).stream()
                    .anyMatch(item -> value.equals(item.getPath()));
            if (!exists) {
                DataSourceFolderEntity folder = new DataSourceFolderEntity();
                folder.setId("sf" + System.nanoTime());
                folder.setDatabaseName(database);
                folder.setPath(value);
                folder.setCreatedAt(TimeUtil.now());
                repo.save(folder);
            }
        }
    }

    private static boolean sameOrChild(String value, String path) {
        return value != null && (value.equals(path) || value.startsWith(path + "/"));
    }

    private static String normalizeDatabase(String value) {
        return value == null ? "" : value.trim();
    }

    private static String normalize(String value) {
        if (value == null) {
            return "";
        }
        String text = value.trim().replace('\\', '/');
        while (text.startsWith("/")) {
            text = text.substring(1);
        }
        while (text.endsWith("/")) {
            text = text.substring(0, text.length() - 1);
        }
        return text;
    }

    private static String normalizeName(String value) {
        String text = normalize(value);
        return text.contains("/") ? text.substring(text.lastIndexOf('/') + 1) : text;
    }

    private static String leafOf(String path) {
        return path.contains("/") ? path.substring(path.lastIndexOf('/') + 1) : path;
    }

    private static String parentOf(String path) {
        return path.contains("/") ? path.substring(0, path.lastIndexOf('/')) : "";
    }

    public record PathRequest(String database, String path) {
    }

    public record RenameRequest(String database, String oldPath, String newName) {
    }

    public record MoveRequest(String database, String oldPath, String targetPath) {
    }
}
