/**
 * AI 草稿 **模版驱动解析引擎**。
 *
 * ── 定位 ─────────────────────────────────────────────────────────────────────
 * 契约的唯一来源是 `aiDraftTemplates.js`（模版）。这个文件只做三件事：
 *   1. 按模版声明，从草稿里**定位**每一个字段（顶层 / 嵌套层 / 各种别名都找得到）；
 *   2. 按模版的 kind 把值**归一化**成页面能直接吃的形态（区块字符串、行数组、键值对象…）；
 *   3. 按模版的 out 把值**落到页面 DTO 的位置**（点路径，自动建中间层）。
 *
 * 模版之外的写法只是**兜底兼容**（历史草稿），不是主路径 ——
 * 技能文档里贴的是模版，AI 照抄模版即可，前端不再为每一种摆法写代码。
 *
 * 铁律：**认不出来就返回 undefined**，调用方一律"只为显式给出的键赋值" ——
 * 否则 AI 只写一半就会把页面已填内容清空（原来的 `x = payload.x || ''` 正是清空元凶）。
 */

import { PAGE_TEMPLATES } from './aiDraftTemplates'

/* ====================== 基础工具 ====================== */

/** 构造区块 JSON 字符串（与 config.vue 的 makeBlock 同格式） */
function makeBlock(data, meta) {
  return JSON.stringify({ data: data || {}, meta: meta || {} })
}

function str(v) {
  if (v === undefined || v === null) return ''
  return typeof v === 'string' ? v : String(v)
}

/**
 * 按点路径读值。**模版里的键名就是 DTO 的键名/路径**（如
 * `enterApiDetailsAndGoUrlDetails.enterApiDetails.pathOrUrl`），所以这里必须支持点路径。
 */
function readPath(obj, path) {
  if (!obj) return undefined
  const p = String(path || '')
  if (!p) return undefined
  if (p.indexOf('.') < 0) return obj[p]

  let cur = obj
  for (const part of p.split('.')) {
    if (!cur || typeof cur !== 'object') return undefined
    cur = cur[part]
  }
  return cur
}

/** 按候选键名（可含点路径）取第一个「有值」的（空串/null/undefined 都算没给） */
function pick(obj, keys) {
  for (const k of keys) {
    const v = readPath(obj, k)
    if (v !== undefined && v !== null && v !== '') return v
  }
  return undefined
}

/**
 * 收集「可能承载字段的容器」，按优先级排列。
 * 为什么需要：实测 AI 会把该放顶层的字段塞进嵌套层 —— 例如把 enterHeadersJson /
 * enterBodyJson 塞进 enterApiDetailsAndGoUrlDetails 里面（而不是与它平级）。
 *
 * @param {object} p            payload
 * @param {string[]} excludeKeys 要排除的嵌套层（出站那一步要排 enterApiDetails，免得取到入站的 URL）
 */
function candidates(p, excludeKeys = []) {
  const out = []
  const push = v => {
    if (v && typeof v === 'object' && !Array.isArray(v) && !out.includes(v)) out.push(v)
  }
  push(p)

  const nested = p && p.enterApiDetailsAndGoUrlDetails
  push(nested)
  if (!excludeKeys.includes('enterApiDetails')) push(nested && nested.enterApiDetails)
  if (!excludeKeys.includes('goUrlDetails')) push(nested && nested.goUrlDetails)

  for (const k of ['data', 'payload', 'config', 'details', 'data_json']) push(p && p[k])
  return out
}

/** 在多个候选容器里依次按键名取第一个「有值」的 */
function pickIn(containers, keys) {
  for (const c of containers || []) {
    const v = pick(c, keys)
    if (v !== undefined) return v
  }
  return undefined
}

/** 在多个候选容器里依次按键名（可含点路径）取第一个**能解析成区块**的值（跳过 {} / "" 继续往后找） */
function firstBlock(containers, keys) {
  for (const c of containers || []) {
    for (const k of keys) {
      const b = toBlock(readPath(c, k))
      if (b !== undefined) return b
    }
  }
  return undefined
}

