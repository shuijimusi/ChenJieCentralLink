<template>
  <div class="app-container">
    <!-- 顶部：基本信息 + 操作 -->
    <el-card shadow="never" class="mb8">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="80px" :inline="true">
        <el-form-item label="名称" prop="name">
          <el-input v-model="form.name" placeholder="技能名称" style="width: 260px" />
        </el-form-item>
        <el-form-item label="描述" prop="describe">
          <el-input v-model="form.describe" placeholder="技能描述（可选）" style="width: 360px" />
        </el-form-item>
        <!-- 分类：说明「这个技能是干什么的 / 用在哪个系统」（如金蝶）；取值 = 字典管理「技能类型」大类（connect_skill）下的子项；留空 / 已不存在的分类归入「待完善」 -->
        <el-form-item label="分类" prop="category">
          <el-select v-model="form.category" placeholder="待完善" clearable style="width: 180px">
            <el-option v-for="c in categoryList" :key="c.value" :label="c.label" :value="c.value" />
          </el-select>
          <!-- 字典大类下一条业务分类都没有时，下拉只剩兜底的「待完善」，看着像没给选项 -->
          <span v-if="!hasBusinessCategory" class="cfg-cat-warn">
            字典「技能类型」下还没有业务分类，下拉只有兜底的「待完善」。
            <el-link type="primary" :underline="false" @click="goDictManage">去字典管理新增</el-link>
            （在字典类型 <code>connect_skill</code> 下新增数据：字典标签填中文，字典键值填英文）
          </span>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" icon="check" :loading="saving" @click="handleSave">保存</el-button>
          <el-button icon="document" @click="openMdPreview">AI文档</el-button>
          <el-button icon="back" @click="handleBack">返回</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <!-- 步骤编排：横向节点流 -->
    <el-card shadow="never">
      <template #header>
        <span>步骤编排</span>
        <span style="margin-left: 10px; color: #909399; font-size: 12px">
          从左到右执行；指引步骤用文字给 AI 下指令；条件步骤按规则成立与否跳转到指定步骤号（0=继续下一步），向后跳转构成循环
        </span>
      </template>

      <div class="steps-flow">
        <template v-for="(step, index) in steps" :key="index">
          <!-- 连接器步骤 -->
          <div v-if="step.stepType === 'bridge'" class="step-node"
            :class="{ 'dragging': dragStartIndex === index, 'drag-over': dragOverIndex === index && dragStartIndex !== index }"
            :draggable="dragEnabledIndex === index"
            @dragstart="onDragStart(index, $event)" @dragend="onDragEnd"
            @dragover.prevent="dragOverIndex = index" @dragleave="dragOverIndex = null" @drop.prevent="onDrop(index)">
            <div class="step-head">
              <span class="drag-handle" title="拖拽调整顺序" @mousedown="dragEnabledIndex = index"><el-icon><rank /></el-icon></span>
              <span class="step-index">{{ index + 1 }}</span>
              <span class="step-title">步骤 {{ index + 1 }}</span>
              <el-tag size="small" style="margin-right: 6px">连接器</el-tag>
              <el-button link type="danger" icon="close" @click="removeStep(index)" />
            </div>
            <el-select v-model="step.bridgeId" placeholder="选择连接器" filterable style="width: 100%"
              @change="(id) => onBridgeChange(step, id)">
              <el-option v-for="b in bridgeOptions" :key="b.id" :label="b.name" :value="b.id">
                <span style="display:flex;justify-content:space-between;align-items:center">
                  <span>{{ b.name }}</span>
                  <el-tag size="small" :type="b.type === 'SQL' ? 'warning' : 'primary'">{{ b.type }}</el-tag>
                </span>
              </el-option>
            </el-select>
            <el-input v-model="step.label" placeholder="步骤标签（默认连接器名）" style="margin-top: 8px" />
          </div>

          <!-- 连接流步骤 -->
          <div v-else-if="step.stepType === 'stream'" class="step-node step-node-stream"
            :class="{ 'dragging': dragStartIndex === index, 'drag-over': dragOverIndex === index && dragStartIndex !== index }"
            :draggable="dragEnabledIndex === index"
            @dragstart="onDragStart(index, $event)" @dragend="onDragEnd"
            @dragover.prevent="dragOverIndex = index" @dragleave="dragOverIndex = null" @drop.prevent="onDrop(index)">
            <div class="step-head">
              <span class="drag-handle" title="拖拽调整顺序" @mousedown="dragEnabledIndex = index"><el-icon><rank /></el-icon></span>
              <span class="step-index step-index-stream">{{ index + 1 }}</span>
              <span class="step-title">步骤 {{ index + 1 }}</span>
              <el-tag size="small" type="warning" style="margin-right: 6px">连接流</el-tag>
              <el-button link type="danger" icon="close" @click="removeStep(index)" />
            </div>
            <el-select v-model="step.streamId" placeholder="选择连接流" filterable style="width: 100%"
              @change="(id) => onStreamChange(step, id)">
              <el-option v-for="s in streamOptions" :key="s.id" :label="s.name" :value="s.id" />
            </el-select>
            <el-input v-model="step.label" placeholder="步骤标签（默认连接流名）" style="margin-top: 8px" />
          </div>

          <!-- 文字指引步骤 -->
          <div v-else-if="step.stepType === 'prompt'" class="step-node step-node-prompt"
            :class="{ 'dragging': dragStartIndex === index, 'drag-over': dragOverIndex === index && dragStartIndex !== index }"
            :draggable="dragEnabledIndex === index"
            @dragstart="onDragStart(index, $event)" @dragend="onDragEnd"
            @dragover.prevent="dragOverIndex = index" @dragleave="dragOverIndex = null" @drop.prevent="onDrop(index)">
            <div class="step-head">
              <span class="drag-handle" title="拖拽调整顺序" @mousedown="dragEnabledIndex = index"><el-icon><rank /></el-icon></span>
              <span class="step-index step-index-prompt">{{ index + 1 }}</span>
              <span class="step-title">步骤 {{ index + 1 }}</span>
              <el-tag size="small" type="success" style="margin-right: 6px">指引</el-tag>
              <el-button link type="danger" icon="close" @click="removeStep(index)" />
            </div>
            <el-input v-model="step.content" type="textarea" :rows="4" maxlength="1000"
              placeholder="用文字描述这一步要做什么，指引 AI 下一步操作" />
          </div>

          <!-- 条件跳转步骤 -->
          <div v-else-if="step.stepType === 'condition'" class="step-node step-node-condition"
            :class="{ 'dragging': dragStartIndex === index, 'drag-over': dragOverIndex === index && dragStartIndex !== index }"
            :draggable="dragEnabledIndex === index"
            @dragstart="onDragStart(index, $event)" @dragend="onDragEnd"
            @dragover.prevent="dragOverIndex = index" @dragleave="dragOverIndex = null" @drop.prevent="onDrop(index)">
            <div class="step-head">
              <span class="drag-handle" title="拖拽调整顺序" @mousedown="dragEnabledIndex = index"><el-icon><rank /></el-icon></span>
              <span class="step-index step-index-condition">{{ index + 1 }}</span>
              <span class="step-title">步骤 {{ index + 1 }}</span>
              <el-tag size="small" type="danger" style="margin-right: 6px">条件</el-tag>
              <el-button link type="danger" icon="close" @click="removeStep(index)" />
            </div>

            <el-radio-group v-model="step.conditionMode" size="small" style="margin-bottom: 8px">
              <el-radio-button value="rule">规则</el-radio-button>
              <el-radio-button value="ai" disabled>AI判断</el-radio-button>
            </el-radio-group>

            <template v-if="step.conditionMode === 'rule'">
              <div class="cond-row">
                <el-input v-model="step.leftField" placeholder="上一步输出字段名" />
              </div>
              <div class="cond-row">
                <el-select v-model="step.op" style="width: 100%">
                  <el-option label="等于" value="eq" />
                  <el-option label="不等于" value="ne" />
                  <el-option label="大于" value="gt" />
                  <el-option label="小于" value="lt" />
                  <el-option label="大于等于" value="ge" />
                  <el-option label="小于等于" value="le" />
                  <el-option label="包含" value="contains" />
                  <el-option label="不为空" value="notempty" />
                </el-select>
              </div>
              <div class="cond-row" v-if="step.op !== 'notempty'">
                <el-input v-model="step.rightValue" placeholder="比较值" />
              </div>
            </template>
            <el-input v-else v-model="step.aiCondition" type="textarea" :rows="2"
              placeholder="用文字描述判断条件，执行时由 AI 判断成立与否" />

            <div class="cond-goto">
              <div class="cond-goto-row">
                <span class="cond-goto-label">成立→步骤</span>
                <el-input-number v-model="step.trueGoto" :min="0" :max="99" size="small" controls-position="right"
                  style="width: 90px" />
              </div>
              <div class="cond-goto-row">
                <span class="cond-goto-label">不成立→步骤</span>
                <el-input-number v-model="step.falseGoto" :min="0" :max="99" size="small" controls-position="right"
                  style="width: 90px" />
              </div>
              <div class="cond-goto-row">
                <span class="cond-goto-label">最大循环</span>
                <el-input-number v-model="step.maxLoops" :min="1" :max="10000" size="small" controls-position="right"
                  style="width: 90px" />
              </div>
              <div class="cond-tip">填 0 = 继续下一步；成立/不成立填更小步骤号 = 循环</div>
            </div>
          </div>

          <!-- 节点间箭头（也是投放区：拖到这里 = 插入到两个步骤中间） -->
          <div class="step-arrow" v-if="index < steps.length - 1"
            :class="{ 'arrow-over': dragOverArrow === index && dragStartIndex !== null }"
            @dragover.prevent="dragOverArrow = index; dragOverIndex = null"
            @dragleave="dragOverArrow = null"
            @drop.prevent="onDropBetween(index)">
            <el-icon><right /></el-icon>
          </div>
        </template>

        <!-- 添加步骤 -->
        <div class="step-add-wrap">
          <div class="step-add" @click="addStep('bridge')">
            <el-icon size="18"><plus /></el-icon><span>连接器步骤</span>
          </div>
          <div class="step-add step-add-stream" @click="addStep('stream')">
            <el-icon size="18"><plus /></el-icon><span>连接流步骤</span>
          </div>
          <div class="step-add step-add-prompt" @click="addStep('prompt')">
            <el-icon size="18"><chat-line-round /></el-icon><span>指引步骤</span>
          </div>
          <div class="step-add step-add-condition" @click="addStep('condition')">
            <el-icon size="18"><switch-icon /></el-icon><span>条件步骤</span>
          </div>
        </div>
      </div>

      <el-empty v-if="steps.length === 0" description="点击上方按钮添加第一个步骤"
        :image-size="60" style="padding: 12px 0" />
    </el-card>

    <!-- AI 技能文档预览 -->
    <el-dialog v-model="mdVisible" title="AI 技能文档（Markdown）" width="760px" top="6vh">
      <el-alert title="打开文档时会自动同步到后端，内置 AI 助手可通过 get_skill_doc 工具调用该文档" type="success" :closable="false" show-icon style="margin-bottom: 12px" />
      <el-input v-model="mdContent" type="textarea" :rows="26" readonly class="md-preview" />
      <template #footer>
        <el-button type="primary" icon="copy-document" @click="copyMd">复制</el-button>
        <el-button icon="download" @click="downloadMd">下载 .md</el-button>
        <el-button @click="mdVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup name="SkillConfig">
