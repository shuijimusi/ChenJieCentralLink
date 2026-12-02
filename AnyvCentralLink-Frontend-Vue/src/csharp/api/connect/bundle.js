import request from '@csharp/utils/request'

/**
 * 打包中心：把暂存区收集的资源打成一个包导出。
 * @param {object} ids 形如 { bridge: [1,2], stream: [5] } —— 按资源类型分组的主键
 */
export function exportBundle(ids) {
  return request({
    url: '/connect/bundle/export',
    method: 'post',
    data: { ids }
  })
}

/**
 * 打包中心：把包导入落库（整包单事务）。
 * @param {object} bundle 包内容（导出的 json 原样回传）
 * @param {string} conflictPolicy 冲突策略：
 *   - 'skip'（默认）：同名/同 key 已存在则跳过该条，在结果里逐条报告
 *   - 'rename'：同名/同 key 已存在则自动改名为「原名_导入1」建副本，
 *               并让包内引用（画布节点 / 技能步骤 / 任务绑定 / {{global.key}}）一并指向新建的这份
 *   - 'overwrite'：尚未实现，传了按 skip 处理并在结果里说明
 */
export function importBundle(bundle, conflictPolicy = 'skip') {
  return request({
    url: '/connect/bundle/import',
    method: 'post',
    data: { bundle, conflictPolicy }
  })
}
