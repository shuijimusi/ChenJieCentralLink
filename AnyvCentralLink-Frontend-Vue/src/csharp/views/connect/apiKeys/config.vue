<template>
  <!--
    新建 / 编辑 API 密钥弹窗。

    字段顺序与产品给的参考图一致：名称 → 分组 → 自定义密钥 → IP限制 → 额度限制 → 速率限制 → 密钥有效期。

    ⚠️ 「自定义密钥」是本次需求点名的能力：可自己输入、不可创建重复。
       - 开关打开才允许输入；输入框带「随机生成」方便不想手打的用户
       - 重复校验两层：这里先本地比对一次（快、即时反馈），后端 key_hash 唯一索引兜底
       - 编辑态不允许改密钥本体（改密钥要重新签发，走列表里的「重置密钥」）
  -->
  <el-dialog
    :title="title"
    v-model="visible"
    width="640px"
    append-to-body
    :close-on-click-modal="false"
    @closed="handleClosed"
  >
    <el-form ref="formRef" :model="form" :rules="rules" label-width="110px" class="ak-form">
      <!-- ───── 名称 ───── -->
      <el-form-item label="名称" prop="name">
        <el-input v-model="form.name" placeholder="例如：财务系统对接" maxlength="200" show-word-limit
          :class="{ 'is-dup': nameExists }" />
        <div v-if="nameExists" class="ak-tip ak-tip-error">该名称已存在，请换一个（同名密钥在列表里无法区分）</div>
      </el-form-item>

      <!-- ───── 分组 ───── -->
      <el-form-item label="分组" prop="groupName">
        <el-select v-model="form.groupName" placeholder="不选则归入「默认」" clearable style="width: 100%">
          <el-option v-for="g in groupOptions" :key="g.value" :label="g.label" :value="g.value" />
        </el-select>
        <div class="ak-tip">
          分组用于按业务线归类密钥。取值 = 字典管理中<strong>「API密钥分组」大类</strong>
          （字典类型 <code>ai_api_key_group</code>）下的子项。
        </div>
      </el-form-item>

      <!-- ───── 自定义密钥（需求点名） ───── -->
      <el-form-item label="自定义密钥" prop="isCustomKey">
        <div class="ak-switch-row">
          <el-switch
            v-model="form.isCustomKey"
            :active-value="1"
            :inactive-value="0"
            :disabled="isEdit"
            @change="handleCustomKeyToggle"
          />
          <span class="ak-switch-text">
            {{ form.isCustomKey === 1 ? '使用自定义密钥' : '由系统随机生成（sk-wv- 开头）' }}
          </span>
        </div>

        <template v-if="form.isCustomKey === 1">
          <!-- 编辑态：密钥本体不可改，只展示脱敏串 -->
          <el-input v-if="isEdit" :model-value="originKeyMasked" disabled class="ak-key-input">
            <template #prefix><el-icon><Key /></el-icon></template>
          </el-input>
          <div v-else class="ak-key-row">
            <el-input
              v-model.trim="form.customKey"
              class="ak-key-input"
              placeholder="请输入自定义密钥（至少 16 位）"
              maxlength="128"
              show-word-limit
              clearable
              @input="handleCustomKeyInput"
            >
              <template #prefix><el-icon><Key /></el-icon></template>
            </el-input>
            <el-button icon="refresh" @click="fillRandomKey">随机生成</el-button>
          </div>

          <div v-if="!isEdit" class="ak-tip">
            支持字母、数字及 <code>-</code> <code>_</code> <code>.</code>，<strong>至少 16 位</strong>。
            密钥需在每次请求的 <code>Authorization: Bearer &lt;密钥&gt;</code> 或
            <code>X-Api-Key</code> 请求头中携带。
          </div>
          <!-- 重复提示：本地命中已有密钥时即时标红，不用等提交 -->
          <div v-if="!isEdit && customKeyExists" class="ak-tip ak-tip-error">
            <el-icon><WarningFilled /></el-icon>
            该密钥已存在，请勿重复创建
          </div>
          <div v-else-if="isEdit" class="ak-tip">
            密钥本体不支持编辑。如需更换，请在列表中对这条密钥点「重置密钥」。
          </div>
        </template>
      </el-form-item>

      <!-- ───── IP 限制（需求点名） ───── -->
      <el-form-item label="IP限制" prop="isIpLimit">
        <div class="ak-switch-row">
          <el-switch v-model="form.isIpLimit" :active-value="1" :inactive-value="0" @change="handleIpToggle" />
          <span class="ak-switch-text">
            {{ form.isIpLimit === 1 ? '仅白名单 IP 可调用' : '不限制来源 IP（任意 IP 均可调用）' }}
          </span>
        </div>

        <template v-if="form.isIpLimit === 1">
          <el-input
            v-model="form.ipWhitelist"
            type="textarea"
            :rows="3"
            placeholder="每行一个 IP，或用逗号分隔。例如：&#10;192.168.1.100&#10;10.0.0.0/24 网段请逐个写，或写 192.168.1.*"
          />
          <div class="ak-tip">
            支持精确 IP（<code>192.168.1.100</code>）与末段通配（<code>192.168.1.*</code>）；
            填 <code>*</code> 表示放行全部。多个用换行或逗号分隔。
          </div>
        </template>
      </el-form-item>

      <!-- ───── 额度限制 ───── -->
      <el-form-item label="额度限制" prop="quotaLimit">
        <el-input-number
          v-model="form.quotaLimit"
          :min="0"
          :max="999999999"
          :precision="2"
          :step="10"
          controls-position="right"
          class="ak-num"
        />
        <span class="ak-unit">元</span>
        <div class="ak-tip">
          该密钥可消耗的累计成本上限，<strong>填 0 表示不限制</strong>。
          消耗量按平台调上游模型的实际成本累计。
          <template v-if="isEdit && form.quotaUsed > 0">
            <br />当前已消耗 <strong>{{ formatAmount(form.quotaUsed) }}</strong> 元。
          </template>
        </div>
      </el-form-item>

      <!-- ───── 速率限制 ───── -->
      <el-form-item label="速率限制" prop="rateLimitQpm">
        <el-input-number
          v-model="form.rateLimitQpm"
          :min="0"
          :max="100000"
          :step="10"
          controls-position="right"
          class="ak-num"
        />
        <span class="ak-unit">次 / 分钟</span>
        <div class="ak-tip">填 0 表示不限制。超出后该分钟内后续请求会被拒绝（HTTP 429）。</div>
      </el-form-item>

      <!-- ───── 密钥有效期（需求点名） ───── -->
      <el-form-item label="密钥有效期" prop="isExpireLimit">
        <div class="ak-switch-row">
          <el-switch
            v-model="form.isExpireLimit"
            :active-value="1"
            :inactive-value="0"
            @change="handleExpireToggle"
          />
          <span class="ak-switch-text">
            {{ form.isExpireLimit === 1 ? '限期有效' : '永久有效' }}
          </span>
        </div>

        <template v-if="form.isExpireLimit === 1">
          <el-date-picker
            v-model="form.expireTime"
            type="datetime"
            placeholder="选择到期时间"
            value-format="YYYY-MM-DD HH:mm:ss"
            :disabled-date="disabledExpireDate"
            style="width: 100%"
          />
          <!-- 快捷选择：常见有效期，省得手点日历 -->
          <div class="ak-quick">
            <span class="ak-quick-label">快捷：</span>
            <el-button v-for="q in quickExpires" :key="q.days" link type="primary" @click="applyQuickExpire(q)">
              {{ q.label }}
            </el-button>
          </div>
          <div class="ak-tip">
            到期后该密钥立即失效，调用会返回 <code>401 密钥已过期</code>。
          </div>
        </template>
      </el-form-item>

      <!-- ───── 备注 ───── -->
      <el-form-item label="备注" prop="remark">
        <el-input v-model="form.remark" type="textarea" :rows="2" placeholder="选填。用途说明、对接方联系人等" maxlength="500" show-word-limit />
      </el-form-item>
    </el-form>

    <template #footer>
      <el-button text @click="visible = false">{{ $t('btn.cancel') }}</el-button>
      <el-button type="primary" :loading="submitting" @click="submitForm">
        {{ isEdit ? '保存' : '确定' }}
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup name="ApiKeyConfig">
import { Key, WarningFilled } from '@element-plus/icons-vue'
import { addApiKey, editApiKey } from '@csharp/api/ai/apiKey'

