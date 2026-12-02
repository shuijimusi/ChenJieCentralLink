/**
 * Body 树结构签名工具（性能优化）
 *
 * 结构签名在 BodyParamTree / config.vue 的模板和 computed 中被高频调用
 * （每行渲染都要计算容器行的签名用于下拉选项匹配），这里用 WeakMap 缓存
 * 避免每次渲染都递归整棵子树拼接字符串。
 *
 * ⚠️ 重要：缓存 key 是树节点对象。凡是【直接修改】节点 outType 或 children
 *    的操作（不替换整棵树引用的操作），必须随后调用 invalidateStructureSigCache()，
 *    否则签名会过期导致匹配错误。替换整棵树（新对象）时无需失效。
 */
let _sigCache = new WeakMap()

/** 计算树节点的结构签名：递归比较类型与每层子节点结构（带缓存） */
export function getStructureSignatureCached(node) {
  if (!node) return 'null'
  const cached = _sigCache.get(node)
  if (cached !== undefined) return cached
  const sig = _computeStructureSignature(node)
  _sigCache.set(node, sig)
  return sig
}

function _computeStructureSignature(node) {
  const type = node.outType || 'string'
  if (type !== 'object' && type !== 'array') return type
  const children = node.children || []
  const childSigs = children.map(c => getStructureSignatureCached(c))
  // 数组有序（按索引），对象无序（排序后比较，因字段名可能不同）
  if (type === 'array') {
    return `array[${childSigs.join(',')}]`
  }
  return `object{${[...childSigs].sort().join(',')}}`
}

/** 失效全部签名缓存（树结构发生变化时调用） */
export function invalidateStructureSigCache() {
  _sigCache = new WeakMap()
}
