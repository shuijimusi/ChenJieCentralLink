import request from '@csharp/utils/request'

// 分页参数通过 URL query string 传递，例如：/connect/sqlConnection/list?pageNum=1&pageSize=10
export function listSqlConnection(params) {
  const { pageNum, pageSize, ...rest } = params || {}
  return request({
    url: '/connect/sqlConnection/list',
    method: 'post',
    params: { pageNum: pageNum ?? 1, pageSize: pageSize ?? 10 },
    data: rest
  })
}

// 单条详情：编辑弹窗用（密码按角色返回明文或掩码）
export function getSqlConnection(id) {
  return request({ url: '/connect/sqlConnection/query', method: 'post', data: { id } })
}

export function addSqlConnection(data) {
  return request({ url: '/connect/sqlConnection/add', method: 'post', data })
}

export function updateSqlConnection(data) {
  return request({ url: '/connect/sqlConnection/edit', method: 'post', data })
}

export function delSqlConnection(ids) {
  return request({ url: '/connect/sqlConnection/remove', method: 'post', data: ids })
}

export function testSqlConnection(data) {
  return request({ url: '/connect/sqlConnection/test', method: 'post', data })
}

export function importBatch(data) {
  return request({ url: '/connect/sqlConnection/importBatch', method: 'post', data })
}