const { proxy } = getCurrentInstance()
const emit = defineEmits(['success'])

const visible = ref(false)
const submitting = ref(false)
const title = ref('新建密钥')

/** 编辑态：非空表示在改这条密钥的配置（改不了密钥本体） */
const editId = ref(null)
const isEdit = computed(() => editId.value != null)

/** 编辑回填用的脱敏串，只读展示 */
const originKeyMasked = ref('')

/** 已有密钥的明文集合 —— 仅用于「自定义密钥」的本地查重（编辑态不校验明文） */
const existingKeys = ref([])
/** 用户当前输入的密钥是否已经存在 */
const customKeyExists = ref(false)

/**
 * 当前输入的名称是否与其他密钥重名。
 * 两条同名密钥在列表里无法区分（明文只显示一次、界面只有脱敏串），所以名称也要求唯一。
 * 后端 Add/Edit 同样有校验，这里只是即时反馈。编辑态排除自己。
 */
const nameExists = computed(() => {
  const n = (form.value.name || '').trim()
  if (!n) return false
  return existingKeys.value.some(
    (k) => k.id !== editId.value && (k.name || '').trim() === n
  )
})

/** 分组下拉：字典 ai_api_key_group 的子项 */
const groupOptions = ref([])

const defaultForm = () => ({
  id: 0,
  name: '',
  groupName: '',
  // 自定义密钥：0 = 系统生成
  isCustomKey: 0,
  customKey: '',
  isIpLimit: 0,
  ipWhitelist: '',
  quotaLimit: 0,
  quotaUsed: 0,
  rateLimitQpm: 0,
  isExpireLimit: 0,
  expireTime: null,
  status: 1,
  remark: ''
})