import { querySkill, addSkill, updateSkill, getSkillCategories } from '@csharp/api/connect/skills'
import { listBridge } from '@csharp/api/connect/bridge'
import { listStream } from '@csharp/api/connect/stream'
import { buildSkillMd, syncSkillDoc } from './skillDoc'
import { menuPath } from '@csharp/utils/menuRoute'
import { Right, Plus, ChatLineRound, Switch as SwitchIcon, Rank } from '@element-plus/icons-vue'

const { proxy } = getCurrentInstance()
const route = useRoute()
const router = useRouter()

/**
 * 兜底分类：与后端 ConnectSkillService.PendingCategory 保持一致（「待完善」）。
 * ⚠️ 必须等于字典 sys_dict_data 里（DictType='connect_skill' 且 DictLabel='待完善'）的 DictValue ——
 * 在字典管理里改了这个键值，这里和后端常量要一起改。
 */
const PENDING_CATEGORY = 'try'

const skillId = ref(Number(route.query.id || 0))
const saving = ref(false)
const form = ref({ name: '', describe: '', category: PENDING_CATEGORY })
const rules = {
  name: [{ required: true, message: '技能名称不能为空', trigger: 'blur' }]
}
const steps = ref([])
// 可选数据源（仅已上线）
const bridgeOptions = ref([])
const streamOptions = ref([])
// 技能分类下拉（字典管理「技能类型」大类 connect_skill 下的子项，永远含「待完善」）
const categoryList = ref([])

