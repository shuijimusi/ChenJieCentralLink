package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.DataFolderEntity;
import com.anyvcentrallink.server.entity.DataTableEntity;
import com.anyvcentrallink.server.repository.DataFolderRepository;
import com.anyvcentrallink.server.repository.DataTableRepository;
import lombok.RequiredArgsConstructor;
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

import java.util.List;

/** 企业数据目录树：目录路径独立落库，重命名与移动会同步更新目录下的数据表。 */
@RestController
@RequestMapping("/api/data-folders")
@RequiredArgsConstructor
public class DataFolderController {

    private final DataFolderRepository repo;
    private final DataTableRepository tableRepo;

    @GetMapping
    public List<DataFolderEntity> list() {
        return repo.findAll(Sort.by("path"));
    }

    @PostMapping
    @Transactional
    public List<DataFolderEntity> add(@RequestBody PathRequest body) {
        String path = normalize(body.path());
        if (!path.isEmpty()) {
            ensureParents(path);
        }
        return list();
    }

    @PutMapping("/rename")
    @Transactional
    public List<DataFolderEntity> rename(@RequestBody RenameRequest body) {
        String oldPath = normalize(body.oldPath());
        String name = normalizeName(body.newName());
        if (oldPath.isEmpty() || name.isEmpty()) {
            return list();
        }
        String parent = parentOf(oldPath);
        String newPath = parent.isEmpty() ? name : parent + "/" + name;
        if (!oldPath.equals(newPath)) {
            replacePath(oldPath, newPath);
        }
        return list();
    }

    @PutMapping("/move")
    @Transactional
    public List<DataFolderEntity> move(@RequestBody MoveRequest body) {
        String oldPath = normalize(body.oldPath());
        String target = normalize(body.targetPath());
        if (oldPath.isEmpty() || target.equals(oldPath) || target.startsWith(oldPath + "/")) {
            return list();
        }
        String name = oldPath.contains("/") ? oldPath.substring(oldPath.lastIndexOf('/') + 1) : oldPath;
        String newPath = target.isEmpty() ? name : target + "/" + name;
        if (!oldPath.equals(newPath)) {
            replacePath(oldPath, newPath);
        }
        return list();
    }

    @DeleteMapping
    @Transactional
    public List<DataFolderEntity> remove(@RequestParam String path) {
        String normalized = normalize(path);
        if (normalized.isEmpty()) {
            return list();
        }
        List<DataFolderEntity> folders = repo.findAll().stream()
                .filter(item -> sameOrChild(item.getPath(), normalized))
                .toList();
        repo.deleteAll(folders);
        List<DataTableEntity> tables = tableRepo.findAll().stream()
                .filter(item -> sameOrChild(item.getFolder(), normalized))
                .toList();
        tableRepo.deleteAll(tables);
        return list();
    }

    private void replacePath(String oldPath, String newPath) {
        List<DataFolderEntity> folders = repo.findAll().stream()
                .filter(item -> sameOrChild(item.getPath(), oldPath))
                .toList();
        for (DataFolderEntity folder : folders) {
            folder.setPath(newPath + folder.getPath().substring(oldPath.length()));
        }
        repo.saveAll(folders);
        List<DataTableEntity> tables = tableRepo.findAll().stream()
                .filter(item -> sameOrChild(item.getFolder(), oldPath))
                .toList();
        for (DataTableEntity table : tables) {
            String folder = newPath + table.getFolder().substring(oldPath.length());
            table.setFolder(folder);
            table.setLocation("全部企业数据/" + folder);
        }
        tableRepo.saveAll(tables);
    }

    private void ensureParents(String path) {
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
            boolean exists = repo.findAll().stream().anyMatch(item -> value.equals(item.getPath()));
            if (!exists) {
                DataFolderEntity folder = new DataFolderEntity();
                folder.setId("f" + System.nanoTime());
                folder.setPath(value);
                folder.setCreatedAt(TimeUtil.now());
                repo.save(folder);
            }
        }
    }

    private static boolean sameOrChild(String value, String path) {
        return value != null && (value.equals(path) || value.startsWith(path + "/"));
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

    private static String parentOf(String path) {
        return path.contains("/") ? path.substring(0, path.lastIndexOf('/')) : "";
    }

    public record PathRequest(String path) {
    }

    public record RenameRequest(String oldPath, String newName) {
    }

    public record MoveRequest(String oldPath, String targetPath) {
    }
}
