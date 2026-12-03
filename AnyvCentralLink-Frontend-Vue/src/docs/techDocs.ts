/** 平台内置技术文档：在线查看 + 导出 Markdown / HTML。 */

export interface DocCode {
  lang: string;
  title?: string;
  content: string;
}

export interface DocTable {
  headers: string[];
  rows: string[][];
}

export interface DocSection {
  heading: string;
  paragraphs?: string[];
  bullets?: string[];
  code?: DocCode;
  table?: DocTable;
}

export interface TechDoc {
  id: string;
  title: string;
  summary: string;
  sections: DocSection[];
}

const APP_HTML_EXAMPLE = `<!doctype html>
<html lang="zh-CN">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1" />
  <title>{appName}</title>
  <style>
    body { margin: 0; font-family: system-ui, -apple-system, "Microsoft YaHei", sans-serif; background: #f5f7fb; color: #1a1a1a; }
    .wrap { max-width: 1080px; margin: 0 auto; padding: 24px; }
    .head { display: flex; align-items: baseline; gap: 12px; margin-bottom: 16px; }
    .head h1 { font-size: 20px; margin: 0; }
    .head span { font-size: 13px; color: #6b7280; }
    .bar { display: flex; gap: 8px; margin-bottom: 12px; }
    .bar input { flex: 1; height: 34px; padding: 0 12px; border: 1px solid #d9dee8; border-radius: 8px; font-size: 13px; }
    .bar button { height: 34px; padding: 0 16px; border: 0; border-radius: 8px; background: #247fff; color: #fff; font-size: 13px; cursor: pointer; }
    .card { background: #fff; border: 1px solid #e8ecf3; border-radius: 12px; overflow: hidden; }
    table { width: 100%; border-collapse: collapse; font-size: 13px; }
    th, td { padding: 9px 12px; border-bottom: 1px solid #eef1f6; text-align: left; white-space: nowrap; }
    th { background: #f8fafd; font-weight: 600; color: #4b5563; position: sticky; top: 0; }
    tbody tr:hover { background: #f7faff; }
    .meta { margin-top: 10px; font-size: 12px; color: #6b7280; }
    .empty { padding: 40px; text-align: center; color: #9aa3b2; font-size: 13px; }
  </style>
</head>
<body>
  <div class="wrap">
    <div class="head">
      <h1>{appName}</h1>
      <span id="userInfo"></span>
    </div>
    <div class="bar">
      <input id="keyword" placeholder="输入关键字筛选当前页数据" />
      <button id="reload">刷新数据</button>
    </div>
    <div class="card">
      <table>
        <thead><tr id="thead"></tr></thead>
        <tbody id="tbody"></tbody>
      </table>
      <div id="empty" class="empty" style="display:none">暂无数据</div>
    </div>
    <div class="meta" id="meta"></div>
  </div>

  <script>
    (function () {
      var ctx = window.__ANYVCENTRALLINK_APP__ || {};
      var TABLE = "sales_order";          // 改成你的数据表名
      var FIELDS = "order_no,customer,amount,created_at"; // 需要的字段，留空表示全部
      var state = { columns: [], rows: [] };

      document.getElementById("userInfo").textContent =
        "当前用户：" + (ctx.user && (ctx.user.Name || ctx.user.UserName) || "未登录");

      function buildUrl() {
        var url = ctx.dataApi + "&table=" + encodeURIComponent(TABLE);
        if (FIELDS) url += "&fields=" + encodeURIComponent(FIELDS);
        return url;
      }

      function render() {
        var thead = document.getElementById("thead");
        var tbody = document.getElementById("tbody");
        var keyword = document.getElementById("keyword").value.trim();
        var rows = state.rows.filter(function (row) {
          if (!keyword) return true;
          return Object.keys(row).some(function (key) {
            return String(row[key] == null ? "" : row[key]).indexOf(keyword) >= 0;
          });
        });

        thead.innerHTML = state.columns.map(function (col) {
          return "<th>" + col.name + "</th>";
        }).join("");
        tbody.innerHTML = rows.map(function (row) {
          return "<tr>" + state.columns.map(function (col) {
            var value = row[col.name];
            return "<td>" + (value == null ? "" : String(value)) + "</td>";
          }).join("") + "</tr>";
        }).join("");

        document.getElementById("empty").style.display = rows.length ? "none" : "block";
        document.getElementById("meta").textContent =
          "共 " + rows.length + " 行（接口总行数 " + (state.total || 0) +
          "，返回上限 " + (ctx.previewRows || 500) + " 行）";
      }

      function load() {
        fetch(buildUrl(), { headers: { Accept: "application/json" } })
          .then(function (res) {
            if (!res.ok) throw new Error("HTTP " + res.status);
            return res.json();
          })
          .then(function (data) {
            state.columns = data.columns || [];
            state.rows = data.rows || [];
            state.total = data.total || 0;
            render();
          })
          .catch(function (err) {
            document.getElementById("meta").textContent = "数据加载失败：" + err.message;
          });
      }

      document.getElementById("reload").addEventListener("click", load);
      document.getElementById("keyword").addEventListener("input", render);
      load();
    })();
  </script>
</body>
</html>`;

