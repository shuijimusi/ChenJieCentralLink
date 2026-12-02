<template>
  <div class="input-param-list-editor">
    <div class="ip-toolbar">
      <el-button type="primary" text :icon="Plus" @click="handleAdd">新增入参</el-button>
      <span class="ip-tip">
        每个入参独立描述属性；"可空"=不填时传 null，"不可空"=不填时使用默认值 exampleValue；
        类型选 array/object 时默认值填 JSON 文本（如 ["a","b"]）
      </span>
    </div>

    <div v-if="list.length > 0" class="param-bar-list">
      <div v-for="(row, idx) in list" :key="idx" class="param-bar">
        <span class="param-index">{{ idx + 1 }}</span>
        <el-input v-model="row.name" placeholder="如 userId" class="bar-field bar-name" />
        <el-select v-model="row.type" placeholder="类型" class="bar-field bar-type">
          <el-option label="string" value="string" />
          <el-option label="number" value="number" />
          <el-option label="boolean" value="boolean" />
          <el-option label="array" value="array" />
          <el-option label="object" value="object" />
        </el-select>
        <el-input
          v-model="row.exampleValue"
          :placeholder="isJsonType(row.type) ? 'JSON，如 [&quot;a&quot;]' : '默认值'"
          class="bar-field bar-value"
        />
        <el-checkbox v-model="row.nullable" class="bar-field bar-nullable" label="可空" border />
        <el-input v-model="row.description" placeholder="如 用户id" class="bar-field bar-desc" />
        <el-button size="small" type="danger" link :icon="Delete" @click="handleDelete(row)" class="bar-delete" />
      </div>
    </div>

    <el-empty v-else description="暂无入参，点击「新增入参」添加" :image-size="60" />
  </div>
</template>

<script setup>
import { Plus, Delete } from '@element-plus/icons-vue'

const props = defineProps({
  modelValue: {
    type: Array,
    default: () => []
  }
})

const emit = defineEmits(['update:modelValue'])

// 当前列表（直接操作 modelValue 的响应式数组副本）
const list = computed({
  get: () => props.modelValue,
  set: (val) => emit('update:modelValue', val)
})

function handleAdd() {
  list.value = list.value.concat([createParam()])
}

function handleDelete(row) {
  const idx = list.value.indexOf(row)
  if (idx > -1) {
    const next = list.value.slice()
    next.splice(idx, 1)
    list.value = next
  }
}

function createParam() {
  return {
    name: '',
    type: 'string',
    exampleValue: '',
    nullable: false,
    description: ''
  }
}

// array/object 类型的默认值必须填 JSON 文本，后端会解析成真实 JSON 结构再放进请求体
function isJsonType(type) {
  const t = String(type || '').toLowerCase()
  return t === 'array' || t === 'object'
}
</script>

<style scoped lang="scss">
.input-param-list-editor {
  border: none;
  border-radius: 0;
  padding: 0;
  background: transparent;

  .ip-toolbar {
    display: flex;
    align-items: center;
    gap: 12px;
    margin-bottom: 12px;
    flex-wrap: wrap;

    .ip-tip {
      color: #909399;
      font-size: 12px;
    }
  }

  .param-bar-list {
    display: flex;
    flex-direction: column;
    gap: 8px;
  }

  .param-bar {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 8px 12px;
    background: #fafafa;
    border: 1px solid #ebeef5;
    border-radius: 4px;
    transition: border-color 0.2s, box-shadow 0.2s;

    &:hover {
      border-color: #c0c4cc;
      box-shadow: 0 1px 4px rgba(0, 0, 0, 0.06);
    }

    .param-index {
      flex-shrink: 0;
      width: 24px;
      height: 24px;
      border-radius: 50%;
      background: #ecf5ff;
      color: #409eff;
      font-size: 12px;
      font-weight: 600;
      display: flex;
      align-items: center;
      justify-content: center;
    }

    .bar-field {
      // 让输入框紧凑
      :deep(.el-input__wrapper) {
        padding: 0 8px;
      }
      :deep(.el-input__inner) {
        height: 30px;
        line-height: 30px;
      }
    }

    .bar-name {
      width: 140px;
      flex-shrink: 0;
    }

    .bar-type {
      width: 110px;
      flex-shrink: 0;
    }

    .bar-value {
      width: 160px;
      flex-shrink: 0;
    }

    .bar-nullable {
      width: 70px;
      flex-shrink: 0;
      :deep(.el-checkbox__label) {
        padding-left: 4px;
      }
    }

    .bar-desc {
      flex: 1;
      min-width: 120px;
    }

    .bar-delete {
      flex-shrink: 0;
      margin-left: 4px;
    }
  }
}
</style>
