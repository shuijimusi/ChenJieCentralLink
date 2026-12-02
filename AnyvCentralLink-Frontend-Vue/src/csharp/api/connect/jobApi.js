import request from '@csharp/utils/request'

// 查询单个 Job 的 HTTP 配置明细
export function getJobApiDetail(id) {
  return request({
    url: '/connect/jobApi/detail',
    method: 'post',
    data: { id }
  })
}

// 保存JobApi步骤1配置
export function saveJobApiStep1(data) {
  return request({
    url: '/connect/jobApi/save1',
    method: 'post',
    data
  })
}

// 保存JobApi步骤2配置
export function saveJobApiStep2(data) {
  return request({
    url: '/connect/jobApi/save2',
    method: 'post',
    data
  })
}

// 获取全局参数列表（用于存储目标下拉）
export function getGlobalPropertiesList(query) {
  return request({
    url: '/connect/jobApi/getglobalpropertiesList',
    method: 'post',
    data: query
  })
}

// 测试HTTP请求（类似 Postman Send）：用 url/method/body/headers 真实发一次请求
// data 字段对应后端 ConnectJobApiTestDto：
//   url: 请求地址
//   method: GET/POST/PUT/DELETE（默认 POST）
//   body: 请求体 JSON 字符串
//   headers: 请求头 JSON 字符串（如 {"Authorization":"Bearer xxx"}）
//   queryParams: 可选，query 参数 JSON 字符串，后端会拼接到 URL
export function testJobApi(data) {
  return request({
    url: '/connect/jobApi/test',
    method: 'post',
    data
  })
}

// 手动立即执行一次 ConnectJob（带运行时入参）：用于任务列表「立即执行」
// data: { id: 任务主键, inputParams: 用户填写的入参 JSON 字符串 { "name": "value" }，可空 }
// 后端会把用户填写的值覆盖任务保存的默认值(exampleValue)，未填写的回退默认值，真实发一次 HTTP
export function runConnectJobOnce(data) {
  return request({
    url: '/connect/jobApi/runOnce',
    method: 'post',
    data
  })
}

// 保存/更新任务入参定义（input_params）：用于立即执行弹窗里的「保存」按钮
// data: { id: 任务主键, inputParams: 入参定义数组 JSON 字符串 [{name,type,exampleValue,placeholder,description}] }
export function saveJobInputParams(data) {
  return request({
    url: '/connect/jobApi/saveInputParams',
    method: 'post',
    data
  })
}