const MCP_SCRIPT_EXAMPLE = `# -*- coding: utf-8 -*-
"""示例工具：按条件查询 sales_order 的 pkl 预览数据。

调用方式：python <工具标识>.py <params.json>
params.json 示例：
{"database": "AnyvData", "table": "sales_order", "customer": "ABC", "limit": 20}
"""
import json
import os
import sys
from pathlib import Path

import pandas as pd

PKL_ROOT = os.environ.get("MCP_PKL_ROOT", "./data/pkl")
USER_NAME = os.environ.get("MCP_USER_NAME", "")
USER_ROLES = os.environ.get("MCP_USER_ROLES", "")


def load_params():
    if len(sys.argv) < 2:
        return {}
    with open(sys.argv[1], "r", encoding="utf-8") as fp:
        return json.load(fp)


def pkl_path(database, table):
    db = str(database).strip()
    tb = str(table).strip()
    base = Path(PKL_ROOT) / db
    # 数据可能落在库下任意层级文件夹里，按 库名.表名.pkl 查找
    for found in sorted(base.rglob(db + "." + tb + ".pkl")):
        return str(found)
    return str(base / (db + "." + tb + ".pkl"))


def main():
    params = load_params()
    database = params.get("database") or ""
    table = params.get("table") or ""
    limit = int(params.get("limit") or 20)

    path = pkl_path(database, table)
    if not database or not table or not os.path.exists(path):
        print(json.dumps({"error": "数据不存在: " + path}, ensure_ascii=False))
        return 1

    df = pd.read_pickle(path)
    if isinstance(df, pd.Series):
        df = df.to_frame()

    # 等值过滤：除保留键外的参数都视为字段过滤条件
    reserved = {"database", "table", "limit", "fields"}
    for key, value in params.items():
        if key in reserved or value in (None, ""):
            continue
        if key in df.columns:
            df = df[df[key].astype(str) == str(value)]

    total = int(len(df))
    df = df.head(max(1, min(limit, 500)))

    columns = [{"name": str(col), "type": str(df[col].dtype)} for col in df.columns]
    rows = json.loads(df.to_json(orient="records", force_ascii=False, date_format="iso"))

    # 输出必须是单个 JSON；print 的其它内容会被当作失败输出
    print(json.dumps({
        "database": database,
        "table": table,
        "user": USER_NAME,
        "roles": USER_ROLES,
        "columns": columns,
        "rows": rows,
        "total": total,
        "returned": len(rows),
    }, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    sys.exit(main())`;

