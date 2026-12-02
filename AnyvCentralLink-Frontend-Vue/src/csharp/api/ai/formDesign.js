import request from '@csharp/utils/request'

/**
 * 表单设计（「我的表单」）接口。
 *
 * 保存是唯一会**在数据库建表**的动作：新增时后端按表单字段 CREATE TABLE，
 * 更新时只补列（删掉的字段对应列会保留，历史数据不丢）。
 * 表名由用户在保存弹窗里指定，创建后不可修改。
 */

/** 我的表单列表（含填写凭证 formUuid / 表名 / 已收条数） */
export function listAiForms(data) {
  return request({
    url: '/ai/formdesign/list',
    method: 'post',
    data
  })
}

/** 表单详情（含规则原文，用于回填设计器） */
export function getAiForm(id) {
  return request({
    url: '/ai/formdesign/get',
    method: 'post',
    data: { id }
  })
}

/** 保存表单（新增/更新）。新增会在数据库创建物理表 —— 校验失败会返回中文原因 */
export function saveAiForm(data) {
  return request({
    url: '/ai/formdesign/save',
    method: 'post',
    data
  })
}

/** 删除表单（逻辑删除；物理表与已收数据保留） */
export function deleteAiForm(id) {
  return request({
    url: '/ai/formdesign/delete',
    method: 'post',
    data: { id }
  })
}

/** 开启/关闭填写（关闭后填写链接提示已停止收集） */
export function setAiFormEnable(id, isEnable) {
  return request({
    url: '/ai/formdesign/enable',
    method: 'post',
    data: { id, isEnable }
  })
}

/** 查看已收数据（分页，最新在前） */
export function listAiFormData(id, pageIndex = 1, pageSize = 20) {
  return request({
    url: '/ai/formdesign/data',
    method: 'post',
    data: { id, pageIndex, pageSize }
  })
}

// ---------- 以下是**免登录**的填写链路（后端 [AllowAnonymous]，只认 formUuid） ----------

/** 按凭证读表单定义（填写页渲染用） */
export function getFillForm(formUuid) {
  return request({
    url: '/ai/formfill/get',
    method: 'post',
    data: { formUuid }
  })
}

/** 提交填写数据 */
export function submitFillForm(formUuid, data) {
  return request({
    url: '/ai/formfill/submit',
    method: 'post',
    data: { formUuid, data }
  })
}