function loadCategories() {
  getSkillCategories().then(res => {
    categoryList.value = res.data || []
  }).catch(() => {
    // 拦截器已提示；下拉为空时仍可保存（后端会归入「待完善」）
  })
}

/**
 * 字典大类下是否存在「业务分类」（除兜底「待完善」之外的子项）；为 false 时给用户提示 + 入口。
 * ⚠️ 判据用后端返回的 isDefault（queryCategories 已把兜底那条标出来），
 *    不要拿本地常量 PENDING_CATEGORY 去比 —— 否则字典里一改兜底键值，这里就会误报。
 */
const hasBusinessCategory = computed(() =>
  categoryList.value.some((c) => c && c.value && !c.isDefault)
)

/** 跳到字典管理新增分类（按路由末段反查真实路径，菜单挪位置也不会 404） */
function goDictManage() {
  router.push({ path: menuPath('dict') })
}

function loadOptions() {
  listBridge({ pageNum: 1, pageSize: 500, IsOnline: 1 }).then(res => {
    bridgeOptions.value = (res.data?.result || []).map(b => ({ id: b.id, name: b.name, type: b.type }))
  })
  listStream({ pageNum: 1, pageSize: 500, isOnline: 1 }).then(res => {
    streamOptions.value = (res.data?.result || []).map(s => ({ id: s.id, name: s.name }))
  })
}

