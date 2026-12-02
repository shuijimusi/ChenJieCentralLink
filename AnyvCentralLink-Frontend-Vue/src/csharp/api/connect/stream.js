import request from '@csharp/utils/request'

// 查询stream列表（分页走 params，搜索条件走 data）
export function listStream(query) {
  const { pageNum, pageSize, ...rest } = query || {}
  return request({
    url: '/connect/stream/list',
    method: 'post',
    params: { pageNum: pageNum ?? 1, pageSize: pageSize ?? 20 },
    data: rest
  })
}

// 新增stream
export function addStream(data) {
  return request({
    url: '/connect/stream/add',
    method: 'post',
    data: data
  })
}

// 修改stream
export function updateStream(data) {
  return request({
    url: '/connect/stream/edit',
    method: 'post',
    data: data
  })
}

// 删除stream（支持单删/多删，data 为 id 数组，如 [1,2,3]）
export function delStream(data) {
  return request({
    url: '/connect/stream/remove',
    method: 'post',
    data: data
  })
}

// 设置上线/下线状态
export function setOnline(data) {
  return request({
    url: '/connect/stream/setOnline',
    method: 'post',
    data: data
  })
}

// 保存画布配置
export function saveStreamChart(data) {
  return request({ url: '/connect/stream/savechart', method: 'post', data })
}
// 读取画布配置
export function getStreamChart(id) {
  return request({ url: '/connect/stream/getchart', method: 'post', data: { id } })
}
// 执行连接流
export function runStream(data) {
  return request({ url: '/connect/stream/run', method: 'post', data })
}

// 按 logId 查询连接流结构化执行报告（输入、节点轨迹、最终输出）
export function getStreamRunLog(logId) {
  return request({ url: `/connect/stream/runLog/${encodeURIComponent(logId)}`, method: 'get' })
}
