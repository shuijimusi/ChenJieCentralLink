import request from '@csharp/utils/request'

// 测试金蝶SDK请求：后端用 SDK 直接发起调用，返回耗时/大小/原始响应
export function testBridgeKingdeeSDK(data) {
  return request({
    url: '/connect/bridgeKingdeeSDKConfig/test',
    method: 'post',
    data
  })
}

// 获取金蝶SDK下拉框选项（如金蝶请求方法 kingdeeOperationType，由后端字典集中维护）
export function getKingdeeSelectOptions() {
  return request({
    url: '/connect/bridgeKingdeeSDKConfig/options',
    method: 'get'
  })
}

// 验证金蝶第三方授权配置（连通性检测）
// 后端签名为 [FromBody] ConnectBridgeKingdeeAuthCheckDto，请求体传 { kingdeeConfigJson: '<区块 jsonString>' }
export function checkKingdeeAuth(data) {
  return request({
    url: '/connect/bridgeKingdeeSDKConfig/checkAuth',
    method: 'post',
    data
  })
}

// 按连接器主表ID查询金蝶SDK配置（无配置时返回空结构，前端进入新建模式）
export function getBridgeKingdeeSDKConfig(bridgeId) {
  return request({
    url: '/connect/bridgeKingdeeSDKConfig/list',
    method: 'get',
    params: { bridgeId }
  })
}

// 新增/修改金蝶SDK配置（按 connectBridgeInfoId 执行 insert/update）
export function updateBridgeKingdeeSDKConfig(data) {
  return request({
    url: '/connect/bridgeKingdeeSDKConfig/updata',
    method: 'post',
    data
  })
}

// 批量导出金蝶SDK配置：按连接器主表ids导出，返回导出DTO列表（含 KingdeeSDKConfig 字段）
export function exportKingdeeConfig(ids) {
  return request({
    url: '/connect/bridgeKingdeeSDKConfig/export',
    method: 'post',
    data: { ids }
  })
}

// 批量导入金蝶SDK配置：接收导出DTO列表，事务内批量插入主表+副表
export function importKingdeeConfig(items) {
  return request({
    url: '/connect/bridgeKingdeeSDKConfig/import',
    method: 'post',
    data: { items }
  })
}