/** 在多个候选容器里依次按键名（可含点路径）取第一个**能解析成键值对象**的值 */
function firstKv(containers, keys) {
  for (const c of containers || []) {
    for (const k of keys) {
      const kv = toKv(readPath(c, k))
      if (kv) return kv
    }
  }
  return undefined
}

function inferType(v) {
  if (typeof v === 'number') return 'number'
  if (typeof v === 'boolean') return 'boolean'
  return 'string'
}

/* ====================== 值 → 区块 / 行 / 键值 ====================== */

/** 参数行数组（[{name,value,required,type,desc}]）→ 区块；没有有效行返回 undefined */
function rowsToBlock(rows) {
  const data = {}
  const meta = {}
  let n = 0
  for (const r of rows || []) {
    if (!r || typeof r !== 'object') continue
    const name = str(r.name ?? r.key ?? r.fieldName ?? r.outName).trim()
    if (!name) continue
    const value = r.value ?? r.defaultValue ?? r.transform ?? r.sample ?? ''
    data[name] = value
    meta[name] = {
      type: str(r.type ?? r.dataType ?? r.outType) || inferType(value),
      required: !!r.required,
      description: str(r.desc ?? r.description)
    }
    n++
  }
  return n ? makeBlock(data, meta) : undefined
}

/** 扁平键值对象 → 区块（值即默认值；嵌套对象/数组按容器处理） */
function objToBlock(obj) {
  const data = {}
  const meta = {}
  let n = 0
  for (const [k, val] of Object.entries(obj || {})) {
    if (!k) continue
    if (val !== null && typeof val === 'object') {
      data[k] = val
      meta[k] = { type: Array.isArray(val) ? 'array' : 'object', required: false, description: '' }
    } else {
      data[k] = val === undefined ? '' : val
      meta[k] = { type: inferType(val), required: false, description: '' }
    }
    n++
  }
  return n ? makeBlock(data, meta) : undefined
}

/** 任意「像区块 / 像键值表」的值 → 区块字符串；认不出来返回 undefined */
function toBlock(v) {
  if (v === undefined || v === null) return undefined

  if (Array.isArray(v)) return rowsToBlock(v)

  if (typeof v === 'string') {
    const t = v.trim()
    if (!t) return undefined
    try {
      const o = JSON.parse(t)
      if (Array.isArray(o)) return rowsToBlock(o)
      if (o && typeof o === 'object') {
        if (o.data || o.meta) return o.data || o.meta ? makeBlock(o.data, o.meta) : undefined
        return objToBlock(o)
      }
    } catch {
      return undefined
    }
    return undefined
  }

  if (typeof v === 'object') {
    if (v.data || v.meta) return makeBlock(v.data, v.meta)
    return objToBlock(v)
  }
  return undefined
}

/** 任意「参数集合」（数组 / 键值对象 / 区块 / JSON 字符串）→ 统一行数组；认不出来返回 undefined */
function toRows(v) {
  if (v === undefined || v === null) return undefined
  if (Array.isArray(v)) {
    const rows = v.filter(x => x && typeof x === 'object')
    return rows.length ? rows : undefined
  }
  if (typeof v === 'string') {
    const t = v.trim()
    if (!t) return undefined
    try { return toRows(JSON.parse(t)) } catch { return undefined }
  }
  if (typeof v === 'object') {
    if (v.data && typeof v.data === 'object') {
      const meta = v.meta || {}
      const rows = Object.entries(v.data).map(([name, value]) => ({
        name,
        value,
        type: meta[name]?.type,
        required: !!meta[name]?.required,
        desc: meta[name]?.description
      }))
      return rows.length ? rows : undefined
    }
    const rows = Object.entries(v).map(([name, value]) => ({ name, value }))
    return rows.length ? rows : undefined
  }
  return undefined
}

