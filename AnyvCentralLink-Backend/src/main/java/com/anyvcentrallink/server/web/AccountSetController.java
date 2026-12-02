package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.service.AccountSetService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 账套目录：同公司多账套的编码 / 名称 / 库名对照，供前端与智能体配置 MCP 时选择。 */
@RestController
@RequestMapping("/api/account-sets")
@RequiredArgsConstructor
public class AccountSetController {

    private final AccountSetService accountSetService;

    @GetMapping
    public List<Map<String, Object>> list() {
        return accountSetService.catalog();
    }
}
