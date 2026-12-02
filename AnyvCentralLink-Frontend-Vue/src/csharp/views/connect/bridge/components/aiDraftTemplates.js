/**
 * 四个连接器配置页的 **AI 草稿模版**（唯一契约）。
 *
 * ── 核心原则：模版 = 查询/保存接口的结构 ─────────────────────────────────────
 * 模版里的字段名与层级，**就是「查询配置」接口返回的那份 DTO**（也是保存接口吃的结构）。
 * 这样做有三个好处：
 *   1. AI 的工作变成「把读回的配置原样拷过来、只改用户要改的字段」——
 *      不需要它发明字段名，也不需要它理解两套结构；
 *   2. 前端**用同一套解析**：草稿是 DTO 的子集 → 与当前表单 DTO 合并 → 直接喂给已有的
 *      fillInboundStep / fillOutboundStep / fillMappingStep，零转换；
 *   3. 技能里的模版可以直接用「读回的配置」当示例，不用另造样例。
 *
 * ── 字段说明 ─────────────────────────────────────────────────────────────────
 * 每个 step 声明一组 field：
 *   key        模版里的键名，**可带点路径**（如 enterApiDetailsAndGoUrlDetails.enterApiDetails.pathOrUrl）
 *   kind       值类型，决定怎么解析与校验：
 *                string  字符串
 *                number  数字
 *                path    入站路径（自动剥掉 /api 前缀）
 *                block   参数行数组 / 区块 {data,meta} / 键值对象 → 统一成区块字符串
 *                kv      普通键值对象（MCP 的静态头 / query）
 *                list    字符串数组（MCP 工具白名单）
 *                outputs 「列名→出参名」列表（前端按列名合并到已有结果行上）
 *   out        落到页面 DTO 的哪个位置（点路径）。**缺省 = key 本身**（因为模版就是 DTO）
 *   aliases    额外接受的键名（兜底兼容，主路径是 key）
 *   fromParams { location: [...], outbound: bool } —— 允许从 params 数组按位置分流
 *   excludeNested 解析时排除的嵌套层（出站要排 enterApiDetails，否则会取到入站的 URL）
 *   sample     展示给技能文档的样例值（不给则按 key 末段 / kind 推断）
 *
 * 改完模版后，把 renderTemplateJson(page) 的结果重新贴进 SQL/connect_skill_draft_template.sql 执行。
 */

/** 入站参数行样例（值 = 默认值或全局参数引用） */
const SAMPLE_ENTER_PARAM = { name: '参数名', value: '默认值或{{global.xxx}}', type: 'string', required: false, desc: '说明' }
/** 出站参数行样例（值 = 对入站的引用） */
const SAMPLE_GO_PARAM = { name: '出站参数名', value: '{{body.入站参数名}}', type: 'string', desc: '说明' }
/** 出参映射行样例 */
const SAMPLE_OUTPUT = { columnName: '结果列名', paramName: '出参名', exampleValue: '样例值' }

