import request from '@csharp/utils/request'

// 知识库列表（下拉选择用）
export function listKb() {
  return request({
    url: '/connect/kb/list',
    method: 'post'
  })
}

// 库主页卡片数据（含每个库最近文档）
export function kbOverview() {
  return request({
    url: '/connect/kb/overview',
    method: 'post'
  })
}

// 跨库文档搜索（库主页搜索框）
export function searchKbDoc(keyword) {
  return request({
    url: '/connect/kb/doc/search',
    method: 'post',
    data: { keyword }
  })
}

// 文档全文（预览/编辑用）
export function docContent(id) {
  return request({
    url: '/connect/kb/doc/content',
    method: 'post',
    data: { id }
  })
}

// 整文保存（预览页编辑：重新分块+向量化）
export function docFullUpdate(data) {
  return request({
    url: '/connect/kb/doc/fullupdate',
    method: 'post',
    data: data
  })
}

// 上传文档入库（docx/xlsx/txt/md）
export function uploadKbDoc(formData) {
  return request({
    url: '/connect/kb/doc/upload',
    method: 'post',
    headers: { 'Content-Type': 'multipart/form-data' },
    data: formData,
    timeout: 300000
  })
}

// 云端嵌入模型用量统计（调用次数 / token 累计）
export function getEmbedUsage() {
  return request({
    url: '/connect/kb/embed/usage',
    method: 'post'
  })
}

// 上传前同名检查：返回库内已存在的同名文档列表 [{ id, title }]
export function checkKbDocName(data) {
  return request({
    url: '/connect/kb/doc/checkname',
    method: 'post',
    data: data
  })
}

// AI 对话附件暂存：文件落服务端 kb-stage 目录（不入库），返回 { path, name, size }；
// 发送消息后 AI 用 kb_doc_ingest_file 工具把暂存文件正式入库（目标库由 AI 按对话语义决定）
export function stageKbDoc(formData) {
  return request({
    url: '/connect/kb/doc/stage',
    method: 'post',
    headers: { 'Content-Type': 'multipart/form-data' },
    data: formData,
    timeout: 300000
  })
}

// 文档分页列表（params 分页，data 搜索条件）
export function listKbDoc(query) {
  const { pageNum, pageSize, ...rest } = query || {}
  return request({
    url: '/connect/kb/doc/list',
    method: 'post',
    params: { pageNum: pageNum ?? 1, pageSize: pageSize ?? 20 },
    data: rest
  })
}

// 查看文档分块明细
export function docChunks(id) {
  return request({
    url: '/connect/kb/doc/chunks',
    method: 'post',
    data: { id }
  })
}

// 删除文档（连带删除全部分块，可重新入库恢复）
export function delKbDoc(id) {
  return request({
    url: '/connect/kb/doc/delete',
    method: 'post',
    data: { id }
  })
}

// 批量删除文档
export function batchDelKbDoc(ids) {
  return request({
    url: '/connect/kb/doc/batchdelete',
    method: 'post',
    data: { ids }
  })
}

// 检索测试：直接看命中块与分数
export function testKbSearch(data) {
  return request({
    url: '/connect/kb/test/search',
    method: 'post',
    data: data
  })
}

// 新建知识库
export function addKb(data) {
  return request({
    url: '/connect/kb/add',
    method: 'post',
    data: data
  })
}

// 编辑知识库（名称/描述）
export function editKb(data) {
  return request({
    url: '/connect/kb/edit',
    method: 'post',
    data: data
  })
}

// 删除知识库（软删，可重新入库恢复）
export function delKb(id) {
  return request({
    url: '/connect/kb/delete',
    method: 'post',
    data: { id }
  })
}

// 上传知识库头像（png/jpg/jpeg/webp）
export function uploadKbIcon(formData) {
  return request({
    url: '/connect/kb/icon/upload',
    method: 'post',
    headers: { 'Content-Type': 'multipart/form-data' },
    data: formData
  })
}

// 新增文档（手工录入文本，自动分块+向量化）
export function addKbDoc(data) {
  return request({
    url: '/connect/kb/doc/add',
    method: 'post',
    data: data
  })
}

// 编辑文档标题
export function editKbDoc(data) {
  return request({
    url: '/connect/kb/doc/edit',
    method: 'post',
    data: data
  })
}

// 编辑分块内容（保存后自动重新向量化）
export function editKbChunk(data) {
  return request({
    url: '/connect/kb/chunk/edit',
    method: 'post',
    data: data
  })
}

// 删除单个分块
export function delKbChunk(id) {
  return request({
    url: '/connect/kb/chunk/delete',
    method: 'post',
    data: { id }
  })
}

// ==================== 嵌入服务切换（库级绑定 + 云端 provider） ====================

// 云端嵌入服务列表（apiKey 脱敏展示）
export function listEmbedProviders() {
  return request({
    url: '/connect/kb/embed/providers',
    method: 'post'
  })
}

// 保存云端嵌入服务列表（apiKey 留空的项沿用旧值；返回脱敏列表）
export function saveEmbedProviders(data) {
  return request({
    url: '/connect/kb/embed/providers/save',
    method: 'post',
    data: data
  })
}

// 测试云端嵌入连接（返回实际维度；不在 1024/2048 档位判失败）
export function testEmbedConnection(data) {
  return request({
    url: '/connect/kb/embed/test',
    method: 'post',
    data: data
  })
}

// 切换知识库嵌入服务（写绑定 + 触发全量重构，期间该库检索不可用）
export function switchKbEmbed(data) {
  return request({
    url: '/connect/kb/embed/switch',
    method: 'post',
    data: data
  })
}

// 重构进度查询（done/total/failed/error/running/ok）
export function getRebuildStatus(kbCode) {
  return request({
    url: '/connect/kb/embed/rebuild/status',
    method: 'post',
    data: { kbCode }
  })
}

// 重构失败后续嵌（不清空向量，只补缺失行）
export function resumeKbRebuild(kbCode) {
  return request({
    url: '/connect/kb/embed/rebuild/resume',
    method: 'post',
    data: { kbCode }
  })
}

// 重构指定文档/批量重构（按当前库绑定重算这些文档的全部分块向量）
export function rebuildKbDocs(data) {
  return request({
    url: '/connect/kb/embed/rebuild/docs',
    method: 'post',
    data: data
  })
}
