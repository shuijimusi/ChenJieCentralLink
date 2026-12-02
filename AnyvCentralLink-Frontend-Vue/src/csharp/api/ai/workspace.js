import request from '@csharp/utils/request'

/**
 * AI 会话工作区（后端进程内暂存）。
 *
 * 它解决的问题：
 *   ① AI 跑工具时产出的「不适合进对话上下文」的大数据（MCP 远端工具清单、表结构、大结果集）；
 *   ② AI 生成、需要**交给前端页面消费**的配置草稿（如 connector:{bridgeId}:draft）。
 *
 * 前端只做两件事：
 *   - 每轮对话结束后 list('connector:')，把版本变大的草稿应用到页面表单；
 *   - 把只有页面才知道的数据（如步骤2的测试响应）put 上去给 AI 读。
 *
 * 权限由后端槽位注册表白名单控制：
 *   前端能写 connector:base / connector:testResult；**写不了** connector:draft（那是 AI 的产物）；
 *   也读不到 tmp: 自由区（那是 AI 自己的草稿纸）。
 */

/**
 * 列工作区条目（按会话 + 前缀）
 * @param {{conversationId: string, prefix?: string}} data
 * @returns {Promise} 条目数组：[{ key, version, owner, updatedAt, sizeBytes, data }]
 */
export function listAiWorkspace(data) {
  return request({
    url: '/ai/workspace/list',
    method: 'post',
    data
  })
}

/**
 * 写工作区条目（仅允许后端注册表标了 UiWritable 的槽位）
 * @param {{conversationId: string, key: string, json: string, mode?: 'replace'|'merge'}} data
 */
export function putAiWorkspace(data) {
  return request({
    url: '/ai/workspace/put',
    method: 'post',
    data
  })
}

/**
 * 删除单个条目（如保存成功后清掉草稿槽）
 * @param {{conversationId: string, key: string}} data
 */
export function removeAiWorkspace(data) {
  return request({
    url: '/ai/workspace/remove',
    method: 'post',
    data
  })
}

/**
 * 清空整个会话的工作区（点「新对话」时调用）
 * @param {{conversationId: string}} data
 */
export function clearAiWorkspace(data) {
  return request({
    url: '/ai/workspace/clear',
    method: 'post',
    data
  })
}

/** 连接器配置草稿的槽位键（前端唯一要读的槽；AI 写、前端读） */
export function connectorDraftKey(bridgeId) {
  return `connector:${bridgeId}:draft`
}

/** 连接器基线槽位键（前端写、AI 读：用户眼前这份配置） */
export function connectorBaseKey(bridgeId) {
  return `connector:${bridgeId}:base`
}

/** 连接器测试响应槽位键（前端写、AI 读：步骤2的测试响应体） */
export function connectorTestResultKey(bridgeId) {
  return `connector:${bridgeId}:testResult`
}
