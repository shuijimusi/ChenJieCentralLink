import request from '@csharp/utils/request'

/**
 * AI 授权管理（对话模型）接口。
 * 与 chat.js 里的 listAiModels() 区分：那个是对话页只读下拉（只返回启用项），
 * 这里是管理视角，含未启用项与密钥引用、模型列表、单价等完整字段。
 */

// 授权列表（管理视角，含未启用；授权数量少不分页）
export function listModelAuth(data) {
  return request({
    url: '/ai/model/list',
    method: 'post',
    data
  })
}

// 顶部统计：N 个授权 / N 个模型 / N 个已启用
export function getModelAuthSummary() {
  return request({
    url: '/ai/model/summary',
    method: 'post'
  })
}

// 新增授权
export function addModelAuth(data) {
  return request({
    url: '/ai/model/add',
    method: 'post',
    data
  })
}

// 编辑授权
export function editModelAuth(data) {
  return request({
    url: '/ai/model/edit',
    method: 'post',
    data
  })
}

// 删除授权（软删）。后端入参是裸数组，别包成 { ids: [] }
export function delModelAuth(ids) {
  return request({
    url: '/ai/model/remove',
    method: 'post',
    data: ids
  })
}

// 启用 / 停用
export function setModelAuthStatus(id, status) {
  return request({
    url: '/ai/model/status',
    method: 'post',
    data: { id, status }
  })
}

// 设为默认模型（后端会清掉其它行的默认标记，全站唯一）
export function setModelAuthDefault(id) {
  return request({
    url: '/ai/model/default',
    method: 'post',
    data: { id }
  })
}

// 连接测试：后端按该授权配置向上游发一个最小对话请求
// silent401：探活失败只提示、不登出 —— 否则测试连接一失败就整页跳回登录
export function testModelAuth(id) {
  return request({
    url: '/ai/model/test',
    method: 'post',
    data: { id },
    silent401: true
  })
}

// 获取模型清单：用界面上填的 API 地址 + 密钥直接去上游拉（OpenAI 协议 GET {地址}/models）。
// 地址与密钥都还没保存，后端只发一次请求、不落库；超时给长一点（有些网关 /models 比较慢）。
export function fetchModelList(data) {
  return request({
    url: '/ai/model/fetch',
    method: 'post',
    data,
    timeout: 60000,
    silent401: true
  })
}

// 测试连通（草稿态）：授权还没保存，也能按界面当前填的地址 / 密钥 / 模型名探活
export function testModelDraft(data) {
  return request({
    url: '/ai/model/testDraft',
    method: 'post',
    data,
    timeout: 60000,
    silent401: true
  })
}
