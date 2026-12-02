import request from '@csharp/utils/request'

export function listSqlConfig(query) {
  return request({ url: '/connect/sqlConfig/list', method: 'post', data: query })
}

export function getSqlConfig(id) {
  return request({ url: '/connect/sqlConfig/query', method: 'post', data: { id } })
}

export function addSqlConfig(data) {
  return request({ url: '/connect/sqlConfig/add', method: 'post', data })
}

export function updateSqlConfig(data) {
  return request({ url: '/connect/sqlConfig/edit', method: 'post', data })
}

export function delSqlConfig(id) {
  return request({ url: '/connect/sqlConfig/remove', method: 'post', data: { id } })
}

export function executeSql(data) {
  return request({ url: '/connect/sqlConfig/execute', method: 'post', data })
}

// 字段权限可配置的角色（后端已排除 admin）
export function getSqlFieldRoles() {
  return request({ url: '/connect/sqlConfig/roles', method: 'post' })
}

// 获取存储过程的入参定义（用于回填入参表格）
export function getProcParams(data) {
  return request({ url: '/connect/sqlConfig/procParams', method: 'post', data })
}

// 调用 SQL 连接器：从请求头 BridgeId 获取 ID，JSON 请求体传参，发起正式调用（应用出参映射）
export function callSqlConfig(data, bridgeId) {
  return request({
    url: '/connect/sqlConfig/call',
    method: 'post',
    data,
    headers: { BridgeId: bridgeId }
  })
}

export function exportSqlConfig(data) {
  return request({url: 'connect/sqlConfig/export',method: 'post',data: data })
}

export function importSqlConfig(data) {
  return request({url: 'connect/sqlConfig/import',method: 'post',data: data})
}
