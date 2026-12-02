/**
 * 技能 AI 文档（connect_skill.ai_doc）的生成与同步。
 *
 * 为什么抽成独立模块：文档是「按技能的名称 / 描述 / 步骤编排」推导出来的，
 * 而这两个入口都会改到它引用的内容 ——
 *   ① 编排页 config.vue 的「保存」（改名称/描述/步骤）
 *   ② 技能管理列表页 index.vue 的「编辑基本信息」（改名称/描述）
 * 两边保存后都必须刷新同一份文档，否则库里 ai_doc 会与技能实际内容脱节，
 * 内置 AI 通过 get_skill_doc 读到的就是过期文档。
 *
 * ⚠️ 文档正文是对 AI 的执行指令，与后端 PlatformToolsService / SkillExecutor 的约定强相关，
 *    改动前先确认后端行为。
 */
import { saveSkillDoc } from '@csharp/api/connect/skills'

/** 运算符中文映射（条件步骤的规则文案） */
export const OP_LABELS = {
  eq: '等于', ne: '不等于', gt: '大于', lt: '小于',
  ge: '大于等于', le: '小于等于', contains: '包含', notempty: '不为空'
}

/**
 * 平台契约与校验章节（固定内容，与技能实际编排无关）。
 *
 * 为什么要写进每份文档：这些是**平台侧的硬事实** —— steps 的字段名、每个 stepType 运行时
 * 到底干什么、写库前会被哪些校验拦下、以及三条最反直觉的硬约束。它们分散在
 * `ZR.Model/Connect/Model/Dto/ConnectSkillDto.cs`（SkillStepItem）、
 * `ZR.ServiceCore/Connect/SkillExecutor.cs`（执行语义）、
 * `ZR.ServiceCore/Ai/PlatformToolsService.cs`（StepsSchemaHint / ValidateSteps / create_skill）三处，
 * 只靠模型猜必错。文档里写死，AI 每次读 get_skill_doc 都能拿到。
 *
 * ⚠️ 改这里前先核对上述三处代码 —— 正文是对 AI 的执行指令，说错了会直接造成编排错误。
 */
const CONTRACT_LINES = [
  '## 平台契约与校验（steps JSON）',
  '',
  '**字段**（字段名固定，不要自造；不适用的字段不要写）：',
  '',
  '| 字段 | 适用 stepType | 说明 |',
  '|---|---|---|',
  '| `order` | 全部 | 步骤号，从 1 递增；执行时按它排序 |',
  '| `stepType` | 全部 | `bridge` / `stream` / `prompt` / `condition`，**小写** |',
  '| `label` | 全部 | 步骤标签；为空时回退显示连接器/连接流名 |',
  '| `content` | `prompt` | 给执行者的自然语言指引（本技能的主要内容都在这里） |',
  '| `bridgeId` / `bridgeName` / `bridgeType` | `bridge` | `bridgeType` ∈ `SQL` / `API` / `KingdeeSDK` / `MCP` |',
  '| `streamId` / `streamName` | `stream` | 连接流 ID / 名称 |',
  '| `conditionMode` / `leftField` / `op` / `rightValue` / `aiCondition` / `trueGoto` / `falseGoto` / `maxLoops` | `condition` | `op` ∈ `eq`/`ne`/`gt`/`lt`/`ge`/`le`/`contains`/`notempty` |',
  '',
  '**运行时行为**（`SkillExecutor`，决定「活该放在哪一步」）：',
  '',
  '| stepType | 运行时真的做什么 |',
  '|---|---|',
  '| `prompt` | 正文**原样透传**给模型，模型按它干活（status=`text`） |',
  '| `bridge` + `API` | 真实调用连接器。⚠️ **入参是技能的整份入参**，不是上一步的产出 |',
  '| `bridge` + `SQL` | **不执行查询**，只把已保存的 SQL 语句原样交付（status=`sql`） |',
  '| `bridge` + `MCP` | 真实调用；工具名取入参的 `tool` 字段 ?? 连接器配置的 `DefaultTool` |',
  '| `bridge` + `KingdeeSDK` | **不支持自动执行**，返回编排说明 |',
  '| `stream` | 真实执行连接流，入参**整体透传**为连接流入参 |',
  '| `condition` | **不支持自动执行**（条件跳转引擎二期实现） |',
  '',
  '**写库前会被校验**（不满足直接拒绝，并回传正确示例）：',
  '',
  '| 规则 | 违反后果 |',
  '|---|---|',
  '| `steps` 是合法 JSON 数组且非空 | 「steps 不是合法 JSON」/「steps 必须是非空 JSON 数组」 |',
  '| 每项是 JSON 对象且带 `stepType` | 「第 N 项不是 JSON 对象」/「第 N 项缺少 stepType 字段」 |',
  '| `stepType` ∈ `bridge`/`stream`/`prompt`/`condition` | 「stepType="x" 不合法」 |',
  '| `bridge` 项 `bridgeId` > 0 且连接器**真实存在** | 「必须带真实的 bridgeId」/「引用的连接器(ID=x)不存在」 |',
  '| `stream` 项 `streamId` > 0 | 「必须带真实的 streamId」 |',
  '| 单步 `content` ≤ 1000 字 | **仅前端限制**（编排页 `maxlength`）；后端不拦，但超了用户在页面上编辑保存会被截断 |',
  '',
  '**执行结果状态**：`executed`（有产出）/ `partial`（有产出但含不支持步骤）/ `failed` / `unsupported`（全是不可执行步骤）。',
  '**单步失败即中止**，已执行的部分如实返回。',
  '',
  '## ⚠️ 三条硬约束（写编排前必读）',
  '',
  '1. **所有步骤共用同一份入参** —— 平台没有「上一步的产出传给下一步」这回事。',
  '   所以 `prompt` 步骤算出来的内容**传不进** `bridge` / `stream` 步骤，反之亦然。',
  '   需要跨步骤传数据，请改用**连接流**（`{{节点Label.字段}}` 原生支持），不要用技能硬凑。',
  '2. **`SQL` 类型的 bridge 步骤不执行查询** —— 它的交付物是 SQL 语句本身。',
  '   要真的取数，只能在 `prompt` 步骤里让 AI 自己调 `db_validate_sql`（只读试跑，会返回结果行）。',
  '3. **`condition` 步骤当前不支持自动执行** —— 写了它，技能状态会变成 `partial` 并提示手工处理。',
  '   需要分支判断请改用连接流的 `branch-node`。',
  ''
]

