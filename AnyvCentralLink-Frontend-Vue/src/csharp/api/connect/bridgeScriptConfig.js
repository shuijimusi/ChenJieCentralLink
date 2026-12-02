import request from '@csharp/utils/request'

// 查询连接器脚本配置（通过主表ID）
export function getBridgeScriptConfig(bridgeId) {
  return request({
    url: '/connect/bridgeScriptConfig/list',
    method: 'get',
    params: { bridgeId }
  })
}

// 新增/修改连接器脚本配置
export function updateBridgeScriptConfig(data) {
  return request({
    url: '/connect/bridgeScriptConfig/updata',
    method: 'post',
    data
  })
}

// 脚本接口的请求超时：全局 axios 只有 30 秒，脚本要跑几分钟，必须单独放宽。
// 这里取 5 分钟，与脚本默认的「执行超时」一致；调大脚本超时时记得一起调。
const SCRIPT_REQUEST_TIMEOUT = 300000

// 测试连接器脚本：用实时配置解析入参后在 Python 沙箱里跑一遍，返回上下文/产出/日志
export function testBridgeScript(data) {
  return request({
    url: '/connect/bridgeScriptConfig/test',
    method: 'post',
    data,
    timeout: SCRIPT_REQUEST_TIMEOUT
  })
}

// 调用连接器脚本：从请求头BridgeId获取ID，JSON请求体传参，正式执行脚本
// 请求体是调用方的业务参数（不含超时），这里同样按 5 分钟放宽。
export function callBridgeScript(data, bridgeId) {
  return request({
    url: '/connect/bridgeScriptConfig/call',
    method: 'post',
    data,
    headers: { BridgeId: bridgeId },
    timeout: SCRIPT_REQUEST_TIMEOUT
  })
}

// 获取下拉框选项（HTTP方法、Content-Type、参数类型、参数位置等，与 API 类型共用同一份字典）
export function getBridgeScriptConfigOptions() {
  return request({
    url: '/connect/bridgeScriptConfig/options',
    method: 'get'
  })
}
