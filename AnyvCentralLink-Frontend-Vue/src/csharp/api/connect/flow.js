import request from '@csharp/utils/request'

// 连接流（Flow）相关接口
// 数据结构采用 AntV X6 的 cells JSON 格式：
// { flowId, flowName, cells: [ ... ] }
// 节点 shape: 'bridge-node' | 'gp-node' | 'condition-node'
//   - bridge-node / gp-node: ports = { in, out }
//   - condition-node（判断/分支）: ports = { in, out_true, out_false }，data.expression 为条件表达式
// 连线 edge: 普通节点出来的边无 condition；从 condition-node 的
//   out_true 口出来 => data.condition = true（绿色）
//   out_false 口出来 => data.condition = false（红色）
// 后端拓扑执行时，遇到 condition-node 计算 expression，仅激活满足条件的分支边。
// 后端 connect_flow 表 + FlowController 落地后应替换为真实请求；
// 目前 saveFlow 失败会由前端 localStorage 兜底，保证不丢数据。

// 获取连接流配置（X6 cells）
export function getFlow(flowId) {
  return request({
    url: '/connect/flow/' + flowId,
    method: 'get'
  })
}

// 保存连接流配置（cells）
export function saveFlow(data) {
  return request({
    url: '/connect/flow/save',
    method: 'post',
    data: data
  })
}
