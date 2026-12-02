import request from '@csharp/utils/request'

// 查询globalProperties列表
// 注意：后端 GlobalPropertiesController.List 的方法签名为
//   List([FromBody] ConnectGlobalPropertiesQueryDto query, PagerInfo pager)
// query 由请求体(body) 绑定，分页参数(pageNum/pageSize) 由 PagerInfo 从 URL query string 绑定，
// 因此 pageNum/pageSize 必须走 params，其余查询条件走 data。
export function listGlobalProperties(query) {
  const { pageNum, pageSize, ...rest } = query || {}
  return request({
    url: '/connect/globalProperties/list',
    method: 'post',
    params: { pageNum: pageNum ?? 1, pageSize: pageSize ?? 10 },
    data: rest
  })
}

// 新增globalProperties
export function addGlobalProperties(data) {
  return request({
    url: '/connect/globalProperties/add',
    method: 'post',
    data: data
  })
}

// 修改globalProperties
export function updateGlobalProperties(data) {
  return request({
    url: '/connect/globalProperties/edit',
    method: 'post',
    data: data
  })
}

// 删除globalProperties（批量，后端接收 List<long> ids）
export function delGlobalProperties(ids) {
  return request({
    url: '/connect/globalProperties/remove',
    method: 'post',
    data: ids
  })
}
