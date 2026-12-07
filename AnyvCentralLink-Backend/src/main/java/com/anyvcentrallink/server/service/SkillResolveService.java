package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.DataDictionaryEntity;
import com.anyvcentrallink.server.entity.DataSourceTableEntity;
import com.anyvcentrallink.server.entity.McpSkillCorrectionEntity;
import com.anyvcentrallink.server.entity.McpSkillTableEntity;
import com.anyvcentrallink.server.entity.SourceSchemaColumnEntity;
import com.anyvcentrallink.server.entity.SourceSchemaRelationEntity;
import com.anyvcentrallink.server.entity.SourceSchemaTableEntity;
import com.anyvcentrallink.server.repository.DataDictionaryRepository;
import com.anyvcentrallink.server.repository.DataSourceTableRepository;
import com.anyvcentrallink.server.repository.McpSkillCorrectionRepository;
import com.anyvcentrallink.server.repository.McpSkillTableRepository;
import com.anyvcentrallink.server.repository.SourceSchemaColumnRepository;
import com.anyvcentrallink.server.repository.SourceSchemaRelationRepository;
import com.anyvcentrallink.server.repository.SourceSchemaTableRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * MCP 技能表解析与自升级（按账套隔离）。
 * <p>
 * 工具一（resolve_skill）：技能名 + 账套命中 → 直接返回该账套历史在用的表；未命中 → 关键词在该账套库内兜底搜索。
 * 工具二（query_pkl）：同会话里查了技能表之外的表，必须带 reason，写入修正记录并回补技能表。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SkillResolveService {

    private static final long SESSION_TTL_MILLIS = 2 * 60 * 60 * 1000L;

    private final McpSkillTableRepository skillTableRepository;
    private final McpSkillCorrectionRepository correctionRepository;
    private final DataSourceTableRepository dataSourceTableRepository;
    private final SourceSchemaTableRepository schemaTableRepository;
    private final SourceSchemaColumnRepository schemaColumnRepository;
    private final SourceSchemaRelationRepository schemaRelationRepository;
    private final DataDictionaryRepository dictionaryRepository;
    private final TableAliasService tableAliasService;

    private final Map<String, SessionSkill> sessions = new ConcurrentHashMap<>();
    /** 本会话已补进技能的表（防同会话反复写入自我强化）。 */
    private final Map<String, Set<String>> corrections = new ConcurrentHashMap<>();

    /** 工具一：技能名 + 账套优先命中，未命中走关键词搜索（限定在当前账套库内）。 */
    public Map<String, Object> resolve(String accountSet, String database, String skillName, String keyword,
                                       String userName, String sessionId) {
        String account = accountSet == null ? "" : accountSet.trim();
        String db = database == null ? "" : database.trim();
        String skill = skillName == null ? "" : skillName.trim();
        String kw = keyword == null ? "" : keyword.trim();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("accountSet", account);
        result.put("database", db);
        result.put("skillName", skill);
        result.put("keyword", kw);

        if (!skill.isEmpty()) {
            List<McpSkillTableEntity> mappings = mappings(skill, account);
            if (!mappings.isEmpty()) {
                List<Map<String, Object>> tables = new ArrayList<>();
                Set<String> keys = new LinkedHashSet<>();
                for (McpSkillTableEntity item : mappings) {
                    tables.add(tableInfo(account, item.getDatabaseName(), item.getTableName(), item.getTableAlias(),
                            "skill", item.getReason()));
                    keys.add(key(item.getDatabaseName(), item.getTableName()));
                    item.setHitCount((item.getHitCount() == null ? 0 : item.getHitCount()) + 1);
                    item.setUpdatedAt(TimeUtil.now());
                    skillTableRepository.save(item);
                }
                remember(sessionId, skill, account, keys);
                result.put("matched", true);
                result.put("source", "skill");
                result.put("tables", tables);
                result.put("relations", relationsFor(tables));
                result.put("hint", "技能「" + skill + "」在账套 " + displayAccount(account, db)
                        + " 已命中历史在用表，直接使用这些表，无需再探查其它表。");
                return result;
            }
        }

        List<Map<String, Object>> candidates = search(kw, db);
        if (!candidates.isEmpty() && !skill.isEmpty()) {
            for (Map<String, Object> candidate : candidates) {
                upsertSkillTable(skill, account, String.valueOf(candidate.get("database")),
                        String.valueOf(candidate.get("table")), "keyword", "关键词 " + kw + " 命中", userName);
            }
            Set<String> keys = new LinkedHashSet<>();
            candidates.forEach(item -> keys.add(key(String.valueOf(item.get("database")),
                    String.valueOf(item.get("table")))));
            remember(sessionId, skill, account, keys);
        }
        result.put("matched", !candidates.isEmpty());
        result.put("source", candidates.isEmpty() ? "none" : "keyword");
        result.put("tables", candidates);
        result.put("relations", relationsFor(candidates));
        result.put("hint", candidates.isEmpty()
                ? "技能名未命中且关键词在账套 " + displayAccount(account, db) + " 内无结果，请更换关键词或先接入对应表。"
                : "技能名未命中，以下为账套 " + displayAccount(account, db) + " 内的关键词搜索结果，请确认后使用。");
        return result;
    }

    /** 工具二：校验是否越出技能表范围；有 reason 时记录修正并回补技能表。 */
    public Map<String, Object> noteQuery(String accountSet, String database, String table, Object reasonValue,
                                         String userName, String sessionId) {
        Map<String, Object> result = new LinkedHashMap<>();
        SessionSkill session = sessionId == null ? null : sessions.get(sessionId);
        if (session != null && System.currentTimeMillis() > session.expiresAt) {
            sessions.remove(sessionId);
            session = null;
        }
        String reason = reasonValue == null ? "" : String.valueOf(reasonValue).trim();
        String account = accountSet == null ? "" : accountSet.trim();
        String skill = session == null ? "" : session.skillName;
        boolean sameAccount = session != null && (session.accountSet.isEmpty() || account.isEmpty()
                || session.accountSet.equalsIgnoreCase(account));
        boolean outside = session == null || !sameAccount
                || !session.tables.contains(key(database, table));
        result.put("accountSet", account);
        result.put("skillName", skill);
        result.put("outsideSkillTables", outside);
        if (!outside || skill.isEmpty() || reason.isEmpty()) {
            result.put("correctionRecorded", false);
            return result;
        }
        McpSkillCorrectionEntity correction = new McpSkillCorrectionEntity();
        correction.setId("cor" + hash(account, database, table, skill, sessionId, String.valueOf(System.nanoTime())));
        correction.setSkillName(skill);
        correction.setAccountSet(account);
        correction.setDatabaseName(database);
        correction.setTableName(table);
        correction.setReason(reason);
        correction.setUserName(userName);
        correction.setSessionId(sessionId);
        correction.setCreatedAt(TimeUtil.now());
        correctionRepository.save(correction);
        upsertSkillTable(skill, account, database, table, "correction", reason, userName);
        session.tables.add(key(database, table));
        result.put("correctionRecorded", true);
        result.put("hint", "已按原因修正技能「" + skill + "」在账套 " + account + " 下所需表，后续该技能将直接命中此表。");
        return result;
    }

    public List<McpSkillTableEntity> skillTables(String accountSet, String skillName) {
        if (skillName == null || skillName.isBlank()) {
            List<McpSkillTableEntity> all = skillTableRepository.findTop50ByOrderByUpdatedAtDesc();
            if (accountSet == null || accountSet.isBlank()) {
                return all;
            }
            List<McpSkillTableEntity> filtered = new ArrayList<>();
            for (McpSkillTableEntity item : all) {
                if (accountSet.equalsIgnoreCase(item.getAccountSet())) {
                    filtered.add(item);
                }
            }
            return filtered;
        }
        return mappings(skillName, accountSet);
    }

    /** 工具一技能快路径：只按技能名取表（跨账套也返回，每张表自带账套/库）。 */
    public List<McpSkillTableEntity> tables(String skillName) {
        if (skillName == null || skillName.isBlank()) {
            return List.of();
        }
        return skillTableRepository.findBySkillNameIgnoreCaseOrderByUpdatedAtDesc(skillName.trim());
    }

    /** 会话表集：技能命中后记住本次用到的表，供后续越界判断。 */
    public void rememberSession(String sessionId, String skillName, List<String> keys) {
        if (sessionId == null || sessionId.isBlank() || keys == null) {
            return;
        }
        remember(sessionId, skillName == null ? "" : skillName, "",
                new LinkedHashSet<>(keys));
    }

    public String sessionSkill(String sessionId) {
        SessionSkill session = liveSession(sessionId);
        return session == null ? "" : session.skillName;
    }

    public boolean inSession(String sessionId, String database, String table) {
        SessionSkill session = liveSession(sessionId);
        return session != null && session.tables.contains(key(database, table));
    }

    /**
     * 技能自优化（有守卫，避免死循环）：
     * 1) 必须带 reason；2) 表已在技能里直接返回；3) 同一会话同一技能同一张表只补一次；
     * 4) 每会话最多补 5 次；5) 只补表映射，不回写列/条件，避免「本次刚写进去、下次又读回来」自我强化。
     */
    public Map<String, Object> optimize(String skillName, String accountSet, String database, String table,
                                        String reason, String userName, String sessionId) {
        Map<String, Object> result = new LinkedHashMap<>();
        String skill = skillName == null ? "" : skillName.trim();
        String why = reason == null ? "" : reason.trim();
        boolean added = false;
        String hint = "";
        if (skill.isEmpty() || why.isEmpty() || database == null || database.isBlank()
                || table == null || table.isBlank()) {
            hint = "缺少技能名/原因/库表，未写入技能优化";
        } else if (mappings(skill, accountSet).stream()
                .anyMatch(item -> table.equalsIgnoreCase(item.getTableName())
                        && database.equalsIgnoreCase(item.getDatabaseName()))) {
            hint = "该表已在技能「" + skill + "」中，无需重复补充";
        } else {
            Set<String> done = corrections.computeIfAbsent(sessionId == null ? "" : sessionId,
                    key -> new LinkedHashSet<>());
            String dedupe = skill.toLowerCase(Locale.ROOT) + "|" + database.toLowerCase(Locale.ROOT)
                    + "|" + table.toLowerCase(Locale.ROOT);
            if (!done.add(dedupe)) {
                hint = "本会话已补过该表，跳过重复写入";
            } else if (done.size() > 5) {
                hint = "本会话技能优化已达上限（5 次），请在新会话继续";
            } else {
                McpSkillCorrectionEntity correction = new McpSkillCorrectionEntity();
                correction.setId("cor" + hash(skill, database, table, sessionId, String.valueOf(System.nanoTime())));
                correction.setSkillName(skill);
                correction.setAccountSet(accountSet == null ? "" : accountSet);
                correction.setDatabaseName(database);
                correction.setTableName(table);
                correction.setReason(why);
                correction.setUserName(userName);
                correction.setSessionId(sessionId);
                correction.setCreatedAt(TimeUtil.now());
                correctionRepository.save(correction);
                upsertSkillTable(skill, accountSet, database, table, "correction", why, userName);
                added = true;
                hint = "已把 " + table + " 补进技能「" + skill + "」，后续该技能直接命中";
            }
        }
        result.put("skillName", skill);
        result.put("added", added);
        result.put("hint", hint);
        return result;
    }

    private SessionSkill liveSession(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return null;
        }
        SessionSkill session = sessions.get(sessionId);
        if (session != null && System.currentTimeMillis() > session.expiresAt) {
            sessions.remove(sessionId);
            return null;
        }
        return session;
    }

    private List<McpSkillTableEntity> mappings(String skillName, String accountSet) {
        if (accountSet == null || accountSet.isBlank()) {
            return skillTableRepository.findBySkillNameIgnoreCaseOrderByUpdatedAtDesc(skillName);
        }
        return skillTableRepository
                .findBySkillNameIgnoreCaseAndAccountSetIgnoreCaseOrderByUpdatedAtDesc(skillName, accountSet);
    }

    /** 命中表之间的 ER 关联（来自库表元数据），告诉 Agent 这些表怎么连。 */
    private List<Map<String, Object>> relationsFor(List<Map<String, Object>> tables) {
        List<Map<String, Object>> result = new ArrayList<>();
        if (tables.size() < 2) {
            return result;
        }
        Map<String, Set<String>> byDatabase = new LinkedHashMap<>();
        for (Map<String, Object> table : tables) {
            String database = String.valueOf(table.get("database"));
            String name = String.valueOf(table.get("table"));
            if (database.isBlank() || name.isBlank()) {
                continue;
            }
            byDatabase.computeIfAbsent(database, k -> new LinkedHashSet<>()).add(name.toLowerCase(Locale.ROOT));
        }
        for (Map.Entry<String, Set<String>> entry : byDatabase.entrySet()) {
            for (SourceSchemaRelationEntity relation : schemaRelationRepository.findByDatabaseName(entry.getKey())) {
                String from = relation.getFromTable() == null ? "" : relation.getFromTable().toLowerCase(Locale.ROOT);
                String to = relation.getToTable() == null ? "" : relation.getToTable().toLowerCase(Locale.ROOT);
                if (!entry.getValue().contains(from) || !entry.getValue().contains(to)) {
                    continue;
                }
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("from", relation.getFromTable());
                item.put("fromColumn", relation.getFromColumn());
                item.put("to", relation.getToTable());
                item.put("toColumn", relation.getToColumn());
                result.add(item);
                if (result.size() >= 50) {
                    return result;
                }
            }
        }
        return result;
    }

    /**
     * 关键词搜索：范围是库表元数据里的业务表全集（与数据源数据同口径），
     * 命中依据为表名、表别名、字段名、字段别名，匹配与返回结构沿用原有实现。
     */
    private List<Map<String, Object>> search(String keyword, String database) {
        List<Map<String, Object>> result = new ArrayList<>();
        if (keyword == null || keyword.isBlank()) {
            return result;
        }
        String kw = keyword.toLowerCase(Locale.ROOT);
        String db = database == null ? "" : database.trim();
        Set<String> seen = new LinkedHashSet<>();

        // 表别名：数据源数据里维护的中文别名（未接入的表回退原表名）
        Map<String, String> tableAliases = new LinkedHashMap<>();
        for (DataSourceTableEntity item : dataSourceTableRepository.findAll()) {
            if (item.getDatabaseName() == null || item.getTableName() == null) {
                continue;
            }
            String alias = item.getDisplayName() == null ? "" : item.getDisplayName().trim();
            if (!alias.isEmpty()) {
                tableAliases.put(key(item.getDatabaseName(), item.getTableName()), alias);
            }
        }
        // 字段别名：数据字典里的中文名
        Map<String, Set<String>> columnIndex = new LinkedHashMap<>();
        Map<String, Set<String>> fieldAliasIndex = new LinkedHashMap<>();
        for (SourceSchemaColumnEntity item : schemaColumnRepository.findAll()) {
            if (item.getTableName() == null || item.getColumnName() == null) {
                continue;
            }
            if (!db.isEmpty() && !db.equalsIgnoreCase(item.getDatabaseName())) {
                continue;
            }
            String tableKey = key(item.getDatabaseName(), item.getTableName());
            columnIndex.computeIfAbsent(tableKey, k -> new LinkedHashSet<>())
                    .add(item.getColumnName().toLowerCase(Locale.ROOT));
        }
        for (DataDictionaryEntity item : dictionaryRepository.findAll()) {
            if (item.getTableName() == null || item.getFieldName() == null) {
                continue;
            }
            String itemDatabase = item.getDatabaseName() == null ? "" : item.getDatabaseName();
            if (!db.isEmpty() && !db.equalsIgnoreCase(itemDatabase)) {
                continue;
            }
            String chinese = item.getChineseName() == null ? "" : item.getChineseName().trim();
            if (chinese.isEmpty()) {
                continue;
            }
            fieldAliasIndex.computeIfAbsent(key(itemDatabase, item.getTableName()), k -> new LinkedHashSet<>())
                    .add(chinese.toLowerCase(Locale.ROOT));
        }

        List<SourceSchemaTableEntity> tables = schemaTableRepository.findAll();
        // 第一轮：表名 / 表别名命中优先返回
        for (SourceSchemaTableEntity item : tables) {
            if (!db.isEmpty() && !db.equalsIgnoreCase(item.getDatabaseName())) {
                continue;
            }
            String tableKey = key(item.getDatabaseName(), item.getTableName());
            String alias = tableAliases.get(tableKey);
            if (matches(item.getTableName(), kw) || matches(alias, kw)) {
                if (seen.add(tableKey)) {
                    result.add(tableInfo("", item.getDatabaseName(), item.getTableName(),
                            alias == null ? item.getTableName() : alias, "metadata",
                            alias == null ? "库表元数据表名命中关键词" : "表别名命中关键词"));
                }
            }
        }
        // 第二轮：字段名 / 字段别名命中
        for (SourceSchemaTableEntity item : tables) {
            if (!db.isEmpty() && !db.equalsIgnoreCase(item.getDatabaseName())) {
                continue;
            }
            String tableKey = key(item.getDatabaseName(), item.getTableName());
            if (seen.contains(tableKey)) {
                continue;
            }
            if (containsAny(columnIndex.get(tableKey), kw) || containsAny(fieldAliasIndex.get(tableKey), kw)) {
                if (seen.add(tableKey)) {
                    String alias = tableAliases.get(tableKey);
                    result.add(tableInfo("", item.getDatabaseName(), item.getTableName(),
                            alias == null ? item.getTableName() : alias, "metadata",
                            "字段名/字段别名命中关键词"));
                }
            }
            if (result.size() >= 10) {
                break;
            }
        }
        return result.size() > 10 ? new ArrayList<>(result.subList(0, 10)) : result;
    }

    private boolean containsAny(Set<String> values, String kw) {
        if (values == null || values.isEmpty()) {
            return false;
        }
        for (String value : values) {
            if (value != null && value.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    private void upsertSkillTable(String skillName, String accountSet, String database, String table,
                                  String source, String reason, String userName) {
        String id = "sk" + hash(skillName.toLowerCase(Locale.ROOT),
                accountSet == null ? "" : accountSet.toLowerCase(Locale.ROOT), database, table);
        McpSkillTableEntity entity = skillTableRepository.findById(id).orElseGet(() -> {
            McpSkillTableEntity created = new McpSkillTableEntity();
            created.setId(id);
            created.setSkillName(skillName);
            created.setAccountSet(accountSet);
            created.setDatabaseName(database);
            created.setTableName(table);
            created.setTableAlias(table);
            created.setHitCount(0);
            created.setCreatedAt(TimeUtil.now());
            return created;
        });
        entity.setSource(source);
        entity.setReason(reason);
        entity.setUserName(userName);
        entity.setUpdatedAt(TimeUtil.now());
        skillTableRepository.save(entity);
    }

    private Map<String, Object> tableInfo(String accountSet, String database, String table, String alias,
                                          String matchedBy, String reason) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("accountSet", accountSet == null ? "" : accountSet);
        item.put("database", database == null ? "" : database);
        item.put("table", table == null ? "" : table);
        item.put("tableName", table == null ? "" : table);
        item.put("displayTable", tableAliasService.displayTable(database, table));
        item.put("alias", alias == null ? table : alias);
        item.put("matchedBy", matchedBy);
        item.put("reason", reason == null ? "" : reason);
        return item;
    }

    private void remember(String sessionId, String skill, String accountSet, Set<String> keys) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        sessions.put(sessionId, new SessionSkill(skill, accountSet == null ? "" : accountSet,
                keys, System.currentTimeMillis() + SESSION_TTL_MILLIS));
    }

    private boolean matches(String value, String kw) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(kw);
    }

    private String displayAccount(String account, String database) {
        if (account != null && !account.isBlank()) {
            return account + (database == null || database.isBlank() ? "" : "（库 " + database + "）");
        }
        return database == null || database.isBlank() ? "（未指定）" : database;
    }

    private String key(String database, String table) {
        return (database == null ? "" : database) + "." + (table == null ? "" : table);
    }

    private String hash(String... parts) {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] bytes = digest.digest(String.join("|", parts).getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder();
            for (byte b : bytes) {
                builder.append(String.format("%02x", b));
            }
            return builder.toString();
        } catch (Exception e) {
            return String.valueOf(Math.abs(String.join("|", parts).hashCode()));
        }
    }

    private static final class SessionSkill {
        private final String skillName;
        private final String accountSet;
        private final Set<String> tables;
        private final long expiresAt;

        private SessionSkill(String skillName, String accountSet, Set<String> tables, long expiresAt) {
            this.skillName = skillName;
            this.accountSet = accountSet;
            this.tables = new LinkedHashSet<>(tables);
            this.expiresAt = expiresAt;
        }
    }
}