/** 任意「键值集合」（KV 行数组 / 键值对象 / 区块）→ 普通对象；认不出来返回 undefined */
function toKv(v) {
  if (v === undefined || v === null) return undefined
  if (Array.isArray(v)) {
    const out = {}
    let n = 0
    for (const r of v) {
      if (!r || typeof r !== 'object') continue
      const k = str(r.key ?? r.name).trim()
      if (!k) continue
      out[k] = r.value ?? r.defaultValue ?? ''
      n++
    }
    return n ? out : undefined
  }
  if (typeof v === 'string') {
    const t = v.trim()
    if (!t) return undefined
    try { return toKv(JSON.parse(t)) } catch { return undefined }
  }
  if (typeof v === 'object') {
    if (v.data && typeof v.data === 'object') return toKv(v.data)
    return Object.keys(v).length ? { ...v } : undefined
  }
  return undefined
}

/* ====================== 页面相关的值处理 ====================== */

/** 入站路径归一：去掉 /api 前缀（页面只存前缀之后那段） */
function stripApiPrefix(path) {
  const v = str(path).trim()
  if (!v) return undefined
  return v.replace(/^\/?api(?=\/|$)/i, '') || '/'
}

/** 行 → SQL 入参行（保存接口 inputParams 的元素结构） */
function rowsToSqlInputs(rows) {
  const out = []
  for (const r of rows || []) {
    const name = str(r.name ?? r.paramName ?? r.key).trim()
    if (!name) continue
    out.push({
      name,
      type: str(r.type ?? r.dataType) || 'string',
      defaultValue: r.defaultValue ?? r.value ?? r.default ?? '',
      placeholder: str(r.placeholder) || '@' + name,
      description: str(r.description ?? r.desc)
    })
  }
  return out.length ? out : undefined
}

/** 行 → SQL 出参映射行（保存接口 outputParams 的元素结构） */
function rowsToSqlOutputs(rows) {
  const out = []
  for (const r of rows || []) {
    const columnName = str(r.columnName ?? r.field ?? r.fieldName ?? r.column ?? r.name).trim()
    if (!columnName) continue
    out.push({
      columnName,
      paramName: str(r.paramName ?? r.outputName ?? r.mapped ?? r.alias),
      exampleValue: r.exampleValue ?? r.sample ?? null
    })
  }
  return out.length ? out : undefined
}

/**
 * 出站参数值：显式值优先；`source: "fromInbound"` 时生成 {{header.x}} / {{body.x}} 引用。
 * 该用 header 还是 body，靠**入站 header 名单**判断 —— 不看名单就只能瞎猜。
 */
function resolveOutboundValue(it, inboundHeaderNames) {
  const explicit = it.value ?? it.defaultValue ?? it.transform ?? it.expression
  if (explicit !== undefined && explicit !== null && explicit !== '') return explicit

  const src = str(it.source).toLowerCase()
  const fromInbound = ['frominbound', 'inbound', 'fromenter', 'enter'].includes(src)
  if (!fromInbound) return ''

  const name = str(it.name)
  const isHeader =
    inboundHeaderNames.has(name.toLowerCase()) || str(it.fromLocation).toLowerCase() === 'header'
  return isHeader ? `{{header.${name}}}` : `{{body.${name}}}`
}

/* ====================== 模版驱动引擎 ====================== */

/** 按点路径写值，自动创建中间层：'a.b.c' → { a: { b: { c: v } } } */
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

/**
 * 在候选容器里找字段原始值：
 *   ① 先按模版的 key 找 —— key 就是保存/查询接口的键名或点路径，这是**主路径**
 *      （AI 直接拿读回的配置改，天然命中）；
 *   ② 找不到再用 aliases 兜底（AI 把结构写扁了、或写了别的别名时才走到这）。
 */
function findRaw(field, cs) {
  for (const c of cs) {
    const v = readPath(c, field.key)
    if (v !== undefined && v !== null && v !== '') return v
  }
  return pickIn(cs, field.aliases || [])
}

