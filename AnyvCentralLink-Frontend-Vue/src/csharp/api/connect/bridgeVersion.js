import request from '@csharp/utils/request'

// 连接器版本列表（不含快照内容，只有版本号 / 备注 / 创建人 / 是否当前版本）
export function listBridgeVersion(bridgeId) {
  return request({
    url: '/connect/bridge/version/list',
    method: 'post',
    data: { bridgeId }
  })
}

// 版本详情（含快照 JSON），用于「查看快照」
export function getBridgeVersionDetail(versionId) {
  return request({
    url: '/connect/bridge/version/detail',
    method: 'post',
    data: { versionId }
  })
}

// 把连接器当前配置存成一个新版本
export function createBridgeVersion(data) {
  return request({
    url: '/connect/bridge/version/create',
    method: 'post',
    data
  })
}

// 回滚到指定版本
export function rollbackBridgeVersion(versionId) {
  return request({
    url: '/connect/bridge/version/rollback',
    method: 'post',
    data: { versionId }
  })
}