export const TECH_DOCS: TechDoc[] = [
  {
    id: 'app-html',
    title: '应用页面 HTML 编写与接数据',
    summary: '应用管理发布出去的 HTML 如何取到数据：平台注入的上下文、数据接口、字段权限与一份可直接粘贴的完整示例。',
    sections: [
      {
        heading: '1. 平台如何渲染你的 HTML',
        paragraphs: [
          '应用管理里「页面内容」保存的 HTML 会原样存进应用记录（htmlContent），发布后通过对外地址访问：/publish/{发布路由}/{appId}?UserName=&Name=&Department=&Role=。',
          '四个用户参数必须全部出现（值可以为空），缺少任意一个直接返回 400；应用状态不是 published 时返回 403。',
        ],
        bullets: [
          '服务端会替换三个占位符：{appId}、{appName}、{database}，其余内容不做模板解析。',
          '服务端会在 </head> 前注入一段脚本：window.__ANYVCENTRALLINK_APP__ = {...}；没有 head 时放在 HTML 最前面。',
          '注入对象包含：appId、appName、database、previewRows、dataApi、user{UserName,Name,Department,Role}。',
          '页面里不要写死 appId 和用户信息，统一从 window.__ANYVCENTRALLINK_APP__ 取，换应用、换人访问都能直接用。',
        ],
      },
      {
        heading: '2. 数据接口',
        paragraphs: [
          '页面通过注入的 dataApi 取数，它等价于：GET /api/apps/runtime-data?appId=&database=&table=&fields=&UserName=&Name=&Department=&Role=。',
          '返回结构：{ appId, database, table, columns:[{name,type}], rows:[{...}], hiddenFields:[], total, missing }。',
        ],
        bullets: [
          'table 必填；database 不传时用应用上配置的数据库；fields 逗号分隔可裁剪返回列。',
          '字段权限不满足的列整列不下发，列名会出现在 hiddenFields 里（不是返回空值）。',
          '返回行数上限取应用上的「返回行数」（默认 500，最大 5000），不是全表。',
          '编辑态预览走 /api/apps/{id}/preview-data，不校验发布状态，方便先看效果再发布。',
          '数据源是 pkl（不是实时查库），所以取数快，但需要数据源数据里已经完成同步。',
        ],
      },
      {
        heading: '3. 在平台上怎么操作接上数据',
        bullets: [
          '第一步：系统管理 → 数据库连接，新建 SQL Server 连接并测试通过，选好同步方式保存。',
          '第二步：数据空间 → 数据源数据，选择数据库和表，执行首次全量同步，确认同步状态为「已同步」。',
          '第三步：数据空间 → 应用管理 → 新建应用，填写名称、发布路由、数据源（数据库）、返回行数、字段权限数据表。',
          '第四步：编辑页面内容，粘贴下面示例（或先点右上角下载模板 /api/apps/template），把示例里的 TABLE / FIELDS 改成你的表。',
          '第五步：点预览确认取数正常，再点发布，复制发布地址给使用方。',
        ],
      },
      {
        heading: '4. 完整示例（可直接粘贴）',
        code: { lang: 'html', title: 'app-page.html', content: APP_HTML_EXAMPLE },
      },
      {
        heading: '5. 常见问题',
        table: {
          headers: ['现象', '原因', '处理'],
          rows: [
            ['访问 400', '缺少 UserName / Name / Department / Role 任一参数', '发布地址四个参数都要带上，值可以为空'],
            ['访问 403', '应用未发布或已下线', '应用管理里点发布'],
            ['访问 404', '路由不匹配或 appId 不存在', '检查地址里的发布路由是否与应用一致'],
            ['表格没有数据', 'pkl 未同步或表名/库名不对', '数据源数据里确认表和同步状态，页面里改 TABLE'],
            ['某些列不见了', '字段权限把该列过滤掉了', '检查应用的字段权限配置与当前用户 Role'],
            ['只返回几百行', '返回行数上限', '调大应用「返回行数」，最大 5000；更多数据请分页或改表结构'],
          ],
        },
      },
    ],
  },
  {
    id: 'mcp-tool',
    title: 'MCP 工具编写与发布',
    summary: 'MCP 管理里的 Python 工具脚本契约、读取 pkl 的方式、平台参数配置与一份可直接发布的完整示例。',
    sections: [
      {
        heading: '1. 唯一入口与工具可见性',
        bullets: [
          '全平台只有一个 MCP 服务地址：/mcp?UserName=&Name=&AccountSet=，UserName 和 Name 必须出现（可以为空），AccountSet 为账套编码（多账套时建议固定写在地址上），sessionId 可选。',
          '客户端用 JSON-RPC 2.0 与它交互：initialize → notifications/initialized → tools/list → tools/call。',
          '工具的「发布 / 取消发布」只决定这个连接里该工具是否出现在 tools/list、能否被 tools/call 调用，不会为每个工具生成独立地址。',
          'system 内置工具：resolve_skill（工具一，技能表解析）、query_pkl（工具二，查询数据源）、save_pkl（落盘数据），已自带字段权限过滤与单元格截断；python 自定义工具由平台用本地 Python 解释器执行你的脚本。',
          '多账套识别：一个账套 = 一条金蝶数据库连接（账套编码/名称在「数据库连接」里维护），MCP 地址上的 AccountSet 是该连接默认账套，工具入参 accountSet 优先；技能→表映射、关键词搜索都按账套隔离，未指定账套且存在多个时会返回可选账套清单，不会猜。',
        ],
      },
      {
        heading: '2. 脚本契约（必须遵守）',
        bullets: [
          '脚本位置：<MCP 脚本目录>/<工具标识>.py，发布时自动落盘，脚本目录可在全局参数 mcp.script_dir 修改。',
          '执行方式：python <脚本> <params.json>，参数文件路径是第一个命令行参数，内容就是调用方传的 JSON。',
          '环境变量：MCP_PKL_ROOT（pkl 根目录）、MCP_USER_NAME、MCP_SESSION_ID、MCP_USER_ROLES、PYTHONIOENCODING=utf-8。',
          '输出：stdout 必须只打印一个 JSON；能解析就原样返回，解析不了会包装成 {"output": "..."}。',
          '失败：进程退出码非 0 视为失败，stderr 内容会作为错误信息返回并写进调用日志；超时时间取工具配置或全局 mcp.timeout_seconds。',
        ],
      },
      {
        heading: '3. 数据在哪里（pkl 路径规则）',
        paragraphs: [
          '所有数据源同步后都落成 pkl 文件，路径与数据中心目录树一一对应：{pkl 根目录}/{数据库名}/{各级文件夹}/{数据库名}.{表名}.pkl。',
          '脚本里用 os.environ["MCP_PKL_ROOT"] 拼路径，不要写死盘符；目录重命名/移动/删除后文件会跟着移动，平台按 库名.表名 也能自动找到文件。',
        ],
        code: {
          lang: 'python',
          title: '读取 pkl（自动适配多级文件夹）',
          content: `import os
from pathlib import Path

import pandas as pd

root = Path(os.environ.get("MCP_PKL_ROOT", "./data/pkl"))
db, table = "AnyvData", "sales_order"
file_name = db + "." + table + ".pkl"

# 数据可能落在库下的任意层级文件夹里，按文件名查找最稳
candidates = sorted((root / db).rglob(file_name))
path = candidates[0] if candidates else root / db / file_name
df = pd.read_pickle(path)`,
        },
      },
      {
        heading: '4. 平台操作步骤',
        bullets: [
          'MCP 管理 → 工具管理 → 新建工具：填写工具名称（中文展示名）与工具标识（英文，即调用路径和脚本文件名）。',
          '工具类型选 python，填入参 Schema（JSON 数组，元素为 {name,type,required,description}），设置超时秒数、会话有效期。',
          '粘贴脚本内容，保存后点发布；平台会把脚本写成 <工具标识>.py，发布只决定该工具在 MCP 客户端 tools/list 中是否可见、能否调用。',
          '全局参数里可统一调整：默认返回预览行数、单元格最大字符数、脚本目录、执行超时、会话有效期、自进化开关。',
          '调用日志按工具记录每次调用（参数、耗时、返回行数、错误信息）；自进化建议会把高频成功参数沉淀为模板。',
        ],
      },
      {
        heading: '5. 入参 Schema 示例',
        code: {
          lang: 'json',
          title: 'inputSchema',
          content: `[
  {"name": "database", "type": "string", "required": true, "description": "数据库名"},
  {"name": "table", "type": "string", "required": true, "description": "数据表名"},
  {"name": "customer", "type": "string", "required": false, "description": "客户名称，等值过滤"},
  {"name": "limit", "type": "number", "required": false, "description": "返回行数，默认 20"}
]`,
        },
      },
      {
        heading: '6. 完整脚本示例（可直接发布）',
        code: { lang: 'python', title: 'query_sales.py', content: MCP_SCRIPT_EXAMPLE },
      },
      {
        heading: '7. 调用示例（JSON-RPC）',
        code: {
          lang: 'bash',
          title: 'curl',
          content: `# 1) tools/list：查看当前已发布的工具（AccountSet 区分账套）
curl -X POST "http://127.0.0.1:4888/mcp?UserName=zhangsan&Name=张三&AccountSet=JHYH" \\
  -H "Content-Type: application/json" \\
  -d "{\\"jsonrpc\\":\\"2.0\\",\\"id\\":1,\\"method\\":\\"tools/list\\"}"

# 2) tools/call：工具一按技能名命中该账套下历史在用的表
curl -X POST "http://127.0.0.1:4888/mcp?UserName=zhangsan&Name=张三&AccountSet=JHYH" \\
  -H "Content-Type: application/json" \\
  -d "{\\"jsonrpc\\":\\"2.0\\",\\"id\\":2,\\"method\\":\\"tools/call\\",\\"params\\":{\\"name\\":\\"resolve_skill\\",\\"arguments\\":{\\"skillName\\":\\"inventory_query\\",\\"keyword\\":\\"库存\\"}}}"

# 3) tools/call：工具二用 accountSet + table 取数（越出技能表时带 reason 修正）
curl -X POST "http://127.0.0.1:4888/mcp?UserName=zhangsan&Name=张三&AccountSet=JHYH" \\
  -H "Content-Type: application/json" \\
  -d "{\\"jsonrpc\\":\\"2.0\\",\\"id\\":3,\\"method\\":\\"tools/call\\",\\"params\\":{\\"name\\":\\"query_pkl\\",\\"arguments\\":{\\"accountSet\\":\\"JHYH\\",\\"table\\":\\"T_STK_INSTOCK\\",\\"limit\\":20}}}"`,
        },
      },
      {
        heading: '8. 权限与注意事项',
        bullets: [
          '多账套：每个账套一条连接并填账套编码；MCP 地址可固定 AccountSet，也可以在 arguments 里传；账套解析结果会回显在返回体的 accountSet / accountSetName / database 中。',
          '自定义脚本返回的 rows 会在平台出口再按「库 + 表」字段权限裁剪（取返回体或入参里的 database / table），不可见列整列剔除并写入 hiddenFields；脚本内仍建议用 MCP_USER_ROLES 做前置判断。',
          '内置 query_pkl / save_pkl 已按用户角色做字段级过滤，不需要自己处理。',
          '脚本只做只读查询时不要修改 pkl；需要写入请调用 save_pkl 或走数据源同步，避免破坏同步一致性。',
          '打印调试信息请输出到 stderr，stdout 只能有最终 JSON。',
        ],
      },
    ],
  },
  {
    id: 'db-sync',
    title: '数据库连接：同步方式选择与配置指导',
    summary: 'CDC、订阅发布（触发器 / 事务复制）与主键水位兜底的区别、前置条件、参数含义与选型建议。',
    sections: [
      {
        heading: '1. 同步是怎么发生的',
        paragraphs: [
          '连接只负责「怎么连库」；真正落数据的是数据源数据里的表同步任务。只有你在数据源数据里选中某个库的某一张表加入，才会触发这张表的首次全量（SELECT * 写入 pkl），之后按连接上配置的增量方式持续追平。平台不会一次性批量拉取整库，避免打爆目标服务器。',
          '全量与增量最终都写进同一个 pkl：{pkl根目录}/{数据库名}/{各级文件夹}/{数据库名}.{表名}.pkl，目录重命名、移动、删除时 pkl 文件同步处理。',
        ],
      },
      {
        heading: '2. 四种增量方式对比',
        table: {
          headers: ['方式', '原理', '前置条件', '能力', '适用场景'],
          rows: [
            ['CDC', 'SQL Server 变更数据捕获（平台自动执行 sp_cdc_enable_db / sp_cdc_enable_table）', '表必须有主键，账号需 db_owner 等可开启 CDC 的权限', '增删改都能捕获', 'SQL Server 标准环境，最稳妥的默认选择'],
            ['订阅发布·触发器', '在源表建触发器，把变更写入订阅表，平台轮询消费', '表必须有主键，账号可建触发器和表', '增删改都能捕获', '无 CDC 权限、但能建触发器的库'],
            ['订阅发布·事务复制', '走 SQL Server 原生事务复制', '需配置分发库、发布、SQL Agent 正常', '增删改都能捕获', '已有复制运维体系、数据量大'],
            ['主键水位（兜底）', '按主键最大值增量追加', '表有自增/递增主键', '只能追加，捕获不到更新和删除', '临时过渡或没有其它条件的简单表'],
          ],
        },
      },
      {
        heading: '3. 连接上的参数',
        table: {
          headers: ['参数', '出现位置', '说明'],
          rows: [
            ['syncMode', '连接表单', 'CDC（默认）或 PUBSUB（订阅发布）'],
            ['pubsubType', 'syncMode=PUBSUB 时', 'SUB_TRIGGER（触发器）或 SUB_REPLICATION（事务复制）'],
            ['intervalSeconds', '同步选项', '增量采集间隔，默认 15 秒；越小越实时，数据库压力越大'],
            ['retentionDays', '仅触发器模式', '变更订阅表保留天数，默认 7 天；过短可能丢变更'],
            ['replicaDatabase', '仅事务复制', '复制目标库'],
            ['distributionDatabase', '仅事务复制', '分发库'],
            ['publicationName', '仅事务复制', '发布名称'],
          ],
        },
      },
      {
        heading: '4. 怎么选（建议）',
        bullets: [
          '能用 CDC 就优先 CDC：对业务表零侵入，增删改都能拿到。',
          '没有 CDC 权限但有建表/建触发器权限：选订阅发布·触发器，并确认表有主键。',
          '已有复制体系、单表数据量大：选订阅发布·事务复制，副本库、分发库、发布与推送订阅由系统自动创建，只需源库账号有 sysadmin 权限且 SQL Server 代理已启动。',
          '只是临时取数、不需要更新和删除：可以先用主键水位兜底，后续再升级。',
          '同一连接上的所有表共用一种增量方式；不同表需要不同方式时，拆成多个连接。',
        ],
      },
      {
        heading: '5. 配置与验证步骤',
        bullets: [
          '系统管理 → 数据库连接 → 新建：填主机、端口、库名、账号密码，选同步方式与参数，保存后点「测试连接」。',
          '数据空间 → 数据源数据：选中数据库与表，加入数据源数据，平台自动执行首次全量并落盘 pkl。',
          '在表记录上确认「增量模式」「同步状态」；需要立即补一次可点「执行一次增量」。',
          '增量订阅可在表操作里「启用增量订阅 / 关闭增量订阅」；同步过程与结果在「同步记录」里可查。',
          '验证：表操作 → 预览，能看到数据说明 pkl 正常；再去源库改一行，等一个采集间隔后重新预览。',
        ],
      },
      {
        heading: '6. 常见问题',
        table: {
          headers: ['现象', '原因', '处理'],
          rows: [
            ['同步状态一直等待', '任务排队或调度未启动', '点刷新；看同步记录是否有 FULL 任务'],
            ['触发器模式启用失败', '表无主键或无建触发器权限', '补主键，或改用 CDC / 主键水位'],
            ['增量没有新数据', '采集间隔未到、订阅未启用', '检查「增量模式」并启用订阅，或手动执行一次增量'],
            ['更新/删除没同步', '用了主键水位兜底', '升级为 CDC 或订阅发布'],
            ['事务复制启用失败', '账号无 sysadmin 或 SQL Server 代理未启动', '给源库账号 sysadmin 权限，启动 SQLServerAgent 后重试；系统会自动建副本库与分发库'],
            ['pkl 找不到', '库名/表名含非法字符或从未同步', '检查库表名，先执行全量同步'],
          ],
        },
      },
    ],
  },
  {
    id: 'data-flow',
    title: '数据流转全链路说明',
    summary: '从连接数据库到应用管理 / MCP 管理出口，每一步读什么、写什么、存在哪，含自建数据分支。',
    sections: [
      {
        heading: '1. 总览',
        paragraphs: [
          '一句话：源库 →（全量 + 增量）→ pkl 文件 →（应用 / MCP）→ 使用者。平台库只存元数据、配置、权限和日志，业务数据全部在 pkl 里。',
          '存储只有三类：源数据库（业务数据原件）、平台 SQL Server 库（元数据/配置/日志 + 自建表）、pkl 目录（对外供数的数据副本）。',
        ],
      },
      {
        heading: '2. 阶段一：连接与全量落盘',
        bullets: [
          '数据库连接保存到 data_connections（主机、端口、库、账号、同步方式、同步选项 JSON）。',
          '在数据源数据里选中「一个库的一张表」加入，才生成 data_source_tables 记录并触发这张表的首次全量；平台不提供整库一次性拉取。',
          '投递一条 FULL 任务，SourceSyncService 打开源库执行 SELECT *，经 PklService 调用 pkl_bridge.py 写成 pkl。',
          'pkl 路径与目录树一致：{root}/{库名}/{各级文件夹}/{库名}.{表名}.pkl；写完回填 rowCount、pklPath、watermark、字段数。',
        ],
      },
      {
        heading: '3. 阶段二：增量追平',
        bullets: [
          'CDC：平台读 CDC 变更表，把增删改按主键合并进 pkl。',
          '订阅发布·触发器：源表触发器把变更写进订阅表，SyncWorker 按间隔轮询，按主键 upsert 进 pkl。',
          '订阅发布·事务复制：走复制链路拿变更，同样按主键合并。',
          '主键水位兜底：只按主键最大值追加新行，捕获不到更新与删除。',
          '所有增量最终都调用 pkl_bridge.py 的 append/remove，写的是同一个 pkl 文件。',
        ],
      },
      {
        heading: '4. 阶段三：元数据治理（企业数据）',
        bullets: [
          '企业数据维护 data_tables（表登记）、data_dictionary（字段口径/别名）、字段权限，不复制业务数据。',
          '这层决定「对外怎么解释数据」和「谁能看到哪些字段」，应用与 MCP 出口都依赖它。',
        ],
      },
      {
        heading: '5. 阶段四：出口 - 应用管理',
        bullets: [
          '应用记录保存 htmlContent、数据库、返回行数、字段权限；发布后对外地址 /publish/{路由}/{appId}。',
          '访问时服务端注入 window.__ANYVCENTRALLINK_APP__（含 dataApi），页面用 fetch 调 /api/apps/runtime-data。',
          '接口从 pkl 读数据（默认 500 行，最大 5000），按用户 Role 做字段级过滤，未授权列整列不下发。',
          '返回 JSON 给页面渲染；用户身份会同步进用户表，用于权限判断与日志。',
        ],
      },
      {
        heading: '6. 阶段五：出口 - MCP 管理',
        bullets: [
          '全平台只有一个 MCP 地址：/mcp?UserName=&Name=&AccountSet=，走 JSON-RPC 2.0（initialize / tools/list / tools/call），不为每个工具单独开地址；AccountSet 用来区分同公司多账套（金华亚虎 / 罗赛特 / 泰国亚虎）。',
          '工具的发布与取消只决定客户端连接时该工具是否出现在 tools/list、能否被 tools/call 调用；取消发布立即不可见、不可调。',
          'system 工具 resolve_skill / query_pkl / save_pkl 直接读写 pkl，并做字段权限与单元格截断；python 工具由平台拉起脚本进程；两类工具的返回结果在出口统一按「库 + 表」字段权限剔除不可见列。',
          '多账套下：技能→表映射按「账套 + 技能名」隔离，工具一命中后返回该账套的表；工具二用 accountSet + table 取数，账套决定实际库与 pkl 目录。',
          'python 脚本从 MCP_PKL_ROOT 按 库名.表名 找到 pkl 读取，stdout 返回 JSON；每次调用写 mcp_call_logs（参数、耗时、行数、错误）。',
          '自进化改为「技能表命中 + 修正原因」沉淀：工具一命中累加次数，工具二越界带 reason 时写修正记录并回补技能表。',
        ],
      },
      {
        heading: '7. 自建数据分支（custom 架构）',
        bullets: [
          '自建数据页面新建表时，平台在同一个 SQL Server 实例的 custom 架构里执行真实 CREATE TABLE（系统列 id 自增主键）。',
          '同时自动登记一条内部连接（平台自建数据库，不在连接列表展示）和一条 data_source_tables（同步方式 SUB_TRIGGER）。',
          '建表/改表后：投递 FULL → 落 pkl；并自动启用触发器订阅，之后数据行变动按增量进 pkl。',
          '页面只维护表结构和字段别名，数据行只能在数据库连接里写；平台在页面上只做只读预览。',
          '应用和 MCP 使用自建表的方式与普通数据源完全一致：都是按 库名.表名 读 pkl。',
        ],
      },
      {
        heading: '8. 目录树与磁盘目录一一对应',
        bullets: [
          '数据源数据的目录树就是磁盘目录：库名节点对应 {pkl根}/{库名}，其下每一级文件夹对应同名子目录。',
          '表放在某个文件夹下，它的 pkl 就落在该目录：{pkl根}/{库名}/{各级文件夹}/{库名}.{表名}.pkl。',
          '文件夹重命名 / 移动：该目录（含子目录）下所有表的 pkl 一起移动到新位置，pklPath 同步更新。',
          '文件夹删除：目录下的表记录与对应 pkl 文件一起删除。',
          '读取端（应用 / MCP / 预览）按「库名 + 表名」查找，会自动在库目录下递归定位文件，所以移动目录后调用方不用改。',
        ],
      },
      {
        heading: '9. 数据存在哪（速查）',
        table: {
          headers: ['数据', '存储位置', '谁写入'],
          rows: [
            ['业务原始数据', '源数据库', '业务系统'],
            ['连接/表/同步配置', '平台库 data_connections、data_source_tables', '平台'],
            ['企业元数据/字段口径/权限', '平台库 data_tables、data_dictionary、字段权限表', '企业数据页'],
            ['自建表结构与数据', '平台库 custom 架构（custom_tables / custom_table_fields 存元数据）', '自建数据页 + 数据库连接'],
            ['对外供数副本', '{pkl根}/{库名}/{各级文件夹}/{库名}.{表名}.pkl', '全量 + 增量同步'],
            ['MCP 脚本', '{脚本目录}/{工具标识}.py', 'MCP 工具发布'],
            ['调用与同步日志', '平台库 mcp_call_logs、sync_jobs、登录/审计日志', '平台'],
          ],
        },
      },
    ],
  },
];

export function findDoc(id: string): TechDoc {
  return TECH_DOCS.find((doc) => doc.id === id) || TECH_DOCS[0];
}
