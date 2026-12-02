import request from '@csharp/utils/request'

// OA审批同步（钉钉 → SQL Server）配置与执行接口

// 读取配置（密钥打码为 ****）
export function getOaEtlConfig() {
  return request({
    url: '/connect/oaEtl/config',
    method: 'get'
  })
}

// 保存配置（**** / 空 表示不修改已保存的密钥）
export function saveOaEtlConfig(data) {
  return request({
    url: '/connect/oaEtl/config',
    method: 'post',
    data
  })
}

// 测试钉钉连接（含权限与白名单探测）
export function testOaEtlDingtalk() {
  return request({
    url: '/connect/oaEtl/testDingtalk',
    method: 'post'
  })
}

// 探测后端服务器公网出口 IP（要填进钉钉应用「服务器出口 IP」白名单的值）
export function getOaEtlServerIp() {
  return request({
    url: '/connect/oaEtl/serverIp',
    method: 'get'
  })
}

// 测试目标数据库连接并确保 ETL 表就绪
export function testOaEtlDb() {
  return request({
    url: '/connect/oaEtl/testDb',
    method: 'post'
  })
}

// 验证模板：用 AgentID 查模板列表，把名称替换成 processCode 后回写配置
export function verifyOaEtlTemplates() {
  return request({
    url: '/connect/oaEtl/verifyTemplates',
    method: 'post'
  })
}

// 查询模板列表
export function listOaEtlTemplates() {
  return request({
    url: '/connect/oaEtl/templates',
    method: 'get'
  })
}

// 启动同步任务（full 全量 / incremental 增量）
export function runOaEtl(mode) {
  return request({
    url: '/connect/oaEtl/run',
    method: 'post',
    data: { mode }
  })
}

// 任务状态 + 日志尾部
export function getOaEtlStatus() {
  return request({
    url: '/connect/oaEtl/status',
    method: 'get'
  })
}

// 数据预览：读取目标库最近 120 天（硬限制）内的样例数据
export function previewOaEtl() {
  return request({
    url: '/connect/oaEtl/preview',
    method: 'get'
  })
}
