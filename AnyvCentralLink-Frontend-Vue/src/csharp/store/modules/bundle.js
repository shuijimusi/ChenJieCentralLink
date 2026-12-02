/**
 * 打包中心暂存区（Bundle Staging Store）
 *
 * 设计要点：
 * - **纯前端状态**：在资源页勾选内容点「发送到打包中心」只是往这里塞一条记录，
 *   不产生任何后端请求、不碰数据库。只有回到打包中心点「导出」/「导入」才会打后端。
 * - **持久化**：persist 到 localStorage，刷新页面/切换路由后暂存内容不丢。
 * - **按资源类型分区**：同一资源类型内按 id 去重（重复发送视为「已在暂存区」，不报错）。
 *
 * 记录结构（staged item）：
 *   { resourceType: 'bridge', id: 12, name: 'MES取数', subType: 'API', from: '连接器' }
 * 其中 name/subType/from 只用于界面展示，真正参与导出的只有 resourceType + id。
 */
import { defineStore } from 'pinia'

/** 资源类型 → 中文名（与后端 ConnectBundleConsts.ResourceLabels 保持一致） */
export const RESOURCE_LABELS = {
  bridge: '连接器',
  sqlConnection: '数据源',
  globalProperties: '全局参数',
  stream: '连接流',
  skill: '技能',
  job: '定时任务'
}

/**
 * 落库顺序（界面上按此顺序分组展示，让用户直观看到「导入时会先建什么」）。
 * 与后端 ConnectBundleConsts.ResourceOrder 一致。
 */
export const RESOURCE_ORDER = [
  'sqlConnection',
  'globalProperties',
  'bridge',
  'stream',
  'skill',
  'job'
]

const useBundleStore = defineStore('bundle', {
  persist: {
    paths: ['items']
  },
  state: () => ({
    /** 已收集的资源，严格按 resourceType + id 去重 */
    items: []
  }),

  getters: {
    /** 总条数 */
    total() {
      return this.items.length
    },

    /** 是否为空 */
    isEmpty() {
      return this.items.length === 0
    },

    /** 按资源类型归组后的条目：{ sqlConnection: [...], bridge: [...] } */
    grouped() {
      const map = {}
      for (const type of RESOURCE_ORDER) map[type] = []
      for (const it of this.items) {
        if (!map[it.resourceType]) map[it.resourceType] = []
        map[it.resourceType].push(it)
      }
      return map
    },

    /** 归组后的可展示列表（含名称与数量，跳过空组） */
    groups() {
      const grouped = this.grouped
      return RESOURCE_ORDER
        .filter((type) => (grouped[type] || []).length > 0)
        .map((type) => ({
          resourceType: type,
          label: RESOURCE_LABELS[type] || type,
          count: grouped[type].length,
          items: grouped[type]
        }))
    },

    /** 导出请求体：{ bridge: [1,2], stream: [5] } —— 只带 resourceType + id */
    exportPayload() {
      const grouped = this.grouped
      const payload = {}
      for (const type of RESOURCE_ORDER) {
        const ids = (grouped[type] || []).map((it) => it.id).filter((id) => id > 0)
        if (ids.length > 0) payload[type] = ids
      }
      return payload
    },

    /** 概要文案，如「连接器 2 / 连接流 1」 */
    summaryText() {
      return this.groups.map((g) => `${g.label} ${g.count}`).join(' / ')
    }
  },

  actions: {
    /**
     * 发送一批资源到暂存区。
     * @param {string} resourceType 资源类型码
     * @param {Array<{id:number, name:string, subType?:string}>} rows 要发送的资源
     * @param {string} fromLabel 来源页面名（展示用，如「连接器」）
     * @returns {{added:number, duplicated:number}} 本次新增 / 已存在跳过 的条数
     */
    stage(resourceType, rows, fromLabel) {
      if (!resourceType || !Array.isArray(rows) || rows.length === 0) {
        return { added: 0, duplicated: 0 }
      }

      let added = 0
      let duplicated = 0

      for (const row of rows) {
        const id = Number(row?.id)
        if (!id || id <= 0) continue

        const exists = this.items.some(
          (it) => it.resourceType === resourceType && it.id === id
        )
        if (exists) {
          duplicated++
          continue
        }

        this.items.push({
          resourceType,
          id,
          name: row.name || `#${id}`,
          subType: row.subType || '',
          from: fromLabel || RESOURCE_LABELS[resourceType] || resourceType
        })
        added++
      }

      return { added, duplicated }
    },

    /** 从暂存区移除单条 */
    remove(resourceType, id) {
      const idx = this.items.findIndex(
        (it) => it.resourceType === resourceType && it.id === Number(id)
      )
      if (idx !== -1) this.items.splice(idx, 1)
    },

    /** 移除某一类资源（清空该分组） */
    removeGroup(resourceType) {
      this.items = this.items.filter((it) => it.resourceType !== resourceType)
    },

    /** 清空暂存区 */
    clear() {
      this.items = []
    },

    /**
     * 导入成功后刷新暂存区里的 id：把原名映射为新 id。
     * 用途：导入后如果用户想立刻把「刚导入的这批」再发一次到别的环境，
     * 暂存区里的旧 id 已经不存在于本环境，替换成新 id 才可用。
     * @param {object} resolvedIds 后端返回的 { bridge: { 名字: 新id } }
     */
    remapAfterImport(resolvedIds) {
      if (!resolvedIds) return
      const next = []
      for (const it of this.items) {
        const map = resolvedIds[it.resourceType]
        const newId = map?.[it.name]
        if (newId && newId > 0) {
          next.push({ ...it, id: newId })
        }
        // 没解析到新 id 的（被跳过 / 未导入）直接从暂存区移除，避免留下失效 id
      }
      this.items = next
    }
  }
})

export default useBundleStore
