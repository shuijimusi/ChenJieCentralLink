import request from '@csharp/utils/request'

// ============ 工具分组（AI 可调用工具的白名单分组） ============
// 设计要点：分组的 code 同时就是「场景标识 scope」。
// 某个页面把 scope=skill 传给 AI 接口时，后端就只把 code=skill 这组里的工具交给模型；
// 不传 scope 则全部放开。因此 **code 一旦被页面引用就不建议再改**，
// 改掉等于把那个页面的能力范围清空。

// 分组列表（含每个分组已选工具数量；分组数量少，不分页）
// silent404：该接口属于「可能还没上线」的探测型调用，页面命中 404 时会退回预览数据，
// 所以不弹全局错误提示（其余错误码照常提示）
export function listToolGroup(query) {
  return request({
    url: '/ai/toolgroup/list',
    method: 'post',
    data: query || {},
    silent404: true
  })
}

// 分组详情（含 toolNames 工具名数组）
export function queryToolGroup(id) {
  return request({
    url: '/ai/toolgroup/query',
    method: 'post',
    data: { id }
  })
}

// 新增 / 修改分组。id 为空 = 新增；toolNames 传工具名数组（字符串数组）
export function saveToolGroup(data) {
  return request({
    url: '/ai/toolgroup/save',
    method: 'post',
    data: data
  })
}

// 删除分组
export function delToolGroup(id) {
  return request({
    url: '/ai/toolgroup/remove',
    method: 'post',
    data: { id }
  })
}

// 启用 / 停用分组
export function setToolGroupStatus(data) {
  return request({
    url: '/ai/toolgroup/setStatus',
    method: 'post',
    data: data
  })
}

// ============ 工具目录 ============
// 平台当前注册给 AI 的全部工具（名称 / 描述 / 所属族 / 危险级别）。
// 后端从 PlatformToolsService 的注册表导出，是权威来源；
// 页面拉不到时会退回本地内置快照（见 views/connect/aiTools/toolCatalog.js），
// 仅用于后端接口就绪前预览，不参与保存。
export function listAllTools() {
  return request({
    url: '/ai/tool/catalog',
    method: 'post',
    silent404: true
  })
}