/** block 类型：优先直接给的行/区块/键值，其次从 params 数组按位置分流 */
function coerceBlock(field, cs, ctx) {
  const direct = firstBlock(cs, [field.key, ...(field.aliases || [])])
  if (direct !== undefined) return direct

  const fp = field.fromParams
  if (!fp) return undefined

  const rawParams = pickIn(cs, ['params', 'goParams', 'enterParams', 'mappings'])
  const list = Array.isArray(rawParams) ? rawParams : null
  if (!list) return undefined

  const locs = fp.location || []
  const notHeader = locs.includes('__notHeader__')
  const rows = list.filter(it => {
    if (!it || typeof it !== 'object') return false
    const loc = str(it.location).toLowerCase()
    return notHeader ? loc !== 'header' : locs.includes(loc)
  })
  if (!rows.length) return undefined

  const prepared = fp.outbound
    ? rows.map(it => ({ ...it, value: resolveOutboundValue(it, ctx.inboundHeaderNames) }))
    : rows
  return rowsToBlock(prepared)
}

/** list 类型：数组 / 逗号分隔字符串 → 字符串数组 */
function coerceList(raw) {
  if (raw === undefined) return undefined
  let arr
  if (Array.isArray(raw)) {
    arr = raw.map(t => (typeof t === 'string' ? t : str(t && (t.name ?? t.tool ?? t.toolName)))).filter(Boolean)
  } else if (typeof raw === 'string') {
    arr = raw.split(/[,，\s]+/).filter(Boolean)
  }
  return arr && arr.length ? arr : undefined
}

/**
 * outputs 类型：AI 可能给「列名→出参名」的扁平数组，也可能给标准区块。
 *   · out = responseMappingJson → **只有真·区块**（对象/字符串里带 data|meta）才走区块；
 *     数组一律走"列表"分支，交给页面按列名合并到已有结果行上。
 *     （若把 [{fieldName,outputName}] 这种数组硬转成区块，会丢掉 mapped 关系，映射就没了）
 *   · out = inputParams / outputParams → 统一成保存接口的行结构
 */
function coerceOutputs(field, raw) {
  if (raw === undefined) return undefined

  if (field.out === 'responseMappingJson') {
    if (Array.isArray(raw)) return { list: raw }
    if (raw && typeof raw === 'object' && (raw.data || raw.meta)) return { block: toBlock(raw) }
    if (typeof raw === 'string') {
      const t = raw.trim()
      if (t) {
        try {
          const o = JSON.parse(t)
          if (o && typeof o === 'object' && !Array.isArray(o) && (o.data || o.meta)) {
            return { block: toBlock(o) }
          }
        } catch {
          /* 非 JSON 字符串：当作没有，走下面的 toRows */
        }
      }
    }
    const rows = toRows(raw)
    return rows ? { list: rows } : undefined
  }

  const rows = Array.isArray(raw) ? raw : toRows(raw)
  if (!rows || !rows.length) return undefined
  const list = field.out === 'inputParams' ? rowsToSqlInputs(rows) : rowsToSqlOutputs(rows)
  return list ? { list } : undefined
}

/**
 * 模版驱动入口：把某一步的草稿归一化成「页面 DTO 的增量补丁」。
 *
 * @param {string} page      'API' | 'SQL' | 'KINGDEE' | 'MCP'
 * @param {number} stepIndex 步骤下标（0 起）
 * @param {object} payload   草稿里该 step 的内容
 * @param {object} ctx       { inboundHeaderNames }：出站 source=fromInbound 时判 header/body 用
 * @returns {object} 增量补丁；未识别到任何字段时返回 {}
 */
