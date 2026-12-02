/**
 * 卡片列表通用工具（连接器 / 连接流 / 定时任务 / 技能 共用）
 *
 * 抽出来的原因：卡片上的「按名称取色头像」「取首字符」「格式化日期」「数 JSON 数组长度」
 * 这几件事四个页面完全一样，各写一份必然漂移（改了技能页忘了改连接器页）。
 */

/**
 * 头像色板：按名称哈希取色，保证同名固定同色。
 * ⚠️ 这是「多色用来区分实体」的调色板，不要按配色规范统一成主色 #409EFF
 *    —— 统一后所有卡片头像一个颜色，就失去了快速辨认的作用。
 */
export const AVATAR_COLORS = [
  '#6366f1', '#0ea5e9', '#10b981', '#f59e0b',
  '#ef4444', '#8b5cf6', '#14b8a6', '#ec4899',
  '#3b82f6', '#f97316'
]

/** 按名称首字符哈希取色（同一名称永远得到同一个颜色） */
export function avatarBg(name) {
  const s = String(name || '?')
  let h = 0
  for (let i = 0; i < s.length; i++) h = (h * 31 + s.charCodeAt(i)) % 99991
  return AVATAR_COLORS[h % AVATAR_COLORS.length]
}

/** 取首字符作为头像文字 */
export function avatarText(name) {
  const s = String(name || '').trim()
  return s ? s[0].toUpperCase() : '?'
}

/**
 * 展示更新时间，没有则退回创建时间。
 * 兼容 camelCase / snake_case 两种序列化（后端 Newtonsoft 用驼峰，
 * 但 SqlSugar 实体属性是 Create_time，两者都可能在响应里出现）。
 * 返回 'YYYY-MM-DD'，两者都没有时返回空串（由调用方决定显示什么兜底文案）。
 */
export function formatDate(item) {
  if (!item) return ''
  const d = item.updateTime || item.createTime || item.update_time || item.create_time || ''
  return d ? String(d).slice(0, 10) : ''
}

/**
 * 解析 JSON 数组字符串并返回元素个数。
 * 用于「技能 N 步」「连接流 N 个节点」这类计数；解析失败或不是数组一律返回 0。
 */
export function countJsonArray(json) {
  if (!json) return 0
  try {
    const arr = JSON.parse(json)
    return Array.isArray(arr) ? arr.length : 0
  } catch (e) {
    return 0
  }
}
