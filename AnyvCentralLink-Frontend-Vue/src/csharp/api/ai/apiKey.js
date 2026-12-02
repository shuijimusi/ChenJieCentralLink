import request from '@csharp/utils/request'

/**
 * AI 开放平台 —— API 密钥管理与调用日志接口。
 *
 * ⚠️ 明文密钥只在 addKey / regenerateKey 的返回里出现**一次**（字段 plainKey），
 *    列表 / 详情接口永远只回脱敏串（keyMasked）。库里存的是 SHA256，反推不出来 ——
 *    用户没当场复制走，就只能重置。
 *
 * 后端路由 /ai/apikey，权限码 connect:apikey:*
 */

// ───────────── 密钥管理 ─────────────

// 密钥列表（脱敏）。授权数量少不分页，筛选条件走 data
export function listApiKey(data) {
  return request({
    url: '/ai/apikey/list',
    method: 'post',
    data
  })
}

// 顶部统计卡片：总数 / 启用中 / 今日调用 / 今日失败
export function getApiKeySummary() {
  return request({
    url: '/ai/apikey/summary',
    method: 'post'
  })
}

// 创建密钥。返回 { id, name, plainKey, keyMasked } —— plainKey 仅此一次
export function addApiKey(data) {
  return request({
    url: '/ai/apikey/add',
    method: 'post',
    data
  })
}

// 编辑密钥（不含密钥本体；要换密钥用 regenerateApiKey）
export function editApiKey(data) {
  return request({
    url: '/ai/apikey/edit',
    method: 'post',
    data
  })
}

// 删除密钥（软删，历史调用日志保留）。后端入参是裸数组，别包成 { ids: [] }
export function delApiKey(ids) {
  return request({
    url: '/ai/apikey/remove',
    method: 'post',
    data: ids
  })
}

// 启用 / 停用
export function setApiKeyStatus(id, status) {
  return request({
    url: '/ai/apikey/status',
    method: 'post',
    data: { id, status }
  })
}

// 重置密钥：旧密钥立即失效，返回一次性明文
export function regenerateApiKey(id) {
  return request({
    url: '/ai/apikey/regenerate',
    method: 'post',
    data: { id }
  })
}

// ───────────── 调用日志（核心需求：时间 + 内容） ─────────────

// 调用日志分页
export function listApiKeyLog(data) {
  return request({
    url: '/ai/apikey/log/list',
    method: 'post',
    data
  })
}

// 调用日志统计（总数 / 成功 / 失败 / 平均耗时 / 成本 / token）
export function getApiKeyLogSummary(data) {
  return request({
    url: '/ai/apikey/log/summary',
    method: 'post',
    data
  })
}
