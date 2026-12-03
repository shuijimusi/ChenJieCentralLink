import Cookies from 'js-cookie'

const TokenKey = 'Admin-Token'
// 平台登录态与若依请求层共用同一份签名 JWT。
// spec110：若依请求层原先只认 Cookie Admin-Token，而平台登录写的是 localStorage，
// 导致若依 / C# 页面发出的请求不带 Authorization，接口就走了免认证分支。
const PlatformTokenKeys = ['ZR-Token', 'anyvcentrallink-token']

export function getToken() {
  const cookie = Cookies.get(TokenKey)
  if (cookie) return cookie
  for (const key of PlatformTokenKeys) {
    const value = localStorage.getItem(key)
    if (value) return value
  }
  return undefined
}

export function setToken(token) {
  Cookies.set(TokenKey, token)
  localStorage.setItem('ZR-Token', token)
}

export function removeToken() {
  Cookies.remove(TokenKey)
  PlatformTokenKeys.forEach((key) => localStorage.removeItem(key))
}
