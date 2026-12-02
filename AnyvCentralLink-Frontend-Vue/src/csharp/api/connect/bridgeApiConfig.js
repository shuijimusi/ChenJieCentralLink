import request from '@csharp/utils/request'

// 查询连接器API配置（通过主表ID）
export function getBridgeApiConfig(bridgeId) {
  return request({
    url: '/connect/bridgeApiConfig/list',
    method: 'get',
    params: { bridgeId }
  })
}

// 新增/修改连接器API配置
export function updateBridgeApiConfig(data) {
  return request({
    url: '/connect/bridgeApiConfig/updata',
    method: 'post',
    data
  })
}

// 删除连接器API配置
export function delBridgeApiConfig(id) {
  return request({
    url: '/connect/bridgeApiConfig/remove',
    method: 'post',
    data: { id }
  })
}

// 测试连接器API：实际发起HTTP调用，返回状态码/耗时/大小/响应体
export function testBridgeApi(data) {
  return request({
    url: '/connect/bridgeApiConfig/test',
    method: 'post',
    data
  })
}

// 调用连接器API：从请求头BridgeId获取ID，JSON请求体传参，发起正式HTTP调用
export function callBridgeApi(data, bridgeId) {
  return request({
    url: '/connect/bridgeApiConfig/call',
    method: 'post',
    data,
    headers: { BridgeId: bridgeId }
  })
}

// 获取下拉框选项（HTTP方法、Content-Type、参数类型、参数位置、响应类型等，由后端集中配置）
export function getBridgeApiConfigOptions() {
  return request({
    url: '/connect/bridgeApiConfig/options',
    method: 'get'
  })
}

// 批量导出连接器API配置：按连接器主表ids导出，返回DTO列表
export function exportApiConfig(ids) {
  return request({
    url: '/connect/bridgeApiConfig/export',
    method: 'post',
    data: { ids }
  })
}

// 批量导入连接器API配置：接收DTO列表，事务内插入主表+副表
export function importApiConfig(items) {
  return request({
    url: '/connect/bridgeApiConfig/import',
    method: 'post',
    data: { items }
  })
}
