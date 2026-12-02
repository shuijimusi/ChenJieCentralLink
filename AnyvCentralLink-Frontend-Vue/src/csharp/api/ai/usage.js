import request from '@csharp/utils/request'

/**
 * AI 用量统计接口。数据源 = ai_usage_log（每次对话一条，已把流式多轮工具调用的 usage 累加）。
 */

// 总览 4 张卡片：总输入 / 缓存命中 / 总输出 / 成本测算
export function usageSummary(data) {
  return request({
    url: '/ai/usage/summary',
    method: 'post',
    data
  })
}

// 明细行（按 模型×用户 聚合）
export function usageStat(data) {
  return request({
    url: '/ai/usage/stat',
    method: 'post',
    data
  })
}

// 筛选下拉：模型名 / 厂商 / 用户
export function usageOptions() {
  return request({
    url: '/ai/usage/options',
    method: 'post'
  })
}