function addStep(type) {
  if (type === 'prompt') {
    steps.value.push({ stepType: 'prompt', content: '' })
  } else if (type === 'stream') {
    steps.value.push({ stepType: 'stream', streamId: null, streamName: '', label: '' })
  } else if (type === 'condition') {
    steps.value.push({
      stepType: 'condition', conditionMode: 'rule', leftField: '', op: 'eq', rightValue: '',
      aiCondition: '', trueGoto: 0, falseGoto: 0, maxLoops: 100, label: ''
    })
  } else {
    steps.value.push({ stepType: 'bridge', bridgeId: null, bridgeName: '', bridgeType: '', label: '' })
  }
}

function onBridgeChange(step, bridgeId) {
  const bridge = bridgeOptions.value.find(b => b.id === bridgeId)
  if (bridge) {
    step.bridgeName = bridge.name
    step.bridgeType = bridge.type
    if (!step.label || step.label === step._lastSourceName) step.label = bridge.name
    step._lastSourceName = bridge.name
  }
}

function onStreamChange(step, streamId) {
  const stream = streamOptions.value.find(s => s.id === streamId)
  if (stream) {
    step.streamName = stream.name
    if (!step.label || step.label === step._lastSourceName) step.label = stream.name
    step._lastSourceName = stream.name
  }
}

function removeStep(index) {
  steps.value.splice(index, 1)
}

/* ==================== 步骤拖拽排序 ==================== */
const dragEnabledIndex = ref(null) // 只有按住拖拽把手时节点才可拖（避免影响内部输入框）
const dragStartIndex = ref(null)   // 拖起的节点
const dragOverIndex = ref(null)    // 悬停目标节点（放到节点上 = 插到它前面）
const dragOverArrow = ref(null)    // 悬停的箭头间隙（放到箭头上 = 插到两节点中间）

