<template>
  <div class="step-skeleton">
    <el-skeleton animated>
      <template #template>
        <!-- 顶部提示条 -->
        <el-skeleton-item variant="rect" class="sk-alert" />

        <!-- 表单行（步骤1/2 有，步骤3 无） -->
        <div v-for="i in cfg.formRows" :key="'f' + i" class="sk-form-row">
          <el-skeleton-item variant="text" class="sk-label" />
          <el-skeleton-item variant="rect" class="sk-input" />
        </div>

        <!-- 分区标题 -->
        <div v-if="cfg.sectionTitle" class="sk-section">
          <el-skeleton-item variant="text" class="sk-title" />
        </div>

        <!-- 表格行占位（模拟参数表格 / 映射表格） -->
        <div v-for="i in cfg.tableRows" :key="'t' + i" class="sk-table-row">
          <el-skeleton-item variant="text" style="width: 16%" />
          <el-skeleton-item variant="text" style="width: 10%" />
          <el-skeleton-item variant="text" style="width: 34%" />
          <el-skeleton-item variant="text" style="width: 18%" />
          <el-skeleton-item variant="text" style="width: 12%" />
        </div>

        <!-- 底部按钮（步骤2 有发送测试按钮） -->
        <div v-if="cfg.actionBtn" class="sk-action">
          <el-skeleton-item variant="button" style="width: 120px; height: 36px" />
        </div>
      </template>
    </el-skeleton>
  </div>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({
  // step0：入站接口（表单+表格） | step1：出站请求（表单+表格+按钮） | step2：响应映射（表格）
  variant: { type: String, default: 'step0' }
})

const cfg = computed(() => {
  const map = {
    step0: { formRows: 3, sectionTitle: true, tableRows: 4, actionBtn: false },
    step1: { formRows: 3, sectionTitle: true, tableRows: 5, actionBtn: true },
    step2: { formRows: 0, sectionTitle: false, tableRows: 6, actionBtn: false }
  }
  return map[props.variant] || map.step0
})
</script>

<style scoped>
.step-skeleton {
  padding: 4px 2px;
}

.sk-alert {
  width: 100%;
  height: 34px;
  margin-bottom: 20px;
  border-radius: 4px;
}

.sk-form-row {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 20px;
}

.sk-label {
  width: 90px;
  height: 14px;
  flex-shrink: 0;
}

.sk-input {
  width: 320px;
  height: 30px;
  border-radius: 4px;
}

.sk-section {
  margin: 8px 0 16px;
}

.sk-title {
  width: 180px;
  height: 18px;
}

.sk-table-row {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 14px 12px;
  border: 1px solid #ebeef5;
  border-bottom: none;
}

.sk-table-row:first-child {
  border-radius: 4px 4px 0 0;
}

.sk-table-row:last-child {
  border-bottom: 1px solid #ebeef5;
  border-radius: 0 0 4px 4px;
}

.sk-action {
  margin-top: 20px;
}
</style>
