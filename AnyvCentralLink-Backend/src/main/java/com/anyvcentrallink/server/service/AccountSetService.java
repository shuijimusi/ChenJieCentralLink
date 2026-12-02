package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.entity.DataConnectionEntity;
import com.anyvcentrallink.server.repository.DataConnectionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 账套解析：同公司多账套（金华亚虎 / 罗赛特 / 泰国亚虎）落地为「一个账套 = 一条主数据库连接」。
 * <p>
 * 账套编码取自 data_connections.account_set_code（未填时回退库名），名称取 account_set_name（回退连接名）。
 * MCP 侧用账套编码把技能、表、pkl 限定在同一个账套内，避免同名表串账套。
 */
@Service
@RequiredArgsConstructor
public class AccountSetService {

    private final DataConnectionRepository connectionRepository;

    public record AccountSet(String code, String name, String connectionId,
                             String database, String host, String category) {
    }

    /** 全部账套（同编码只保留一条，优先有库名的连接）。 */
    public List<AccountSet> list() {
        Map<String, AccountSet> result = new LinkedHashMap<>();
        for (DataConnectionEntity connection : connectionRepository.findAll()) {
            if ("internal".equalsIgnoreCase(connection.getCategory())) {
                continue;
            }
            String database = connection.getDatabase();
            if (database == null || database.isBlank()) {
                continue;
            }
            String code = codeOf(connection);
            result.putIfAbsent(code.toLowerCase(Locale.ROOT), new AccountSet(
                    code, nameOf(connection), connection.getId(), database,
                    connection.getHost(), connection.getCategory()));
        }
        return new ArrayList<>(result.values());
    }

    /** 按账套编码 / 名称 / 库名 / 连接 ID 解析，忽略大小写。 */
    public AccountSet find(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String target = value.trim().toLowerCase(Locale.ROOT);
        for (AccountSet account : list()) {
            if (account.code().toLowerCase(Locale.ROOT).equals(target)
                    || account.name().toLowerCase(Locale.ROOT).equals(target)
                    || account.database().toLowerCase(Locale.ROOT).equals(target)
                    || account.connectionId().equalsIgnoreCase(target)) {
                return account;
            }
        }
        return null;
    }

    /** 按数据库名反查账套（旧调用只传 database 时用）。 */
    public AccountSet findByDatabase(String database) {
        if (database == null || database.isBlank()) {
            return null;
        }
        for (AccountSet account : list()) {
            if (account.database().equalsIgnoreCase(database.trim())) {
                return account;
            }
        }
        return null;
    }

    public String codeOf(DataConnectionEntity connection) {
        if (connection.getAccountSetCode() != null && !connection.getAccountSetCode().isBlank()) {
            return connection.getAccountSetCode().trim();
        }
        if (connection.getDatabase() != null && !connection.getDatabase().isBlank()) {
            return connection.getDatabase().trim();
        }
        return connection.getId();
    }

    public String nameOf(DataConnectionEntity connection) {
        if (connection.getAccountSetName() != null && !connection.getAccountSetName().isBlank()) {
            return connection.getAccountSetName().trim();
        }
        return connection.getName();
    }

    /** 给前端/智能体展示的账套目录。 */
    public List<Map<String, Object>> catalog() {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (AccountSet account : list()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("code", account.code());
            row.put("name", account.name());
            row.put("database", account.database());
            row.put("connectionId", account.connectionId());
            row.put("host", account.host());
            row.put("category", account.category());
            rows.add(row);
        }
        return rows;
    }
}