function onDragStart(index, e) {
  dragStartIndex.value = index
  e.dataTransfer.effectAllowed = 'move'
}

function onDragEnd() {
  dragEnabledIndex.value = null
  dragStartIndex.value = null
  dragOverIndex.value = null
  dragOverArrow.value = null
}

/** 移动步骤到插入位（insertPos 为移除拖动节点前的原始位置语义，自动修正偏移） */
function moveTo(from, insertPos) {
  if (from === insertPos || from === insertPos - 1) {
    onDragEnd()
    return
  }
  const moved = steps.value.splice(from, 1)[0]
  steps.value.splice(from < insertPos ? insertPos - 1 : insertPos, 0, moved)
  onDragEnd()
  if (steps.value.some(s => s.stepType === 'condition')) {
    proxy.$modal.msgWarning('步骤顺序已调整，请检查条件步骤的跳转步骤号是否需要更新（跳转按位置计算，不会自动跟随）')
  }
}

/** 放到节点上：插到该节点前面 */
function onDrop(targetIndex) {
  const from = dragStartIndex.value
  if (from === null) {
    onDragEnd()
    return
  }
  moveTo(from, targetIndex)
}

/** 放到两节点之间的箭头上：插到这两个步骤中间 */
function onDropBetween(arrowIndex) {
  const from = dragStartIndex.value
  if (from === null) {
    onDragEnd()
    return
  }
  moveTo(from, arrowIndex + 1)
}

/** 加载技能详情并回填步骤（旧数据无 stepType 默认 bridge） */
function loadSkill() {
  if (!skillId.value) return
  querySkill(skillId.value).then(res => {
    const info = res.data || {}
    form.value = {
      name: info.name || '',
      describe: info.describe || '',
      // 分类为空（历史数据）时按「待完善」显示，保存时后端也会兜底成 PENDING_CATEGORY
      category: info.category || PENDING_CATEGORY
    }
    try {
      const arr = info.steps ? JSON.parse(info.steps) : []
      steps.value = arr.map(s => ({
        stepType: s.stepType || 'bridge',
        bridgeId: s.bridgeId || null,
        bridgeName: s.bridgeName || '',
        bridgeType: s.bridgeType || '',
        streamId: s.streamId || null,
        streamName: s.streamName || '',
        label: s.label || '',
        content: s.content || '',
        conditionMode: s.conditionMode || 'rule',
        leftField: s.leftField || '',
        op: s.op || 'eq',
        rightValue: s.rightValue || '',
        aiCondition: s.aiCondition || '',
        trueGoto: s.trueGoto || 0,
        falseGoto: s.falseGoto || 0,
        maxLoops: s.maxLoops || 100
      }))
    } catch (e) {
      steps.value = []
    }
  })
}

