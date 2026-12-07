package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.service.AppPageBuilderService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 应用管理页的 AI 生成入口：与 MCP 工具 app_page_builder 共用同一套改造逻辑。 */
@RestController
@RequestMapping("/api/apps/{appId}/page")
@RequiredArgsConstructor
public class AppPageController {

    private final AppPageBuilderService pageBuilderService;

    @GetMapping("/context")
    public Map<String, Object> context(@PathVariable String appId,
                                       @RequestParam(required = false) String resourceKey) {
        return pageBuilderService.context(appId, resourceKey);
    }

    @GetMapping("/skeleton")
    public Map<String, Object> skeleton() {
        return Map.of("skeleton", pageBuilderService.skeleton(), "sdk", pageBuilderService.branchScript());
    }

    @PostMapping("/validate")
    public Map<String, Object> validate(@PathVariable String appId, @RequestBody PageRequest body) {
        return pageBuilderService.validate(appId, body.html(), body.resourceKey());
    }

    @PostMapping("/build")
    public Map<String, Object> build(@PathVariable String appId, @RequestBody PageRequest body) {
        return pageBuilderService.build(appId, body.html(), body.resourceKey(),
                Boolean.TRUE.equals(body.keepPreviewData()));
    }

    public record PageRequest(String html, String resourceKey, Boolean keepPreviewData) {
    }
}
