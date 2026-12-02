<template>
  <el-dialog v-model="visible" title="连接流执行报告" width="1120px" top="4vh" append-to-body>
    <stream-run-trace :log-id="logId" />
    <template #footer>
      <el-button @click="visible = false">关 闭</el-button>
    </template>
  </el-dialog>
</template>

<script setup name="StreamRunTraceDialog">
  import StreamRunTrace from './StreamRunTrace.vue'

  const props = defineProps({
    modelValue: { type: Boolean, default: false },
    logId: { type: String, default: '' }
  })
  const emit = defineEmits(['update:modelValue'])

  const visible = computed({
    get: () => props.modelValue,
    set: (val) => emit('update:modelValue', val)
  })
</script>
