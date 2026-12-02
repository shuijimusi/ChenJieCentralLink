import request from '@csharp/utils/request'

// 查询jobs列表
// 后端签名：List([FromBody] ConnectJobQueryDto query, PagerInfo pager)
// query 从 body 读，pager 从 URL query 读，所以要分开传
export function listJobs(query) {
  const { pageNum, pageSize, ...filters } = query
  return request({
    url: '/connect/jobs/list',
    method: 'post',
    data: filters,                        // 筛选条件 → body（中文无需URL编码）
    params: { pageNum, pageSize }         // 分页 → URL query → 绑定到 PagerInfo
  })
}

// 新增job
export function addJob(data) {
  return request({
    url: '/connect/jobs/add',
    method: 'post',
    data: data
  })
}

// 修改job
export function updateJob(data) {
  return request({
    url: '/connect/jobs/edit',
    method: 'post',
    data: data
  })
}

// 删除job（批量，后端接收 List<long> ids）
export function delJob(ids) {
  return request({
    url: '/connect/jobs/remove',
    method: 'post',
    data: ids
  })
}

// 批量导出（后端接收 List<long> ids，返回明细列表）
export function exportBatch(ids) {
  return request({
    url: '/connect/jobs/exportBatch',
    method: 'post',
    data: ids
  })
}

// 批量导入（后端接收 { jobs: [...] }）
export function importBatch(data) {
  return request({
    url: '/connect/jobs/importBatch',
    method: 'post',
    data
  })
}

// 设置上线/下线状态
export function setOnline(data) {
  return request({
    url: '/connect/jobs/setOnline',
    method: 'post',
    data: data
  })
}

// 查询定时任务日志（biz_log 分表，后端按时间范围路由物理表 UNION 合并分页）
export function listJobLogs(query) {
  const { pageNum, pageSize, beginTime, endTime, message, level, loggerName } = query
  return request({
    url: '/connect/jobLog/list',
    method: 'get',
    params: { pageNum, pageSize, beginTime, endTime, message, level, loggerName }
  })
}