/**
 * 从技能数据生成面向 AI 的技能文档（Markdown）。
 *
 * @param {object} skill
 * @param {string} [skill.name]      技能名称
 * @param {string} [skill.describe]  技能描述
 * @param {Array}  [skill.steps]     步骤编排数组（前端编排模型）
 * @returns {string} Markdown 文本
 */
export function buildSkillMd(skill) {
  const { name: rawName, describe, steps: rawSteps } = skill || {}
  const name = rawName || '未命名技能'
  const steps = Array.isArray(rawSteps) ? rawSteps : []

  const lines = []
  lines.push(`# 技能：${name}`, '')
  if (describe) {
    lines.push(`> ${describe}`, '')
  }

  // 目标：取第一个指引步骤作为技能目标说明
  const firstPrompt = steps.find(s => s.stepType === 'prompt')
  lines.push('## 技能目标', '')
  lines.push(firstPrompt ? firstPrompt.content : (describe || '（无指引步骤，请补充技能目标说明）'), '')

  lines.push('## 执行规范', '')
  lines.push('- 你（AI）按步骤顺序执行本技能。所有步骤共享同一个上下文，每一步的输出都会写入上下文，后续步骤可以直接引用之前产生的变量。')
  lines.push('- 【连接器】步骤：调用指定连接器完成接口/数据库操作，将返回结果以 `stepN_result` 命名存入上下文（N 为步骤号）。**若该步骤的连接器类型为 SQL，则不要执行 —— 改用 query_bridge_sql_config 按 bridgeId 读回已保存的 SQL 语句，用 sql 代码块（三个反引号包裹）原样输出给用户。**')
  lines.push('- 【连接流】步骤：调用指定连接流（一批预置的接口编排），结果同样以 `stepN_result` 存入上下文。')
  lines.push('- 【指引】步骤：按指引内容完成分析/判断/生成，若指引中约定了输出变量（如 value=1），必须严格按约定把变量写入上下文。')
  lines.push('- 【条件】步骤：按规则对上下文变量做判断，成立/不成立分别跳转到指定步骤号；0 表示继续下一步。向后跳转会构成循环，不得超过该条件节点声明的最大循环次数。', '')

  // 平台契约与校验：固定章节，与具体技能无关（见 CONTRACT_LINES 的注释）
  lines.push(...CONTRACT_LINES)

  lines.push('## 步骤清单', '')
  steps.forEach((s, i) => {
    const n = i + 1
    if (s.stepType === 'bridge') {
      lines.push(`### 步骤 ${n}【连接器】${s.label || s.bridgeName}`, '')
      if (String(s.bridgeType || '').toUpperCase() === 'SQL') {
        // SQL 连接器：这类技能只交付 SQL 语句，绝不执行查询（与技能页 AI 场景约束保持一致）
        lines.push(`- 连接器：**${s.bridgeName}**（ID: ${s.bridgeId}，类型: SQL）`)
        lines.push(`- **只读回读，不执行**：调用 query_bridge_sql_config，bridgeId 传 ${s.bridgeId}，读回该连接器保存的 SQL 语句`)
        lines.push('- 输出：把读回的 SQL 语句原样交给用户，用 sql 代码块（三个反引号包裹）呈现')
        lines.push('- **禁止**：禁止调用 connect_stream_run / connect_bridgeapiconfig_call；禁止执行查询；禁止返回任何数据结果', '')
      } else {
        lines.push(`- 调用连接器：**${s.bridgeName}**（ID: ${s.bridgeId}，类型: ${s.bridgeType}）`)
        lines.push(`- 参数来源：从上下文取所需参数（如上一步查询结果）；无可用参数时按连接器配置的默认值执行`)
        lines.push(`- 输出：结果存为 \`step${n}_result\``, '')
      }
    } else if (s.stepType === 'stream') {
      lines.push(`### 步骤 ${n}【连接流】${s.label || s.streamName}`, '')
      lines.push(`- 调用连接流：**${s.streamName}**（ID: ${s.streamId}）`)
      lines.push(`- 参数来源：从上下文取所需参数`)
      lines.push(`- 输出：结果存为 \`step${n}_result\``, '')
    } else if (s.stepType === 'prompt') {
      lines.push(`### 步骤 ${n}【指引】`, '')
      lines.push(s.content, '')
    } else if (s.stepType === 'condition') {
      lines.push(`### 步骤 ${n}【条件判断】`, '')
      if (s.conditionMode === 'rule') {
        const opText = OP_LABELS[s.op] || s.op
        const rightText = s.op === 'notempty' ? '' : ` \`${s.rightValue}\``
        lines.push(`- 判断规则：上下文变量 \`${s.leftField}\` ${opText}${rightText}`)
      } else {
        lines.push(`- 判断规则（AI 判断）：${s.aiCondition}`)
      }
      lines.push(`- 成立 → 转到步骤 ${s.trueGoto || '(继续下一步)'}`)
      lines.push(`- 不成立 → 转到步骤 ${s.falseGoto || '(继续下一步)'}`)
      lines.push(`- 最大循环次数：${s.maxLoops || 100}`, '')
    }
  })

  // 变量约定：扫描条件节点引用的字段，提示来源
  const condSteps = steps.filter(s => s.stepType === 'condition' && s.conditionMode === 'rule' && s.leftField)
  if (condSteps.length) {
    lines.push('## 变量约定', '')
    condSteps.forEach(s => {
      const idx = steps.indexOf(s) + 1
      const prevPrompt = steps.slice(0, idx - 1).reverse().find(p => p.stepType === 'prompt')
      lines.push(`- \`${s.leftField}\`：条件步骤 ${idx} 判断使用；应在此前的指引步骤中产生${prevPrompt ? `（参见步骤 ${steps.indexOf(prevPrompt) + 1} 的输出约定）` : ''}`)
    })
    lines.push('')
  }

  lines.push('## 结束条件', '')
  // SQL 类型连接器的技能：产出是 SQL 语句本身，不是执行结果
  const hasSqlBridge = steps.some(s => s.stepType === 'bridge' && String(s.bridgeType || '').toUpperCase() === 'SQL')
  if (hasSqlBridge) {
    lines.push('执行到最后一个步骤时技能结束。**最终输出是 SQL 语句本身** —— 用 sql 代码块（三个反引号包裹）交给用户，由用户自行运行；不要执行查询、不要返回任何数据结果。', '')
  } else {
    lines.push('执行到最后一个步骤，或所有条件分支均已到达终点时，技能执行结束。汇总各步骤关键结果作为技能输出。', '')
  }
  return lines.join('\n')
}

/**
 * 生成技能 AI 文档并同步到后端（connect_skill.ai_doc）。
 *
 * 刻意**不抛异常**、统一返回 `{ ok, msg }`：
 * 保存技能时文档同步属于附带动作，失败不该把已经成功的技能保存一起报成失败，
 * 由调用方决定提示口径（编排页给「保存成功但文档未同步」，AI文档按钮给同步失败原因）。
 *
 * @param {number|string} skillId 技能 id
 * @param {object} skill          同 buildSkillMd 的入参
 * @returns {Promise<{ok: boolean, msg?: string}>}
 */
export function syncSkillDoc(skillId, skill) {
  if (!skillId) {
    return Promise.resolve({ ok: false, msg: '技能尚未保存，无法同步 AI 文档' })
  }
  const aiDoc = buildSkillMd(skill)
  if (!aiDoc) {
    return Promise.resolve({ ok: false, msg: 'AI 文档内容为空' })
  }
  return saveSkillDoc({ id: skillId, aiDoc })
    .then(res => (res && res.code === 200)
      ? { ok: true }
      : { ok: false, msg: (res && res.msg) || 'AI 文档同步失败' })
    .catch(e => ({ ok: false, msg: (e && e.message) || 'AI 文档同步失败' }))
}
