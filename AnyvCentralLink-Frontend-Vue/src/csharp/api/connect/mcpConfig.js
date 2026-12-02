import request from '@csharp/utils/request'

// MCP 连接器配置列表（按 bridgeId 过滤）
export function listMcpConfig(query) {
  return request({ url: '/connect/mcpConfig/list', method: 'post', data: query })
}

export function getMcpConfig(id) {
  return request({ url: '/connect/mcpConfig/query', method: 'post', data: { id } })
}

// 保存 MCP 连接器配置（按 dto.id 自动区分新增/修改，端点同步写连接器主表 url）
export function addMcpConfig(data) {
  return request({ url: '/connect/mcpConfig/add', method: 'post', data })
}

// 连通测试 / 工具调用测试：bridgeId 可空（未保存时直接用端点参数测试）；toolName 为空 = 连通 + 工具列表
export function testMcpConfig(data) {
  return request({ url: '/connect/mcpConfig/test', method: 'post', data })
}

// 正式调用 MCP 连接器：请求头 BridgeId 指定连接器，JSON 请求体作为工具 arguments
export function callMcpConfig(data, bridgeId, toolName) {
  return request({
    url: '/connect/mcpConfig/call',
    method: 'post',
    data,
    headers: { BridgeId: bridgeId, ToolName: toolName || '' }
  })
}
