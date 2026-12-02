/**
 * 一级平台 / 二级子产品 参考目录。
 *
 * 定位：**只是下拉框的候选项，不是外键字典**。
 *  - 用户可以自由输入目录里没有的值（el-select 开了 allow-create），
 *    所以业务上新增一个子产品不需要改代码、也不需要发版；
 *  - 这里列的是市面上常见的 ERP / MES / PLM 产品线，目的是让新建连接器时
 *    「点一下就能选」，而不是每次手打（手打容易多一个空格就分到另一组去）。
 *
 * 层级口径与产品定义一致：
 *   一级平台（金蝶 / 用友 / SAP … 或 ERP / MES / PLM 这类品类）
 *     └ 二级子产品（金蝶云星空 / U8+ / S4HANA …）
 *          └ 连接器（真正干活的，由用户自己建）
 *
 * ⚠️ 新增平台时记得同时补 subProducts，否则选了平台、子产品下拉会是空的。
 */

export const PLATFORM_CATALOG = [
  {
    name: '金蝶',
    // 排序有讲究：云星空和 K3 是当前实际在对接的两条线，放最前面；
    // 其余是真实存在但暂未使用的产品，留着方便以后直接选。
    subProducts: [
      '金蝶云星空',
      '金蝶K/3 Cloud',
      '金蝶K/3 WISE',
      '金蝶云苍穹',
      '金蝶EAS',
      '金蝶KIS',
      '金蝶云星辰',
      '金蝶精斗云'
    ]
  },
  {
    name: '用友',
    subProducts: [
      '用友U8+',
      '用友U9 cloud',
      '用友NC Cloud',
      '用友YonSuite',
      '用友T+',
      '用友T3/T6',
      '用友PLM'
    ]
  },
  {
    name: 'SAP',
    subProducts: ['SAP S/4HANA', 'SAP ECC', 'SAP Business One']
  },
  {
    name: 'Oracle',
    subProducts: ['Oracle EBS', 'Oracle Fusion Cloud ERP', 'Oracle NetSuite']
  },
  {
    name: 'Microsoft',
    subProducts: ['Dynamics 365 Finance', 'Dynamics 365 Business Central', 'Dynamics AX']
  },
  {
    // 品类级：不属于某一家厂商、但确实是"大平台"那一层的，归到 ERP 下
    name: 'ERP',
    subProducts: [
      '浪潮GS Cloud',
      '浪潮inSuite',
      '鼎捷T100',
      '鼎捷E10',
      '鼎捷易飞',
      '管家婆',
      '速达',
      '自研ERP'
    ]
  },
  {
    name: 'MES',
    subProducts: [
      '西门子 Opcenter',
      '罗克韦尔 FactoryTalk',
      '宝信MES',
      '鼎捷MES',
      '盘古MES',
      '摩尔元数MES'
    ]
  },
  {
    name: 'PLM',
    subProducts: [
      '西门子 Teamcenter',
      '达索 ENOVIA',
      'PTC Windchill',
      '思普PLM',
      '开目PLM'
    ]
  }
]

/** 平台名 → 子产品数组；未知平台返回空数组 */
export function subProductsOf(platform) {
  if (!platform) return []
  const hit = PLATFORM_CATALOG.find((p) => p.name === platform)
  return hit ? hit.subProducts : []
}

/** 所有平台名 */
export const PLATFORM_NAMES = PLATFORM_CATALOG.map((p) => p.name)