export const PAGE_TEMPLATES = {
  /* ==================== API 配置页（3 步） ==================== */
  API: {
    page: 'API',
    label: 'API 配置页',
    bridgeType: 'API',
    steps: [
      {
        index: 0,
        no: 1,
        title: '入站接口',
        fields: [
          {
            key: 'enterApiDetailsAndGoUrlDetails.enterApiDetails.pathOrUrl', kind: 'path',
            aliases: ['pathOrUrl', 'enterPath', 'path', 'url'],
            sample: '/stock'
          },
          {
            key: 'enterApiDetailsAndGoUrlDetails.enterApiDetails.httpMethod', kind: 'string',
            aliases: ['httpMethod', 'method'],
            sample: 'POST'
          },
          {
            key: 'enterApiDetailsAndGoUrlDetails.enterApiDetails.contentType', kind: 'string',
            aliases: ['contentType'],
            sample: 'application/json'
          },
          {
            key: 'enterHeadersJson', kind: 'block',
            aliases: ['enterHeadersJson', 'enterHeaders', 'headers', 'enterHeader'],
            fromParams: { location: ['header'] },
            sample: [SAMPLE_ENTER_PARAM]
          },
          {
            key: 'enterBodyJson', kind: 'block',
            aliases: ['enterBodyJson', 'enterBody', 'body'],
            fromParams: { location: ['__notHeader__'] },
            sample: [SAMPLE_ENTER_PARAM]
          }
        ]
      },
      {
        index: 1,
        no: 2,
        title: '出站请求',
        fields: [
          {
            // 出站必须排除 enterApiDetails，否则会先命中入站的 pathOrUrl，把出站地址填错
            key: 'enterApiDetailsAndGoUrlDetails.goUrlDetails.pathOrUrl', kind: 'path',
            aliases: ['goUrl', 'goPathOrUrl', 'targetUrl', 'url', 'pathOrUrl'],
            excludeNested: ['enterApiDetails'],
            sample: 'http://host:port/path'
          },
          {
            key: 'enterApiDetailsAndGoUrlDetails.goUrlDetails.httpMethod', kind: 'string',
            aliases: ['httpMethod', 'method'],
            excludeNested: ['enterApiDetails'],
            sample: 'POST'
          },
          {
            key: 'enterApiDetailsAndGoUrlDetails.goUrlDetails.contentType', kind: 'string',
            aliases: ['contentType'],
            excludeNested: ['enterApiDetails'],
            sample: 'application/json'
          },
          {
            key: 'goPathJson', kind: 'block',
            aliases: ['goPathJson', 'goPath'],
            fromParams: { location: ['path'], outbound: true },
            sample: []
          },
          {
            key: 'goQueryJson', kind: 'block',
            aliases: ['goQueryJson', 'goQuery'],
            fromParams: { location: ['query'], outbound: true },
            sample: []
          },
          {
            key: 'goHeadersJson', kind: 'block',
            aliases: ['goHeadersJson', 'goHeaders', 'headers'],
            excludeNested: ['enterApiDetails'],
            fromParams: { location: ['header'], outbound: true },
            sample: [{ name: 'Authorization', value: 'Bearer xxx', type: 'string', desc: '说明' }]
          },
          {
            key: 'goBodyJson', kind: 'block',
            aliases: ['goBodyJson', 'goBody', 'body'],
            excludeNested: ['enterApiDetails'],
            fromParams: { location: ['body'], outbound: true },
            sample: [SAMPLE_GO_PARAM]
          }
        ]
      },
      {
        index: 2,
        no: 3,
        title: '响应映射',
        fields: [
          {
            key: 'responseMappingJson', kind: 'outputs',
            aliases: ['responseMappingJson', 'responseMapping', 'outputParams', 'mappings', 'fields'],
            sample: [SAMPLE_OUTPUT]
          }
        ]
      }
    ]
  },

  /* ==================== SQL 配置页（4 步） ==================== */
  SQL: {
    page: 'SQL',
    label: 'SQL 配置页',
    bridgeType: 'SQL',
    steps: [
      {
        index: 0, no: 1, title: '数据源',
        fields: [
          {
            key: 'connectionId', kind: 'number',
            aliases: ['connectionId', 'connection_id', 'datasourceId', 'dataSourceId', 'connId'],
            sample: 21
          },
          {
            key: 'enterPath', kind: 'path',
            aliases: ['enterPath', 'path', 'pathOrUrl', 'url', 'inboundPath'],
            sample: '/156'
          }
        ]
      },
      {
        index: 1, no: 2, title: '入参',
        fields: [
          {
            key: 'inputParams', kind: 'outputs',
            aliases: ['inputParams', 'params', 'inputs', 'enterParams'],
            sample: [{ name: 'age', type: 'int', defaultValue: '20', placeholder: '@age', description: '说明' }]
          }
        ]
      },
      {
        index: 2, no: 3, title: 'SQL 编写',
        fields: [
          { key: 'sqlType', kind: 'string', aliases: ['sqlType', 'type'], sample: 'sql' },
          {
            key: 'sqlText', kind: 'string',
            aliases: ['sqlText', 'sql', 'query', 'statement', 'sqlContent'],
            sample: 'SELECT ... WHERE age > @age'
          }
        ]
      },
      {
        index: 3, no: 4, title: '出参',
        fields: [
          {
            key: 'outputParams', kind: 'outputs',
            aliases: ['outputParams', 'outputs', 'outParams', 'mappings', 'columns'],
            sample: [SAMPLE_OUTPUT]
          }
        ]
      }
    ]
  },

  /* ==================== 金蝶SDK 配置页（3 步） ==================== */
  KINGDEE: {
    page: 'KINGDEE',
    label: '金蝶SDK 配置页',
    bridgeType: 'KingdeeSDK',
    steps: [
      {
        index: 0, no: 1, title: '入站接口',
        fields: [
          {
            key: 'enterPath', kind: 'path',
            aliases: ['enterPath', 'path', 'pathOrUrl', 'url', 'inboundPath'],
            sample: '/156'
          },
          {
            key: 'enterHeaderJson', kind: 'block',
            aliases: ['enterHeaderJson', 'enterHeaders', 'headers'],
            fromParams: { location: ['header'] },
            sample: [SAMPLE_ENTER_PARAM]
          },
          {
            key: 'enterBodyJson', kind: 'block',
            aliases: ['enterBodyJson', 'enterBody', 'body'],
            fromParams: { location: ['__notHeader__'] },
            sample: [SAMPLE_ENTER_PARAM]
          }
        ]
      },
      {
        index: 1, no: 2, title: '金蝶SDK请求',
        fields: [
          { key: 'formId', kind: 'string', aliases: ['formId', 'form_id', 'businessId', 'bizId'], sample: 'ENG_BOM' },
          {
            key: 'operationType', kind: 'string',
            aliases: ['operationType', 'operation', 'action', 'method'],
            sample: 'ExecuteBillQuery'
          },
          {
            key: 'kingdeeConfigJson', kind: 'block',
            aliases: ['kingdeeConfigJson', 'kingdeeConfig', 'kingdee', 'auth', 'authorization'],
            sample: [{ name: 'X-KDApi-AcctID', value: '{{global.X-KDApi-AcctID}}', type: 'string', desc: '第三方授权' }]
          },
          {
            key: 'requestBodyJson', kind: 'block',
            aliases: ['requestBodyJson', 'requestBody', 'goBody', 'goBodyJson'],
            fromParams: { location: ['body', 'requestbody'], outbound: true },
            sample: [{ name: 'FieldKeys', value: '{{body.入站参数名}}', type: 'string', desc: '说明' }]
          }
        ]
      },
      {
        index: 2, no: 3, title: '响应映射',
        fields: [
          {
            key: 'responseMappingJson', kind: 'outputs',
            aliases: ['responseMappingJson', 'responseMapping', 'outputParams', 'mappings', 'fields'],
            sample: [SAMPLE_OUTPUT]
          }
        ]
      }
    ]
  },

  /* ==================== MCP 配置页（单表单，2 段） ==================== */
  MCP: {
    page: 'MCP',
    label: 'MCP 配置页',
    bridgeType: 'MCP',
    steps: [
      {
        index: 0, no: 1, title: '端点与鉴权',
        fields: [
          {
            key: 'endpointUrl', kind: 'string',
            aliases: ['endpointUrl', 'endpoint', 'endpoint_url', 'url'],
            sample: 'https://mcp.example.com/mcp'
          },
          {
            key: 'staticHeaders', kind: 'kv',
            aliases: ['staticHeaders', 'staticHeader', 'headers'],
            sample: { Authorization: 'Bearer {{global.xxx}}' }
          },
          {
            key: 'queryParams', kind: 'kv',
            aliases: ['queryParams', 'query', 'queryString'],
            sample: { key: '{{global.xxx}}' }
          }
        ]
      },
      {
        index: 1, no: 2, title: '工具与超时',
        fields: [
          {
            key: 'defaultTool', kind: 'string',
            aliases: ['defaultTool', 'default_tool', 'toolName', 'tool'],
            sample: '工具名'
          },
          {
            key: 'enabledTools', kind: 'list',
            aliases: ['enabledTools', 'tools', 'whitelist', 'toolWhitelist'],
            sample: ['工具A', '工具B']
          },
          {
            key: 'timeoutSeconds', kind: 'number',
            aliases: ['timeoutSeconds', 'timeout', 'timeoutSec'],
            sample: 30
          }
        ]
      }
    ]
  }
}