/** 保存：基本信息 + 步骤 JSON（只存各类型需要的字段） */
function handleSave() {
  proxy.$refs['formRef'].validate(valid => {
    if (!valid) return
    if (!steps.value.length) {
      proxy.$modal.msgWarning('请至少添加一个步骤')
      return
    }
    for (let i = 0; i < steps.value.length; i++) {
      const s = steps.value[i]
      const n = i + 1
      if (s.stepType === 'bridge' && !s.bridgeId) {
        proxy.$modal.msgWarning(`步骤 ${n} 还未选择连接器`); return
      }
      if (s.stepType === 'stream' && !s.streamId) {
        proxy.$modal.msgWarning(`步骤 ${n} 还未选择连接流`); return
      }
      if (s.stepType === 'prompt' && !s.content.trim()) {
        proxy.$modal.msgWarning(`步骤 ${n} 的指引内容不能为空`); return
      }
      if (s.stepType === 'condition') {
        if (!s.leftField.trim() && s.conditionMode === 'rule') {
          proxy.$modal.msgWarning(`步骤 ${n} 的条件字段名不能为空`); return
        }
        if (s.op !== 'notempty' && s.conditionMode === 'rule' && s.rightValue === '') {
          proxy.$modal.msgWarning(`步骤 ${n} 的比较值不能为空`); return
        }
        if (s.trueGoto > steps.value.length + 1 || s.falseGoto > steps.value.length + 1) {
          proxy.$modal.msgWarning(`步骤 ${n} 的跳转步骤号超出范围（1~${steps.value.length + 1}）`); return
        }
      }
    }
    const payload = {
      id: skillId.value,
      name: form.value.name,
      describe: form.value.describe,
      // 分类：不选时按「待完善」提交（后端 NormalizeCategory 同样会兜底）
      category: form.value.category || PENDING_CATEGORY,
      steps: JSON.stringify(steps.value.map((s, i) => {
        const base = { order: i + 1, stepType: s.stepType, label: s.label }
        if (s.stepType === 'bridge') {
          return { ...base, bridgeId: s.bridgeId, bridgeName: s.bridgeName, bridgeType: s.bridgeType, label: s.label || s.bridgeName }
        }
        if (s.stepType === 'stream') {
          return { ...base, streamId: s.streamId, streamName: s.streamName, label: s.label || s.streamName }
        }
        if (s.stepType === 'prompt') {
          return { ...base, content: s.content, label: s.label || s.content.slice(0, 20) }
        }
        return {
          ...base,
          conditionMode: s.conditionMode, leftField: s.leftField, op: s.op, rightValue: s.rightValue,
          aiCondition: s.aiCondition, trueGoto: s.trueGoto, falseGoto: s.falseGoto, maxLoops: s.maxLoops,
          label: s.label || '条件判断'
        }
      }))
    }
    saving.value = true
    const req = skillId.value ? updateSkill(payload) : addSkill(payload)
    req.then(res => {
      if (res.code !== 200) {
        proxy.$modal.msgError(res.msg)
        return
      }
      // 技能本体保存成功 → 紧接着把 AI 文档一并刷新到后端。
      // 原先只有点「AI文档」按钮才会同步，保存后库里的 ai_doc 仍是旧的，
      // 内置 AI 用 get_skill_doc 读到的就是过期文档。两条路径共用 syncAiDoc，按钮行为保持不变。
      // 新增时后端 Add 会回传新 id（见 SkillController.Add），否则拿不到 id 无从同步。
      const savedId = skillId.value || Number(res.data || 0)
      // return 出去让外层 finally 等文档同步完再收起 loading，避免同步期间重复点击保存
      return syncAiDoc(savedId, true).then(ok => {
        if (ok) {
          proxy.$modal.msgSuccess('保存成功，AI 文档已同步')
        } else {
          proxy.$modal.msgWarning('保存成功，但 AI 文档未同步（可点「AI文档」按钮重试）')
        }
        handleBack()
      })
    }).finally(() => { saving.value = false })
  })
}

function handleBack() {
  // 按路由末段反查真实路径：菜单挪到任何区块下都能回到技能管理列表
  router.push({ path: menuPath('skills') })
}

/* ==================== AI 技能文档生成 ==================== */
const mdVisible = ref(false)
const mdContent = ref('')

/** 当前编排的文档数据快照（文档正文由 名称/描述/步骤 推导，生成逻辑见 ./skillDoc.js） */
function skillDocSource() {
  return { name: form.value.name, describe: form.value.describe, steps: steps.value }
}

function openMdPreview() {
  if (!steps.value.length) {
    proxy.$modal.msgWarning('请先添加步骤再生成文档')
    return
  }
  mdContent.value = buildSkillMd(skillDocSource())
  syncAiDoc()
  mdVisible.value = true
}

/**
 * 同步 AI 文档到后端（connect_skill.ai_doc），内置 AI 通过 get_skill_doc 工具读取。
 *
 * @param {number|string} [id]  目标技能 id；缺省用本页 skillId（新增时需传入后端回传的新 id）
 * @param {boolean} [silent]    静默模式：只返回结果不打提示（保存流程自己组织提示语）
 * @returns {Promise<boolean>}  是否同步成功
 */
