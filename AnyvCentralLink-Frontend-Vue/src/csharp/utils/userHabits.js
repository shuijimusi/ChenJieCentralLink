/**
 * 用户「操作习惯」——只存在本机 localStorage，不落库。
 *
 * 定位：这是"这台机器上我习惯怎么用"，不是账号级配置。
 * 换设备重设一次的成本很低，而做后端偏好表要配套接口、权限、迁移，
 * 收益不抵成本；等真的有多端同步诉求再往上抬。
 *
 * 目前几项：
 *   bridgeViewMode       连接器页面默认视图（card 卡片 / list 横向）
 *   bridgeTreeExpanded   连接器横向三级树默认是否展开
 *   streamViewMode       连接流页面默认视图（card 卡片 / list 横向）
 *   streamTreeExpanded   连接流横向树（类型 → 连接流）默认是否展开
 *   platformTreeExpanded 平台配置页树形表格默认是否展开
 */

const STORAGE_KEY = 'user-work-habits'

/** 旧版连接器视图偏好单独存过一个 key，迁移时读它兜底 */
const LEGACY_VIEW_MODE_KEY = 'connect-bridge-view-mode'

export const HABIT_DEFAULTS = {
  bridgeViewMode: 'card',
  // 连接器横向视图（平台 → 子产品 → 连接器）默认是否展开
  bridgeTreeExpanded: false,
  streamViewMode: 'card',
  // 连接流横向视图只有「类型 → 连接流」两级，默认展开；
  // 收起时整屏只剩几个分组标题，反而不好用（与连接器三级树口径不同）
  streamTreeExpanded: true,
  platformTreeExpanded: false
}

export function getHabits() {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (!raw) return { ...HABIT_DEFAULTS }
    const parsed = JSON.parse(raw)
    // 存坏了的 JSON / 存成了数组都退回默认值，不该因为一个偏好让页面打不开
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
      return { ...HABIT_DEFAULTS }
    }
    return { ...HABIT_DEFAULTS, ...parsed }
  } catch (e) {
    // 隐私模式下 localStorage 直接抛错
    return { ...HABIT_DEFAULTS }
  }
}

export function saveHabits(partial) {
  const next = { ...getHabits(), ...(partial || {}) }
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(next))
  } catch (e) {
    /* 存不下就算了，只影响下次进来的默认值 */
  }
  return next
}

/**
 * 迁移旧 key：以前连接器的视图偏好单独存在 connect-bridge-view-mode。
 * 已经写过新 key 就不动，避免覆盖用户后来的选择。幂等。
 */
export function migrateLegacyHabits() {
  try {
    if (localStorage.getItem(STORAGE_KEY)) return
    const legacy = localStorage.getItem(LEGACY_VIEW_MODE_KEY)
    if (legacy === 'card' || legacy === 'list') {
      saveHabits({ bridgeViewMode: legacy })
    }
  } catch (e) {
    /* ignore */
  }
}