export function normalizeDraft(page, stepIndex, payload, ctx = {}) {
  const tpl = PAGE_TEMPLATES[page]
  if (!tpl) return payload || {}

  const step = tpl.steps.find(s => s.index === stepIndex)
  if (!step) return {}

  const p = payload || {}
  const context = {
    ...ctx,
    inboundHeaderNames: ctx.inboundHeaderNames instanceof Set
      ? ctx.inboundHeaderNames
      : new Set((ctx.inboundHeaderNames || []).map(n => str(n).toLowerCase()).filter(Boolean))
  }

  const patch = {}

  for (const field of step.fields) {
    // 每个字段各自决定要不要排除某个嵌套层（出站排 enterApiDetails，避免取到入站的 URL）
    const cs = candidates(p, field.excludeNested || [])
    const out = field.out || field.key

    if (field.kind === 'outputs') {
      const res = coerceOutputs(field, findRaw(field, cs))
      if (!res) continue
      if (res.block !== undefined) patch[out] = res.block
      // 列表一律落到模版声明的 out（SQL 第2步是 inputParams、第4步是 outputParams，不能写死）
      else if (res.list) patch[out] = res.list
      continue
    }

    if (field.kind === 'block') {
      const blk = coerceBlock(field, cs, context)
      if (blk !== undefined) setPath(patch, out, blk)
      continue
    }

    const raw = findRaw(field, cs)
    if (raw === undefined) continue

    let value
    switch (field.kind) {
      case 'number': {
        const n = Number(raw)
        if (!Number.isFinite(n) || n <= 0) continue
        value = n
        break
      }
      case 'path':
        value = stripApiPrefix(raw)
        if (value === undefined) continue
        break
      case 'kv':
        value = toKv(raw)
        if (!value) continue
        break
      case 'list':
        value = coerceList(raw)
        if (!value) continue
        break
      default:
        value = str(raw)
    }
    setPath(patch, out, value)
  }

  return patch
}

/* ====================== 兼容入口（四个页面各用其一） ====================== */

export function normalizeApiDraft(stepIndex, payload, ctx = {}) {
  return normalizeDraft('API', stepIndex, payload, ctx)
}

export function normalizeSqlDraft(stepIndex, payload, ctx = {}) {
  return normalizeDraft('SQL', stepIndex, payload, ctx)
}

export function normalizeKingdeeDraft(stepIndex, payload, ctx = {}) {
  return normalizeDraft('KINGDEE', stepIndex, payload, ctx)
}

export function normalizeMcpDraft(stepIndex, payload, ctx = {}) {
  return normalizeDraft('MCP', stepIndex, payload, ctx)
}

/* ====================== 合并 / 出参映射 ====================== */

/**
 * 以 base（当前表单导出的 DTO）为底座，只覆盖 patch 里**显式给出**的键。
 * 防清空的关键：AI 通常只写它这一段关心的字段，直接拿 patch 去 fill 会把其余字段重写成空。
 */
export function mergeDto(base, patch) {
  const out = { ...(base || {}), ...(patch || {}) }
  const baseNested = (base || {}).enterApiDetailsAndGoUrlDetails
  const patchNested = (patch || {}).enterApiDetailsAndGoUrlDetails
  if (baseNested || patchNested) {
    out.enterApiDetailsAndGoUrlDetails = { ...(baseNested || {}), ...(patchNested || {}) }
  }
  return out
}

/**
 * 把 AI 给的「列名 → 出参名」列表合并到**已有结果行**上（不重建整棵树，保留测试得到的类型/样例）。
 * 行字段名兼容 fieldName / columnName；出参名写入 outKey（API/金蝶=outputName，SQL=paramName）。
 * @returns {number} 命中行数
 */
export function mergeOutputMappings(rows, list, outKey = 'outputName') {
  if (!Array.isArray(list) || !list.length) return 0

  const byCol = {}
  for (const it of list) {
    if (!it || typeof it !== 'object') continue
    const col = str(it.columnName ?? it.field ?? it.fieldName ?? it.name).trim()
    if (!col) continue
    byCol[col] = str(it.paramName ?? it.outputName ?? it.mapped ?? it.alias).trim()
  }

  let hit = 0
  for (const row of rows || []) {
    const key = str(row.fieldName ?? row.columnName).trim()
    if (byCol[key] !== undefined) {
      row[outKey] = byCol[key]
      hit++
    }
  }
  return hit
}
