import request from '@csharp/utils/request'

// 平台 + 子产品树（含停用项），「平台配置」页面用
export function listPlatformTree() {
  return request({
    url: '/connect/platform/list',
    method: 'get'
  })
}

// 下拉候选项（只含启用项），连接器页面用
export function getPlatformOptions() {
  return request({
    url: '/connect/platform/options',
    method: 'get'
  })
}

export function addPlatform(data) {
  return request({
    url: '/connect/platform/addPlatform',
    method: 'post',
    data
  })
}

export function editPlatform(data) {
  return request({
    url: '/connect/platform/editPlatform',
    method: 'post',
    data
  })
}

export function removePlatform(id) {
  return request({
    url: '/connect/platform/removePlatform',
    method: 'post',
    data: { id }
  })
}

export function addSubProduct(data) {
  return request({
    url: '/connect/platform/addSub',
    method: 'post',
    data
  })
}

export function editSubProduct(data) {
  return request({
    url: '/connect/platform/editSub',
    method: 'post',
    data
  })
}

export function removeSubProduct(id) {
  return request({
    url: '/connect/platform/removeSub',
    method: 'post',
    data: { id }
  })
}

export function addVersion(data) {
  return request({
    url: '/connect/platform/addVersion',
    method: 'post',
    data
  })
}

export function editVersion(data) {
  return request({
    url: '/connect/platform/editVersion',
    method: 'post',
    data
  })
}

export function removeVersion(id) {
  return request({
    url: '/connect/platform/removeVersion',
    method: 'post',
    data: { id }
  })
}