/* ====================== 模版样例渲染 ====================== */

/** 按点路径写值（模版里允许用点路径表达 DTO 的嵌套层级） */
function setPath(obj, path, value) {
  const parts = String(path).split('.').filter(Boolean)
  let cur = obj
  for (let i = 0; i < parts.length - 1; i++) {
    const k = parts[i]
    if (!cur[k] || typeof cur[k] !== 'object') cur[k] = {}
    cur = cur[k]
  }
  if (parts.length) cur[parts[parts.length - 1]] = value
}

/** 按 kind 生成样例值（模板里没写 sample 时兜底） */
function sampleValueOf(field) {
  if (field.sample !== undefined) return field.sample
  switch (field.kind) {
    case 'number': return 0
    case 'path': return '/xxx'
    case 'kv': return { Authorization: 'Bearer xxx' }
    case 'list': return ['toolA', 'toolB']
    case 'outputs': return [SAMPLE_OUTPUT]
    case 'block': return [SAMPLE_ENTER_PARAM]
    default: return 'xxx'
  }
}

/** 生成「草稿模版」样例对象（用于渲染给技能文档的 JSON） */
export function buildTemplateSample(page) {
  const tpl = PAGE_TEMPLATES[page]
  if (!tpl) return {}

  const out = {}
  for (const step of tpl.steps) {
    const stepObj = {}
    for (const f of step.fields) setPath(stepObj, f.key, sampleValueOf(f))
    out['step' + step.no] = stepObj
  }
  return out
}

/** 把模版渲染成可直接贴进技能文档的 JSON 字符串 */
export function renderTemplateJson(page, pretty = true) {
  return JSON.stringify(buildTemplateSample(page), null, pretty ? 2 : 0)
}
