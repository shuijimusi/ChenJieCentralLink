import request from '@csharp/utils/request'

// 查询bridge列表
// 分页参数通过 URL query string 传递，例如：/connect/bridge/list?pageNum=1&pageSize=20
export function listBridge(query) {
  const { pageNum, pageSize, ...rest } = query || {}
  return request({
    url: '/connect/bridge/list',
    method: 'post',
    params: { pageNum: pageNum ?? 1, pageSize: pageSize ?? 20 },
    data: rest
  })
}

// 新增bridge
export function addBridge(data) {
  return request({
    url: '/connect/bridge/add',
    method: 'post',
    data: data
  })
}

// 修改bridge
export function updateBridge(data) {
  return request({
    url: '/connect/bridge/edit',
    method: 'post',
    data: data
  })
}

// 删除bridge（支持单删/多删，data 为 [{id, type}, ...] 数组）
export function delBridge(data) {
  return request({
    url: '/connect/bridge/remove',
    method: 'post',
    data: data
  })
}

// 设置上线/下线状态
export function setOnline(data) {
  return request({
    url: '/connect/bridge/setOnline',
    method: 'post',
    data: data
  })
}

// 批量设置归类（一级平台 / 二级子产品），横向列表的三级树靠这两个字段分组
export function setBridgeCategory(data) {
  return request({
    url: '/connect/bridge/setCategory',
    method: 'post',
    data: data
  })
}

// 查询 SQL 连接器配置（按 BridgeId 过滤）
export function listSqlConfig(query) {
  return request({
    url: '/connect/sqlConfig/list',
    method: 'post',
    data: query
  })
}