const form = ref(defaultForm())

/** 密钥字符规则 —— 与后端 AiApiKeyService.Validate 保持一致 */
const KEY_PATTERN = /^[A-Za-z0-9._-]+$/
const KEY_MIN_LEN = 16

const rules = {
  name: [
    { required: true, message: '名称不能为空', trigger: 'blur' },
    { max: 200, message: '名称最长 200 个字符', trigger: 'blur' }
  ],
  customKey: [
    {
      // 只有「开启自定义密钥 + 新增」才必填。编辑态密钥不可改，不校验。
      validator: (rule, value, callback) => {
        if (isEdit.value || form.value.isCustomKey !== 1) return callback()
        const v = (value || '').trim()
        if (!v) return callback(new Error('请输入自定义密钥'))
        if (v.length < KEY_MIN_LEN) return callback(new Error(`自定义密钥至少 ${KEY_MIN_LEN} 位`))
        if (!KEY_PATTERN.test(v)) return callback(new Error('自定义密钥只能包含字母、数字及 - _ . '))
        if (existingKeys.value.some((k) => k.keyMasked && maskPlain(v) === k.keyMasked)) {
          return callback(new Error('该密钥已存在，请勿重复创建'))
        }
        callback()
      },
      trigger: 'blur'
    }
  ],
  ipWhitelist: [
    {
      validator: (rule, value, callback) => {
        if (form.value.isIpLimit !== 1) return callback()
        if (!String(value || '').trim()) return callback(new Error('开启 IP 限制后，请至少填写一个 IP'))
        callback()
      },
      trigger: 'blur'
    }
  ],
  quotaLimit: [
    {
      validator: (rule, value, callback) => {
        if (value == null || Number(value) < 0) return callback(new Error('额度不能为负数'))
        callback()
      },
      trigger: 'blur'
    }
  ],
  rateLimitQpm: [
    {
      validator: (rule, value, callback) => {
        if (value == null || Number(value) < 0) return callback(new Error('速率不能为负数'))
        callback()
      },
      trigger: 'blur'
    }
  ],
  expireTime: [
    {
      validator: (rule, value, callback) => {
        if (form.value.isExpireLimit !== 1) return callback()
        if (!value) return callback(new Error('请选择到期时间'))
        if (new Date(value).getTime() <= Date.now()) {
          return callback(new Error('到期时间必须晚于当前时间'))
        }
        callback()
      },
      trigger: 'change'
    }
  ]
}

