package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.McpFolderEntity;
import com.anyvcentrallink.server.entity.McpToolEntity;
import com.anyvcentrallink.server.repository.McpFolderRepository;
import com.anyvcentrallink.server.repository.McpToolRepository;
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

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** MCP 工具目录树：重命名/移动/删除会同步更新工具的 folder。 */
@RestController
@RequestMapping("/api/mcp-folders")
@RequiredArgsConstructor
public class McpFolderController {

    private final McpFolderRepository repo;
    private final McpToolRepository toolRepo;

    @GetMapping
    public List<McpFolderEntity> list() {
        return repo.findAll(Sort.by("path"));
    }

    @PostMapping
    @Transactional
    public List<McpFolderEntity> add(@RequestBody PathRequest body) {
        String path = normalize(body.path());
        if (!path.isEmpty()) {
            ensureParents(path);
        }
        return list();
    }

    @PutMapping("/rename")
    @Transactional
    public List<McpFolderEntity> rename(@RequestBody RenameRequest body) {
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
    public List<McpFolderEntity> move(@RequestBody MoveRequest body) {
        String oldPath = normalize(body.oldPath());
        String target = normalize(body.targetPath());
        if (oldPath.isEmpty() || target.equals(oldPath) || target.startsWith(oldPath + "/")) {
            return list();
        }
        String name = leafOf(oldPath);
        String newPath = target.isEmpty() ? name : target + "/" + name;
        if (!oldPath.equals(newPath)) {
            replacePath(oldPath, newPath);
        }
        return list();
    }

    @DeleteMapping
    @Transactional
    public List<McpFolderEntity> remove(@RequestParam String path) {
        String normalized = normalize(path);
        if (normalized.isEmpty()) {
            return list();
        }
        List<McpFolderEntity> folders = repo.findAll().stream()
                .filter(item -> sameOrChild(item.getPath(), normalized))
                .toList();
        repo.deleteAll(folders);
        List<McpToolEntity> tools = toolRepo.findAll().stream()
                .filter(item -> sameOrChild(item.getFolder(), normalized))
                .toList();
        toolRepo.deleteAll(tools);
        return list();
    }

    private void replacePath(String oldPath, String newPath) {
        List<McpFolderEntity> folders = repo.findAll().stream()
                .filter(item -> sameOrChild(item.getPath(), oldPath))
                .toList();
        for (McpFolderEntity folder : folders) {
            folder.setPath(newPath + folder.getPath().substring(oldPath.length()));
        }
        repo.saveAll(folders);
        List<McpToolEntity> tools = toolRepo.findAll().stream()
                .filter(item -> sameOrChild(item.getFolder(), oldPath))
                .toList();
        for (McpToolEntity tool : tools) {
            tool.setFolder(newPath + tool.getFolder().substring(oldPath.length()));
        }
        toolRepo.saveAll(tools);
    }

    private void ensureParents(String path) {
        Set<String> existing = new HashSet<>();
        repo.findAll().forEach(item -> existing.add(item.getPath()));
        StringBuilder current = new StringBuilder();
        for (String part : path.split("/")) {
            if (part.isBlank()) {
                continue;
            }
            if (current.length() > 0) {
                current.append('/');
            }
            current.append(part);
            String value = current.toString();
            if (existing.add(value)) {
                McpFolderEntity folder = new McpFolderEntity();
                folder.setId("mf" + System.nanoTime());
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

    private static String leafOf(String path) {
        return path.contains("/") ? path.substring(path.lastIndexOf('/') + 1) : path;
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
