package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.entity.AppEntity;
import com.anyvcentrallink.server.entity.CustomTableEntity;
import com.anyvcentrallink.server.entity.DataSourceTableEntity;
import com.anyvcentrallink.server.repository.AppRepository;
import com.anyvcentrallink.server.repository.CustomTableRepository;
import com.anyvcentrallink.server.repository.DataSourceTableRepository;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AI 一键生成的平台侧改造器：输入 AI 产出的「标准数据 HTML」单文件（数据内嵌），
 * 输出符合平台约定的应用 HTML。
 * <p>
 * 规则是确定性的，不依赖模型：校验内嵌数据与资源字段、剥离预览数据、注入 SDK、
 * 校验占位符与 data-perm 权限标记、阻断外链脚本/SQL/密钥。
 * MCP 工具 app_page_builder 与编辑页「校验/改造」共用这套实现。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AppPageBuilderService {

    private static final Set<String> TEXT_PLACEHOLDERS = Set.of(
            "appId", "appName", "database", "apiBase", "pageSizeMax",
            "userName", "name", "department", "role", "serverTime");

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([A-Za-z][A-Za-z0-9_]*)}");
    private static final Pattern DATA_BLOCK = Pattern.compile(
            "(?is)<script[^>]*id=\"anyv-data\"[^>]*>.*?</script>");
    private static final Pattern EXTERNAL_SCRIPT = Pattern.compile("(?is)<script[^>]+src\\s*=");
    private static final Pattern SQL_SNIPPET = Pattern.compile(
            "(?is)\\b(select\\s+[^<]{0,80}\\s+from|insert\\s+into|update\\s+[\\w\\[\\]]+\\s+set|delete\\s+from|drop\\s+table|alter\\s+table)\\b");
    private static final Pattern SECRET = Pattern.compile("(?i)(password\\s*[:=]\\s*['\"][^'\"]+|jdbc:[a-z]+://)");
    private static final Pattern PERM_ATTR = Pattern.compile("data-perm=\"([^\"]+)\"");

    private final AppRepository appRepository;
    private final AppManifestService manifestService;
    private final AppAuthService authService;
    private final AppDataService dataService;
    private final PklService pklService;
    private final CustomTableRepository customTableRepository;
    private final DataSourceTableRepository dataSourceTableRepository;

    /** MCP / 编辑页入口。 */
    public Map<String, Object> execute(String appId, String mode, String html, String resourceKey, boolean keepPreviewData) {
        String action = mode == null ? "context" : mode.trim().toLowerCase(Locale.ROOT);
        return switch (action) {
            case "context" -> context(appId, resourceKey);
            case "build" -> build(appId, html, resourceKey, keepPreviewData);
            case "validate" -> validate(appId, html, resourceKey);
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "mode 只支持 context / build / validate");
        };
    }

    /** 给 AI 的上下文：骨架 + 资源/字段 + 样例数据 + 占位符 + 规则。 */
    public Map<String, Object> context(String appId, String resourceKey) {
        AppEntity app = requireApp(appId);
        JsonNode manifest = manifestService.load(app, false);
        String key = resourceKey == null || resourceKey.isBlank() ? firstResourceKey(manifest) : resourceKey.trim();
        JsonNode resource = manifestService.requireResource(app, key, false);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("appId", app.getId());
        result.put("appName", app.getName());
        result.put("database", app.getDatabaseName());
        result.put("resourceKey", key);
        result.put("skeleton", skeleton());
        result.put("branch", branchScript());
        result.put("resources", resourcesContext(manifest));
        result.put("placeholders", placeholders());
        result.put("rules", List.of(
                "单文件 HTML，内联 CSS/JS，不允许外链脚本与样式",
                "样例数据放在 <script id=\"anyv-data\" type=\"application/json\"> 中，发布时自动剥离",
                "所有取数必须通过 ANYV.api，不允许写 SQL、表名、账号或 ApiKey",
                "写操作按钮必须带 data-perm=\"create|update|delete|export\"",
                "文本占位符只能用：" + TEXT_PLACEHOLDERS,
                "列表列必须来自 resources 元数据，不要硬编码字段"));
        result.put("sample", sample(resource));
        return result;
    }

    /** 把 AI 产物改造成应用 HTML。 */
    public Map<String, Object> build(String appId, String html, String resourceKey, boolean keepPreviewData) {
        Map<String, Object> checked = validate(appId, html, resourceKey);
        List<String> errors = list(checked.get("errors"));
        if (!errors.isEmpty()) {
            return checked;
        }
        String transformed = html;
        if (!keepPreviewData) {
            transformed = stripPreviewData(transformed);
        }
        if (!transformed.contains("ANYV-SDK")) {
            transformed = injectAfterBody(transformed, "<script>/* ANYV-SDK */\n" + branchScript() + "</script>");
        }
        Map<String, Object> result = new LinkedHashMap<>(checked);
        result.put("html", transformed);
        return result;
    }

    /** 发布前校验：返回 errors / warnings / 覆盖率。 */
    public Map<String, Object> validate(String appId, String html, String resourceKey) {
        if (html == null || html.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "HTML 不能为空");
        }
        AppEntity app = requireApp(appId);
        JsonNode manifest = manifestService.load(app, false);
        String key = resourceKey == null || resourceKey.isBlank() ? firstResourceKey(manifest) : resourceKey.trim();
        JsonNode resource = manifestService.requireResource(app, key, false);

        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        Set<String> usedPlaceholders = new LinkedHashSet<>();
        Set<String> usedPermissions = new LinkedHashSet<>();

        Matcher placeholderMatcher = PLACEHOLDER.matcher(html);
        while (placeholderMatcher.find()) {
            String name = placeholderMatcher.group(1);
            if (name.startsWith("{")) {
                continue;
            }
            if (!TEXT_PLACEHOLDERS.contains(name)) {
                errors.add("未知占位符：{" + name + "}");
            } else {
                usedPlaceholders.add("{" + name + "}");
            }
        }
        if (EXTERNAL_SCRIPT.matcher(html).find()) {
            errors.add("不允许外链脚本，请把依赖内联进单文件");
        }
        if (SQL_SNIPPET.matcher(html).find()) {
            errors.add("页面代码里不允许出现 SQL，请改为通过 ANYV.api 调用");
        }
        if (SECRET.matcher(html).find()) {
            errors.add("页面里不允许出现数据库口令或 jdbc 连接串");
        }
        if (html.contains("<script id=\"anyv-data\"")) {
            warnings.add("检测到内嵌样例数据，发布时会自动剥离；预览仍可使用");
        }

        Matcher permMatcher = PERM_ATTR.matcher(html);
        while (permMatcher.find()) {
            String value = permMatcher.group(1).trim();
            String action = value.contains(":") ? value.substring(value.lastIndexOf(':') + 1) : value;
            if (!AppManifestService.ACTIONS.contains(action)) {
                errors.add("未知权限标记：data-perm=\"" + value + "\"");
            } else {
                usedPermissions.add(action);
            }
        }
        if (usedPermissions.isEmpty() && (html.contains("<button") || html.contains("<a "))) {
            warnings.add("页面有按钮但没有 data-perm 标记，非管理员将看到无权操作的按钮");
        }
        for (String action : List.of("create", "update", "delete", "export")) {
            if (manifestService.rolesForAction(resource, action).isEmpty()) {
                warnings.add("动作 " + action + " 尚未配置角色，运行时默认拒绝");
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("errors", errors);
        result.put("warnings", warnings);
        result.put("usedPlaceholders", usedPlaceholders);
        result.put("usedPermissions", usedPermissions);
        result.put("placeholderCoverage", usedPlaceholders.size() + "/" + TEXT_PLACEHOLDERS.size());
        result.put("resourceKey", key);
        return result;
    }

    /* ------------------------------ 上下文 ------------------------------ */

    private Map<String, Object> resourcesContext(JsonNode manifest) {
        Map<String, Object> result = new LinkedHashMap<>();
        manifest.path("resources").fields().forEachRemaining(entry -> {
            JsonNode resource = entry.getValue();
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("table", resource.path("table").asText(""));
            item.put("label", resource.path("label").asText(entry.getKey()));
            item.put("primaryKey", resource.path("primaryKey").asText("id"));
            item.put("fields", manifestService.listOf(resource, "listFields"));
            item.put("editFields", manifestService.listOf(resource, "editFields"));
            item.put("searchFields", manifestService.listOf(resource, "searchFields"));
            item.put("actions", resource.path("actions"));
            item.put("scope", resource.path("scope"));
            item.put("fieldRules", resource.path("fieldRules"));
            result.put(entry.getKey(), item);
        });
        return result;
    }

    private Map<String, Object> placeholders() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("text", List.of("{appId}", "{appName}", "{database}", "{apiBase}", "{pageSizeMax}",
                "{userName}", "{name}", "{department}", "{role}", "{serverTime}"));
        map.put("sql", List.of(":page", ":pageSize", ":offset", ":keyword", ":userName", ":name",
                ":dept", ":roles", ":appId", ":scope"));
        map.put("js", List.of("ANYV.user", "ANYV.permissions", "ANYV.scope", "ANYV.resources", "ANYV.api"));
        return map;
    }

    private Map<String, Object> sample(JsonNode resource) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("columns", manifestService.listOf(resource, "listFields"));
        try {
            String table = manifestService.tableOf(resource);
            PklService.PklData data = readSample(table);
            result.put("rows", data == null ? List.of() : data.rows().stream().limit(10).toList());
        } catch (Exception e) {
            result.put("rows", List.of());
        }
        return result;
    }

    private PklService.PklData readSample(String table) {
        for (CustomTableEntity entity : customTableRepository.findAll()) {
            if (!entity.getName().equalsIgnoreCase(table)) {
                continue;
            }
            if (entity.getPklPath() != null && !entity.getPklPath().isBlank()) {
                Path path = pklService.resolveRelative(entity.getPklPath());
                return Files.exists(path) ? pklService.read(path, 10) : null;
            }
        }
        for (DataSourceTableEntity entity : dataSourceTableRepository.findAll()) {
            if (entity.getTableName() != null && entity.getTableName().equalsIgnoreCase(table)
                    && entity.getPklPath() != null && !entity.getPklPath().isBlank()) {
                Path path = pklService.resolveRelative(entity.getPklPath());
                return Files.exists(path) ? pklService.read(path, 10) : null;
            }
        }
        return null;
    }

    private String firstResourceKey(JsonNode manifest) {
        java.util.Iterator<String> keys = manifest.path("resources").fieldNames();
        return keys.hasNext() ? keys.next() : "";
    }

    private AppEntity requireApp(String appId) {
        return appRepository.findById(appId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "应用不存在：" + appId));
    }

    private List<String> list(Object value) {
        if (value instanceof List<?> items) {
            List<String> result = new ArrayList<>();
            items.forEach(item -> result.add(String.valueOf(item)));
            return result;
        }
        return List.of();
    }

    private String stripPreviewData(String html) {
        Matcher matcher = DATA_BLOCK.matcher(html);
        if (!matcher.find()) {
            return html;
        }
        String empty = "<script id=\"anyv-data\" type=\"application/json\">{\"columns\":[],\"rows\":[]}</script>";
        return matcher.replaceAll(Matcher.quoteReplacement(empty));
    }

    private String injectAfterBody(String html, String script) {
        Matcher matcher = Pattern.compile("(?is)<body[^>]*>").matcher(html);
        if (!matcher.find()) {
            return script + html;
        }
        int end = matcher.end();
        return html.substring(0, end) + script + html.substring(end);
    }

    /** 标准数据 HTML 骨架：AI 在这个基础上改。 */
    public String skeleton() {
        return """
<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1" />
<title>{appName}</title>
<style>
  :root { --line:#e5e7eb; --text:#1f2329; --muted:#6b7280; --brand:#1664ff; --bg:#f6f7f9; }
  * { box-sizing:border-box; }
  body { margin:0; font-family:system-ui,-apple-system,"Segoe UI",sans-serif; color:var(--text); background:var(--bg); }
  .wrap { max-width:1200px; margin:0 auto; padding:16px; }
  .head { display:flex; align-items:center; justify-content:space-between; gap:12px; margin-bottom:12px; }
  .title { font-size:18px; font-weight:600; }
  .meta { color:var(--muted); font-size:12px; }
  .bar { display:flex; gap:8px; flex-wrap:wrap; align-items:center; background:#fff; border:1px solid var(--line); border-radius:8px; padding:10px; }
  input,select { height:30px; border:1px solid var(--line); border-radius:6px; padding:0 8px; font-size:13px; background:#fff; }
  button { height:30px; border:1px solid var(--line); border-radius:6px; background:#fff; padding:0 12px; cursor:pointer; font-size:13px; }
  button.primary { background:var(--brand); border-color:var(--brand); color:#fff; }
  table { width:100%; border-collapse:collapse; background:#fff; margin-top:12px; }
  th,td { border-bottom:1px solid var(--line); padding:8px 10px; font-size:13px; text-align:left; }
  th { background:#fafafa; color:var(--muted); font-weight:500; }
  .pager { display:flex; gap:8px; align-items:center; justify-content:flex-end; margin-top:12px; font-size:13px; }
  .modal { position:fixed; inset:0; background:rgba(0,0,0,.35); display:none; align-items:center; justify-content:center; }
  .modal.open { display:flex; }
  .card { width:560px; max-width:calc(100vw - 32px); background:#fff; border-radius:10px; padding:16px; }
  .row { display:grid; grid-template-columns:120px 1fr; gap:8px; margin-bottom:10px; align-items:center; }
  .foot { margin-top:14px; color:var(--muted); font-size:12px; }
</style>
</head>
<body>
<div class="wrap">
  <div class="head">
    <div>
      <div class="title">{appName}</div>
      <div class="meta">应用 {appId} · 数据库 {database} · 每页上限 {pageSizeMax}</div>
    </div>
    <div class="meta">当前用户：{userName}（{name}）/ {department} / {role}</div>
  </div>

  <div class="bar">
    <input id="keyword" placeholder="搜索" />
    <select id="status"><option value="">全部状态</option></select>
    <button id="search">查询</button>
    <button class="primary" data-perm="create" id="add">新增</button>
    <button data-perm="export" id="export">导出</button>
    <span class="meta" id="scopeTip"></span>
  </div>

  <table>
    <thead id="thead"></thead>
    <tbody id="tbody"></tbody>
  </table>
  <div class="pager">
    <span id="total"></span>
    <button id="prev">上一页</button>
    <span id="pageNo"></span>
    <button id="next">下一页</button>
  </div>
  <div class="foot">数据来源：{database} · 服务端时间 {serverTime} · 接口基址 {apiBase}</div>
</div>

<div class="modal" id="modal">
  <div class="card">
    <div class="title" id="modalTitle">新增</div>
    <div id="form"></div>
    <div class="pager">
      <button id="cancel">取消</button>
      <button class="primary" data-perm="create" id="save">保存</button>
    </div>
  </div>
</div>

<script id="anyv-data" type="application/json">{"columns":[],"rows":[]}</script>
<script>
(function () {
  var APP = window.__ANYVCENTRALLINK_APP__ || {};
  var RESOURCE = (APP.resources && Object.keys(APP.resources)[0]) || 'ticket';
  var state = { page: 1, pageSize: Math.min(20, APP.pageSizeMax || 20), total: 0, editing: null };
  var el = function (id) { return document.getElementById(id); };

  function esc(value) {
    return String(value == null ? '' : value).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
  }
  function columns() { return (APP.resources && APP.resources[RESOURCE] && APP.resources[RESOURCE].fields) || []; }

  function renderHead() {
    el('thead').innerHTML = '<tr>' + columns().map(function (c) { return '<th>' + esc(c.label || c.name) + '</th>'; }).join('')
      + '<th>操作</th></tr>';
  }
  function renderRows(rows) {
    el('tbody').innerHTML = rows.length ? rows.map(function (row) {
      var cells = columns().map(function (c) { return '<td>' + esc(row[c.name]) + '</td>'; }).join('');
      return '<tr>' + cells + '<td><button data-perm="update" data-edit="' + esc(row.id) + '">编辑</button> '
        + '<button data-perm="delete" data-remove="' + esc(row.id) + '">删除</button></td></tr>';
    }).join('') : '<tr><td colspan="' + (columns().length + 1) + '">暂无数据</td></tr>';
  }

  function load() {
    var params = { page: state.page, pageSize: state.pageSize };
    var keyword = el('keyword').value.trim(); if (keyword) params.keyword = keyword;
    var status = el('status').value; if (status) params.status = status;
    ANYV.api.list(RESOURCE, params).then(function (data) {
      state.total = data.total || 0;
      el('total').textContent = '共 ' + state.total + ' 条';
      el('pageNo').textContent = state.page;
      el('scopeTip').textContent = '数据范围：' + (data.scope || APP.scope || 'self');
      renderRows(data.rows || []);
      decorate();
    }).catch(function (error) { el('tbody').innerHTML = '<tr><td colspan="9">加载失败：' + esc(error.message) + '</td></tr>'; });
  }

  function openForm(row) {
    state.editing = row || null;
    el('modalTitle').textContent = row ? '编辑' : '新增';
    el('form').innerHTML = columns().map(function (c) {
      return '<div class="row"><label>' + esc(c.label || c.name) + '</label><input data-field="' + esc(c.name) + '" value="'
        + esc(row ? row[c.name] : '') + '" /></div>';
    }).join('');
    el('modal').classList.add('open');
  }
  function closeForm() { el('modal').classList.remove('open'); }
  function collect() {
    var body = {};
    el('form').querySelectorAll('[data-field]').forEach(function (input) { body[input.getAttribute('data-field')] = input.value; });
    return body;
  }
  function save() {
    var body = collect();
    var action = state.editing ? ANYV.api.update(RESOURCE, state.editing.id, body) : ANYV.api.create(RESOURCE, body);
    action.then(function () { closeForm(); load(); }).catch(function (error) { alert('保存失败：' + error.message); });
  }

  function decorate() {
    document.querySelectorAll('[data-perm]').forEach(function (node) {
      var action = String(node.getAttribute('data-perm')).split(':').pop();
      if (ANYV.can && !ANYV.can(RESOURCE, action)) node.remove();
    });
    document.querySelectorAll('[data-edit]').forEach(function (node) {
      node.onclick = function () {
        ANYV.api.get(RESOURCE, node.getAttribute('data-edit')).then(openForm);
      };
    });
    document.querySelectorAll('[data-remove]').forEach(function (node) {
      node.onclick = function () {
        if (!confirm('确定删除这条数据？')) return;
        ANYV.api.remove(RESOURCE, node.getAttribute('data-remove')).then(load).catch(function (e) { alert(e.message); });
      };
    });
  }

  el('search').onclick = function () { state.page = 1; load(); };
  el('add').onclick = function () { openForm(null); };
  el('cancel').onclick = closeForm;
  el('save').onclick = save;
  el('prev').onclick = function () { if (state.page > 1) { state.page -= 1; load(); } };
  el('next').onclick = function () { if (state.page * state.pageSize < state.total) { state.page += 1; load(); } };
  el('export').onclick = function () {
    window.open(ANYV.base + '/data/' + RESOURCE + '/export', '_blank');
  };

  renderHead();
  if (window.ANYV && ANYV.ready) { ANYV.ready().then(load); } else { load(); }
})();
</script>
</body>
</html>
""";
    }

    /** 运行时 SDK：统一换 token、统一错误、统一权限显隐。 */
    public String branchScript() {
        return """
(function () {
  var APP = window.__ANYVCENTRALLINK_APP__ || {};
  var base = APP.apiBase || ('/api/apps/' + APP.appId);
  var token = '';
  function readCache(key) {
    try { return sessionStorage.getItem(key) || ''; } catch (e) { return ''; }
  }
  function writeCache(key, value) {
    try { sessionStorage.setItem(key, value); } catch (e) {}
  }
  function ready() {
    if (token) return Promise.resolve(token);
    var q = new URLSearchParams(location.search);
    var apiKey = q.get('ApiKey') || q.get('apiKey') || '';
    var userName = q.get('UserName') || '';
    var cacheKey = 'anyvcentrallink-token:' + (APP.appId || '') + ':' + userName;
    if (!apiKey) {
      token = readCache(cacheKey);
      if (!token) {
        try { token = localStorage.getItem('anyvcentrallink-token') || localStorage.getItem('ZR-Token') || ''; } catch (e) { token = ''; }
      }
      if (token) return Promise.resolve(token);
    }
    var body = new URLSearchParams({ UserName: userName, Name: q.get('Name') || '',
      Department: q.get('Department') || '', Role: q.get('Role') || '' });
    return fetch('/api/auth/runtime-token?' + body.toString(), {
      method: 'POST', headers: apiKey ? { ApiKey: apiKey } : {}
    }).then(function (r) { return r.ok ? r.json() : null; }).then(function (data) {
      token = (data && data.token) || '';
      if (token) writeCache(cacheKey, token);
      return token;
    });
  }
  function request(method, url, body) {
    return ready().then(function (t) {
      var headers = { 'Content-Type': 'application/json' };
      if (t) headers.Authorization = 'Bearer ' + t;
      return fetch(url, { method: method, headers: headers, body: body == null ? undefined : JSON.stringify(body) });
    }).then(function (r) {
      return r.text().then(function (text) {
        var data = {};
        try { data = text ? JSON.parse(text) : {}; } catch (e) { data = { message: text }; }
        if (!r.ok) throw new Error((data && (data.message || data.error)) || ('HTTP ' + r.status));
        return data;
      });
    });
  }
  function previewQuery(url) {
    if (!APP.preview) return url;
    return url + (url.indexOf('?') >= 0 ? '&' : '?') + 'preview=true';
  }
  window.ANYV = {
    appId: APP.appId, user: APP.user || {}, permissions: APP.permissions || {},
    scope: APP.scope || 'self', resources: APP.resources || {}, base: base, ready: ready,
    can: function (resource, action) {
      return !!(window.ANYV.permissions[resource] && window.ANYV.permissions[resource][action]);
    },
    api: {
      list: function (resource, params) {
        var q = new URLSearchParams(params || {});
        return request('GET', previewQuery(base + '/data/' + resource + (q.toString() ? '?' + q.toString() : '')));
      },
      get: function (resource, id) { return request('GET', previewQuery(base + '/data/' + resource + '/' + encodeURIComponent(id))); },
      create: function (resource, body) { return request('POST', previewQuery(base + '/data/' + resource), body); },
      update: function (resource, id, body) { return request('PUT', previewQuery(base + '/data/' + resource + '/' + encodeURIComponent(id)), body); },
      remove: function (resource, id) { return request('DELETE', previewQuery(base + '/data/' + resource + '/' + encodeURIComponent(id))); },
      query: function (key, body) { return request('POST', previewQuery(base + '/query/' + key), body || {}); },
      exportUrl: function (resource, params) {
        return previewQuery(base + '/data/' + resource + '/export?' + new URLSearchParams(params || {}).toString());
      }
    }
  };
})();
""";
    }
}
