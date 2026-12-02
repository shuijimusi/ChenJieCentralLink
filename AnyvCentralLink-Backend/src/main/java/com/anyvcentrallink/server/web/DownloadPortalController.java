package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.entity.AppDownloadEntity;
import com.anyvcentrallink.server.repository.AppDownloadRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/** 应用下载页（公开）：/download 页面与 /download/{id} 安装包下载。 */
@RestController
@RequiredArgsConstructor
public class DownloadPortalController {

    private final AppDownloadRepository repository;
    private final AppDownloadController downloadController;

    @GetMapping("/download")
    public ResponseEntity<String> page() {
        try {
            ClassPathResource resource = new ClassPathResource("templates/download-portal.html");
            String html = new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            return ResponseEntity.ok()
                    .cacheControl(CacheControl.noCache())
                    .contentType(MediaType.TEXT_HTML)
                    .body(html);
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "下载页读取失败");
        }
    }

    @GetMapping("/download/{id}")
    public ResponseEntity<?> download(@PathVariable String id) {
        AppDownloadEntity item = repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "下载应用不存在"));
        if (!"published".equals(item.getStatus())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "该应用暂未开放下载");
        }

        if (item.getFilePath() != null && !item.getFilePath().isBlank()) {
            String stored = Paths.get(item.getFilePath()).getFileName().toString();
            Path file = downloadController.storageDir().resolve(stored);
            if (!Files.isRegularFile(file)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "安装包还没上传，请联系管理员");
            }
            String filename = item.getFileName() == null || item.getFileName().isBlank()
                    ? stored : item.getFileName();
            String fallback = filename.replaceAll("[^A-Za-z0-9._-]", "_");
            String encoded = URLEncoder.encode(filename, StandardCharsets.UTF_8).replace("+", "%20");
            Resource resource = new FileSystemResource(file);
            try {
                return ResponseEntity.ok()
                        .header(HttpHeaders.CONTENT_DISPOSITION,
                                "attachment; filename=\"" + fallback + "\"; filename*=UTF-8''" + encoded)
                        .contentType(MediaType.APPLICATION_OCTET_STREAM)
                        .contentLength(Files.size(file))
                        .body(resource);
            } catch (IOException e) {
                throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "安装包读取失败");
            }
        }

        if (item.getUrl() != null && !item.getUrl().isBlank()) {
            return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(item.getUrl())).build();
        }
        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "该应用暂未上传安装包");
    }
}
