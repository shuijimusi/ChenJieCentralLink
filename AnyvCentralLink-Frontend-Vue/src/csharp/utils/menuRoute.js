import router from '@/router'

/**
 * 按「路由地址末段」在已注册的动态路由中反查真实完整路径。
 *
 * 背景：本项目的路由由后端根据 sys_menu 动态生成（见 store/modules/permission.js + permission.js 里的 addRoute），
 * 页面的 URL 前缀取决于菜单挂在哪个父级（哪个区块）下。
 * 因此代码里绝不能写死 `/connect/xxx` 这类绝对路径，也不能假设「子页面与列表页同级」——
 * 菜单一旦调整所属区块，这些假设都会失效并跳到 404。
 *
 * 本方法只认「路径末段」（如 streamConfig），无论菜单被挂到哪个父级都能命中，天然免疫菜单搬家。
 *
 * @param {string} segment 路由地址末段，如 'streamConfig'
 * @returns {string|null} 命中的真实完整路径；未找到返回 null
 */
export function resolveMenuPath(segment) {
  if (!segment) return null
  const seg = String(segment).replace(/^\/+/, '').replace(/\/+$/, '')
  if (!seg) return null
  const suffix = `/${seg}`
  const hit = router.getRoutes().find((r) => r.path === suffix || r.path.endsWith(suffix))
  return hit ? hit.path : null
}

/**
 * 生成可安全跳转的菜单路径：优先按末段反查真实路径，
 * 查不到时退回相对路径（vue-router 会基于当前路径解析，作为兜底不至于直接炸）。
 *
 * @param {string} segment 路由地址末段
 * @param {string} [fallback] 自定义兜底值，默认等于 segment
 * @returns {string}
 */
export function menuPath(segment, fallback) {
  return resolveMenuPath(segment) || fallback || segment
}