function syncAiDoc(id, silent) {
  const targetId = id || skillId.value
  if (!targetId) {
    if (!silent) {
      proxy.$modal.msg('技能尚未保存，先保存技能，再重新生成文档即可同步到后端供内置 AI 调用')
    }
    return Promise.resolve(false)
  }
  return syncSkillDoc(targetId, skillDocSource()).then(({ ok, msg }) => {
    if (silent) return ok
    if (ok) {
      proxy.$modal.msgSuccess('AI 文档已同步到后端，内置 AI 可直接调用')
    } else {
      proxy.$modal.msgError(msg || 'AI 文档同步失败')
    }
    return ok
  })
}

function copyMd() {
  navigator.clipboard.writeText(mdContent.value).then(() => {
    proxy.$modal.msgSuccess('已复制到剪贴板')
  })
}

function downloadMd() {
  const blob = new Blob([mdContent.value], { type: 'text/markdown;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `${form.value.name || 'skill'}.md`
  a.click()
  URL.revokeObjectURL(url)
}

loadOptions()
loadSkill()
loadCategories()
</script>

<style scoped>
.steps-flow {
  display: flex;
  align-items: stretch;
  flex-wrap: wrap;
  gap: 4px;
  min-height: 160px;
}
.step-node {
  width: 230px;
  border: 1px solid #dcdfe6;
  border-radius: 8px;
  padding: 12px;
  background: #fff;
}
.step-node-stream { border-color: #f3d19e; background: #fffdf5; }
.step-node-prompt { border-color: #b3e19d; background: #fafffa; }
.step-node-condition { border-color: #fab6b6; background: #fffafa; }
.step-head {
  display: flex;
  align-items: center;
  margin-bottom: 10px;
}
.drag-handle {
  display: flex;
  align-items: center;
  color: #c0c4cc;
  cursor: grab;
  margin-right: 4px;
}
.drag-handle:hover { color: var(--el-color-primary); }
.drag-handle:active { cursor: grabbing; }
.step-node.dragging { opacity: 0.45; }
.step-node.drag-over {
  outline: 2px dashed var(--el-color-primary);
  outline-offset: 2px;
}
.step-index {
  width: 20px;
  height: 20px;
  line-height: 20px;
  text-align: center;
  border-radius: 50%;
  background: var(--el-color-primary);
  color: #fff;
  font-size: 12px;
  margin-right: 6px;
}
.step-index-stream { background: var(--el-color-warning); }
.step-index-prompt { background: var(--el-color-success); }
.step-index-condition { background: var(--el-color-danger); }
.step-title {
  flex: 1;
  font-weight: 600;
  font-size: 13px;
}
.cond-row { margin-bottom: 6px; }
.cond-goto { margin-top: 8px; border-top: 1px dashed #ebeef5; padding-top: 8px; }
.cond-goto-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 4px;
}
.cond-goto-label { font-size: 12px; color: #606266; }
.cond-tip { font-size: 11px; color: #c0c4cc; margin-top: 2px; }
.step-arrow {
  display: flex;
  align-items: center;
  color: #c0c4cc;
  font-size: 18px;
  padding: 0 2px;
}
.step-arrow.arrow-over {
  color: var(--el-color-success);
  font-size: 26px;
  padding: 0 8px;
  background: #f0f9eb;
  border-radius: 6px;
}
.step-add-wrap {
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 6px;
}
.step-add {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4px;
  width: 110px;
  min-height: 52px;
  border: 1px dashed #dcdfe6;
  border-radius: 8px;
  color: #909399;
  cursor: pointer;
  font-size: 12px;
}
.step-add:hover { border-color: var(--el-color-primary); color: var(--el-color-primary); }
.step-add-stream:hover { border-color: var(--el-color-warning); color: var(--el-color-warning); }
.step-add-prompt:hover { border-color: var(--el-color-success); color: var(--el-color-success); }
.step-add-condition:hover { border-color: var(--el-color-danger); color: var(--el-color-danger); }

/* 字典里没有业务分类时的提醒（紧跟在分类下拉后面） */
.cfg-cat-warn {
  margin-left: 10px;
  font-size: 12px;
  color: var(--el-color-warning-dark-2);
}
.cfg-cat-warn code {
  padding: 0 3px;
  border-radius: 3px;
  background: var(--el-color-warning-light-8);
  font-size: 12px;
}
</style>
