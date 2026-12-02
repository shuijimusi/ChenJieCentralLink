import request from '@csharp/utils/request'

// 按连接器ID查询「连接流」配置（未配置时返回空配置）
export function getBridgeStreamConfig(bridgeId) {
  return request({
    url: '/connect/bridgeStreamConfig/query',
    method: 'post',
    data: { bridgeId }
  })
}

// 保存配置（新增/修改 + 写入入站路径）
export function saveBridgeStreamConfig(data) {
  return request({
    url: '/connect/bridgeStreamConfig/save',
    method: 'post',
    data
  })
}

// 测试调用：直接跑绑定的连接流，返回执行结果与轨迹
export function testBridgeStream(data) {
  return request({
    url: '/connect/bridgeStreamConfig/test',
    method: 'post',
    data
  })
}
