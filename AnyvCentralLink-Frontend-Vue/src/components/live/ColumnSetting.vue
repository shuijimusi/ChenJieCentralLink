<template>
  <a-popover
    v-model:open="open"
    trigger="click"
    placement="bottomRight"
    :overlay-style="{ zIndex: 2100 }"
  >
    <template #content>
      <div class="lp-colPanel">
        <div class="lp-colPanelHead">
          <span class="lp-colPanelTitle">列设置</span>
          <button type="button" class="lp-colReset" @click="reset">重置</button>
        </div>
        <label v-for="item in items" :key="item.key" class="lp-colItem">
          <a-checkbox
            :checked="item.visible"
            :disabled="item.fixed"
            @change="(e: any) => onChange(item.key, e.target.checked)"
          />
          <span class="lp-colName">{{ item.label }}</span>
        </label>
      </div>
    </template>
    <button type="button" class="lp-iconBtn lp-colTrigger">
      <SettingOutlined />
      列设置
    </button>
  </a-popover>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import { SettingOutlined } from '@ant-design/icons-vue';

/** 列设置下拉（对齐线上：齿轮 + 标题 + 复选框列表 + 右上「重置」）。 */
export interface ColumnSettingOption {
  /** 列唯一键，需与表格列的 key 对应 */
  key: string;
  label: string;
  /** 固定列：始终显示且不可取消 */
  fixed?: boolean;
}

const props = defineProps<{
  options: ColumnSettingOption[];
  /** key → 是否显示；缺省视为显示 */
  modelValue: Record<string, boolean>;
}>();
const emit = defineEmits<{ 'update:modelValue': [Record<string, boolean>] }>();

const open = ref(false);

const items = computed(() =>
  props.options.map((item) => ({
    ...item,
    visible: item.fixed ? true : props.modelValue[item.key] !== false,
  })),
);

const onChange = (key: string, checked: boolean) => {
  emit('update:modelValue', { ...props.modelValue, [key]: checked });
};

/** 重置：恢复默认（全部显示） */
const reset = () => {
  const next: Record<string, boolean> = {};
  props.options.forEach((item) => {
    next[item.key] = true;
  });
  emit('update:modelValue', next);
};
</script>