// ───────────── 有效期快捷选项 ─────────────
const quickExpires = [
  { label: '7 天', days: 7 },
  { label: '30 天', days: 30 },
  { label: '90 天', days: 90 },
  { label: '1 年', days: 365 }
]

function applyQuickExpire(q) {
  const d = new Date()
  d.setDate(d.getDate() + q.days)
  form.value.expireTime = formatDateTime(d)
}

/** 到期日不允许选过去 —— 与后端「有效期必须晚于当前时间」的校验对齐 */
function disabledExpireDate(date) {
  return date.getTime() < Date.now() - 24 * 60 * 60 * 1000
}

function formatDateTime(d) {
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
}

// ───────────── 自定义密钥 ─────────────

/** 生成一个强随机密钥（与后端 GenerateKey 的字符集对齐，去掉易混字符） */
function randomKey(len = 40) {
  const charset = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789'
  const bytes = new Uint8Array(len)
  crypto.getRandomValues(bytes)
  let out = 'sk-wv-'
  for (let i = 0; i < len; i++) out += charset[bytes[i] % charset.length]
  return out
}

/**
 * 本地脱敏：与后端 Mask() 规则一致（前 11 位 + **** + 后 4 位）。
 * 用来在不传明文给后端的前提下，跟列表里的 keyMasked 做比对查重。
 */
function maskPlain(plain) {
  const s = String(plain || '')
  if (s.length <= 15) return s
  return `${s.slice(0, 11)}****${s.slice(-4)}`
}

function fillRandomKey() {
  form.value.customKey = randomKey()
  checkCustomKeyExists()
}

function handleCustomKeyInput() {
  checkCustomKeyExists()
}

function checkCustomKeyExists() {
  const v = (form.value.customKey || '').trim()
  if (!v) {
    customKeyExists.value = false
    return
  }
  const masked = maskPlain(v)
  customKeyExists.value = existingKeys.value.some((k) => k.keyMasked && k.keyMasked === masked)
}

function handleCustomKeyToggle(val) {
  if (val !== 1) {
    form.value.customKey = ''
    customKeyExists.value = false
  }
}

// ───────────── 联动 ─────────────

function handleIpToggle(val) {
  if (val !== 1) form.value.ipWhitelist = ''
}

function handleExpireToggle(val) {
  if (val !== 1) form.value.expireTime = null
}

function formatAmount(v) {
  const n = Number(v || 0)
  return n.toFixed(2)
}

// ───────────── 打开 / 关闭 ─────────────

/**
 * 打开弹窗。
 * @param {object|null} row        传行对象 = 编辑；不传 = 新增
 * @param {string[]}    keys       已有密钥的脱敏串数组（用于本地查重）
 * @param {Array}       groups     分组下拉选项
 */
function open(row = null, keys = [], groups = []) {
  existingKeys.value = Array.isArray(keys) ? keys : []
  groupOptions.value = Array.isArray(groups) ? groups : []
  customKeyExists.value = false

  if (row && row.id) {
    editId.value = row.id
    title.value = '编辑密钥'
    originKeyMasked.value = row.keyMasked || ''
    form.value = {
      ...defaultForm(),
      id: row.id,
      name: row.name || '',
      groupName: row.groupName || '',
      // 编辑态密钥不可改：沿用原有「是否自定义」标记，但不给输入框
      isCustomKey: row.isCustomKey === 1 ? 1 : 0,
      customKey: '',
      isIpLimit: row.isIpLimit === 1 ? 1 : 0,
      ipWhitelist: row.ipWhitelist || '',
      quotaLimit: Number(row.quotaLimit || 0),
      quotaUsed: Number(row.quotaUsed || 0),
      rateLimitQpm: Number(row.rateLimitQpm || 0),
      isExpireLimit: row.isExpireLimit === 1 ? 1 : 0,
      expireTime: row.expireTime || null,
      status: row.status === 0 ? 0 : 1,
      remark: row.remark || ''
    }
  } else {
    editId.value = null
    title.value = '新建密钥'
    originKeyMasked.value = ''
    form.value = defaultForm()
  }

  visible.value = true
  nextTick(() => proxy.resetForm('formRef'))
}

