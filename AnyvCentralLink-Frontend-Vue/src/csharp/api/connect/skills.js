import request from '@csharp/utils/request'

// 查询技能列表（分页走 params，搜索条件走 data）
export function listSkill(query) {
  const { pageNum, pageSize, ...rest } = query || {}
  return request({
    url: '/connect/skill/list',
    method: 'post',
    params: { pageNum: pageNum ?? 1, pageSize: pageSize ?? 20 },
    data: rest
  })
}

// 查询技能详情（含步骤编排）
export function querySkill(id) {
  return request({
    url: '/connect/skill/query',
    method: 'post',
    data: { id }
  })
}

// 新增技能
export function addSkill(data) {
  return request({
    url: '/connect/skill/add',
    method: 'post',
    data: data
  })
}

// 修改技能
export function updateSkill(data) {
  return request({
    url: '/connect/skill/edit',
    method: 'post',
    data: data
  })
}

// 删除技能（支持单删/多删，data 为 [{id}] 数组）
export function delSkill(data) {
  return request({
    url: '/connect/skill/remove',
    method: 'post',
    data: data
  })
}

// 设置上线/下线状态
export function setSkillOnline(data) {
  return request({
    url: '/connect/skill/setOnline',
    method: 'post',
    data: data
  })
}

// 保存技能的 AI 文档（Markdown，落库后内置 AI 可通过 get_skill_doc 工具读取）
export function saveSkillDoc(data) {
  return request({
    url: '/connect/skill/savedoc',
    method: 'post',
    data: data
  })
}

/**
 * 可用的技能分类列表（技能管理页用）。
 * 分类回答的是「这个技能是干什么的 / 用在哪个系统」（如金蝶）。
 * 取值 = 字典管理里「技能类型」大类（dict_type = connect_skill）下的启用子项，
 * 子项的 dict_value 作键值、dict_label 作显示名；
 * 返回项形如 { value: 'kingdee', label: '金蝶', isDefault: false }，
 * 且**永远包含**兜底的「待完善」。
 * 单独走这个接口而不是 /system/dict/data/type/{type}，是为了不要求 system:dict:list 权限。
 */
export function getSkillCategories() {
  return request({
    url: '/connect/skill/categories',
    method: 'post'
  })
}