function handleClosed() {
  submitting.value = false
  form.value = defaultForm()
  editId.value = null
  originKeyMasked.value = ''
  customKeyExists.value = false
}

function submitForm() {
  proxy.$refs['formRef'].validate((valid) => {
    if (!valid) return
    if (customKeyExists.value) {
      proxy.$modal.msgError('该密钥已存在，请勿重复创建')
      return
    }
    if (nameExists.value) {
      proxy.$modal.msgError('该名称已存在，请换一个')
      return
    }

    const payload = {
      name: (form.value.name || '').trim(),
      groupName: form.value.groupName || '',
      isCustomKey: form.value.isCustomKey === 1 ? 1 : 0,
      customKey: form.value.isCustomKey === 1 ? (form.value.customKey || '').trim() : '',
      isIpLimit: form.value.isIpLimit === 1 ? 1 : 0,
      ipWhitelist: form.value.isIpLimit === 1 ? (form.value.ipWhitelist || '').trim() : '',
      quotaLimit: Number(form.value.quotaLimit || 0),
      // 速率限制：填了 >0 就算开启（开关语义由数值承载）
      isRateLimit: Number(form.value.rateLimitQpm || 0) > 0 ? 1 : 0,
      rateLimitQpm: Number(form.value.rateLimitQpm || 0),
      isExpireLimit: form.value.isExpireLimit === 1 ? 1 : 0,
      expireTime: form.value.isExpireLimit === 1 ? form.value.expireTime : null,
      status: form.value.status === 0 ? 0 : 1,
      remark: form.value.remark || ''
    }

    const req = isEdit.value
      ? editApiKey({ ...payload, id: editId.value })
      : addApiKey(payload)

    submitting.value = true
    req.then((res) => {
      if (res.code === 200) {
        proxy.$modal.msgSuccess(isEdit.value ? '保存成功' : '创建成功')
        visible.value = false
        // 新增时把一次性明文交给列表页去弹「复制密钥」提示
        emit('success', { plainKey: (res.data && res.data.plainKey) || '', name: payload.name })
      } else {
        proxy.$modal.msgError(res.msg)
      }
    }).finally(() => {
      submitting.value = false
    })
  })
}

defineExpose({ open })
</script>

<style lang="scss" scoped>
.ak-form {
  :deep(.el-form-item) {
    margin-bottom: 20px;
  }
}

/* 开关行：开关 + 右侧说明文字 */
.ak-switch-row {
  display: flex;
  align-items: center;
  gap: 10px;
  min-height: 32px;
}

.ak-switch-text {
  font-size: 13px;
  color: var(--el-text-color-regular);
}

/* 密钥输入框：撑满一行 */
.ak-key-row {
  display: flex;
  gap: 8px;
  width: 100%;

  .ak-key-input {
    flex: 1 1 auto;
    min-width: 0;
  }
}

.ak-key-input {
  width: 100%;
}

.ak-num {
  width: 190px;
}

.ak-unit {
  margin-left: 8px;
  font-size: 13px;
  color: var(--el-text-color-regular);
}

/* 字段说明文字 */
.ak-tip {
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--el-text-color-secondary);
}

.ak-tip code {
  padding: 0 3px;
  border-radius: 3px;
  background: var(--el-fill-color-light);
  font-size: 12px;
}

/* 重复密钥的报错提示 */
.ak-tip-error {
  display: flex;
  align-items: center;
  gap: 4px;
  margin-top: 6px;
  padding: 5px 9px;
  border-radius: 6px;
  background: var(--el-color-danger-light-9);
  border: 1px solid var(--el-color-danger-light-5);
  color: var(--el-color-danger);
}

/* 有效期快捷按钮行 */
.ak-quick {
  display: flex;
  align-items: center;
  gap: 2px;
  margin-top: 4px;
}

.ak-quick-label {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

/* 重名时给输入框描红，与下方提示呼应 */
.is-dup :deep(.el-input__wrapper) {
  box-shadow: 0 0 0 1px var(--el-color-danger) inset;
}
</style>
