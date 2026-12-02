<template>
  <div class="app-container">
    <!-- 顶部信息栏 -->
    <el-card shadow="never" style="margin-bottom: 16px">
      <div style="display: flex; align-items: center; gap: 24px">
        <el-button text icon="arrow-left" @click="goBack">返回</el-button>
        <el-divider direction="vertical" />
        <span><strong>Job 名称：</strong>{{ jobName }}</span>
        <span><strong>类型：</strong><el-tag type="warning">{{ jobType }}</el-tag></span>
        <span><strong>描述：</strong>{{ jobDesc || '-' }}</span>
      </div>
    </el-card>

    <!-- 左右布局 -->
    <div class="config-layout">
      <!-- 左侧步骤导航 -->
      <div class="left-steps">
        <div
          v-for="(step, index) in steps"
          :key="index"
          class="step-item"
          :class="{ active: activeStep === index, completed: activeStep > index }"
          @click="activeStep = index"
        >
          <div class="step-icon">
            <el-icon v-if="activeStep > index"><CircleCheck /></el-icon>
            <span v-else>{{ index + 1 }}</span>
          </div>
          <div class="step-info">
            <div class="step-title">{{ step.title }}</div>
            <div class="step-desc">{{ step.desc }}</div>
          </div>
        </div>
      </div>

      <!-- 右侧配置面板 -->
      <div class="right-panel">
        <!-- 第1步：数据源选择 -->
        <div v-show="activeStep === 0">
          <el-card shadow="never">
            <template #header><strong>数据源选择</strong></template>
            <el-form :model="dsForm" label-width="100px">
              <el-form-item label="数据源">
                <el-select v-model="dsForm.dataSourceId" placeholder="请选择数据源" style="width: 300px">
                  <el-option label="本地默认库(SqlSugar)" value="1" />
                  <el-option label="本地默认库(EF Core)" value="2" />
                </el-select>
              </el-form-item>
              <el-form-item label="查询超时(秒)">
                <el-input-number v-model="dsForm.timeout" :min="1" :max="300" />
              </el-form-item>
            </el-form>
            <div style="text-align: right; margin-top: 16px">
              <el-button type="primary" @click="activeStep = 1">下一步</el-button>
            </div>
          </el-card>
        </div>

        <!-- 第2步：入参配置 -->
        <div v-show="activeStep === 1">
          <el-card shadow="never">
            <template #header><strong>入参配置</strong></template>
            <div style="margin-bottom: 12px">
              <el-button size="small" type="primary" @click="addInputParam">添加入参</el-button>
              <span style="margin-left: 12px; color: #999; font-size: 12px">在 SQL 中用 @参数名 引用</span>
            </div>
            <el-table :data="inputParams" border size="small">
              <el-table-column label="参数名" width="180">
                <template #default="{ row }">
                  <el-input v-model="row.name" placeholder="如: startDate" size="small" />
                </template>
              </el-table-column>
              <el-table-column label="参数类型" width="150">
                <template #default="{ row }">
                  <el-select v-model="row.type" size="small">
                    <el-option label="字符串" value="string" />
                    <el-option label="数字" value="number" />
                    <el-option label="日期" value="date" />
                    <el-option label="日期时间" value="datetime" />
                  </el-select>
                </template>
              </el-table-column>
              <el-table-column label="默认值">
                <template #default="{ row }">
                  <el-input v-model="row.defaultValue" placeholder="可选" size="small" />
                </template>
              </el-table-column>
              <el-table-column label="是否必填" width="100" align="center">
                <template #default="{ row }">
                  <el-checkbox v-model="row.required" />
                </template>
              </el-table-column>
              <el-table-column label="操作" width="80" align="center">
                <template #default="{ $index }">
                  <el-button size="small" text type="danger" @click="inputParams.splice($index, 1)">删除</el-button>
                </template>
              </el-table-column>
            </el-table>
            <div style="text-align: right; margin-top: 16px">
              <el-button @click="activeStep = 0">上一步</el-button>
              <el-button type="primary" @click="activeStep = 2">下一步</el-button>
            </div>
          </el-card>
        </div>

        <!-- 第3步：SQL 编写与测试 -->
        <div v-show="activeStep === 2">
          <el-card shadow="never">
            <template #header><strong>SQL 编写与测试</strong></template>
            <el-form :model="sqlForm" label-width="80px">
              <el-form-item label="SQL 类型">
                <el-select v-model="sqlForm.sqlType" style="width: 200px">
                  <el-option label="查询（SELECT）" value="select" />
                  <el-option label="更新（UPDATE）" value="update" />
                  <el-option label="插入（INSERT）" value="insert" />
                  <el-option label="删除（DELETE）" value="delete" />
                  <el-option label="存储过程" value="procedure" />
                </el-select>
              </el-form-item>
              <el-form-item label="SQL 语句">
                <el-input
                  v-model="sqlForm.sql"
                  type="textarea"
                  :rows="10"
                  placeholder="输入 SQL 语句，入参用 @参数名 引用，如：SELECT * FROM Orders WHERE CreateTime >= @startDate"
                />
              </el-form-item>
            </el-form>
            <div style="text-align: right; margin-top: 16px">
              <el-button @click="activeStep = 1">上一步</el-button>
              <el-button type="warning" @click="testSql">测试执行</el-button>
              <el-button type="primary" @click="activeStep = 3">下一步</el-button>
            </div>

            <!-- 测试结果 -->
            <div v-if="testResult.length > 0" style="margin-top: 16px">
              <el-alert :title="'返回 ' + testResult.length + ' 条数据'" type="success" :closable="false" style="margin-bottom: 8px" />
              <el-table :data="testResult.slice(0, 10)" border size="small" max-height="300">
                <el-table-column v-for="col in testColumns" :key="col" :prop="col" :label="col" show-overflow-tooltip />
              </el-table>
              <div v-if="testResult.length > 10" style="text-align: center; color: #999; margin-top: 8px">仅展示前 10 条</div>
            </div>
          </el-card>
        </div>

        <!-- 第4步：出参映射 -->
        <div v-show="activeStep === 3">
          <el-card shadow="never">
            <template #header><strong>出参映射</strong></template>
            <div style="margin-bottom: 12px">
              <el-button size="small" type="primary" @click="addOutputParam">添加映射</el-button>
            </div>
            <el-table :data="outputParams" border size="small">
              <el-table-column label="字段名（SQL返回列）" width="180">
                <template #default="{ row }">
                  <el-input v-model="row.field" placeholder="如: OrderNo" size="small" />
                </template>
              </el-table-column>
              <el-table-column label="映射为" width="180">
                <template #default="{ row }">
                  <el-input v-model="row.mapping" placeholder="如: orderNumber" size="small" />
                </template>
              </el-table-column>
              <el-table-column label="字段类型" width="150">
                <template #default="{ row }">
                  <el-select v-model="row.type" size="small">
                    <el-option label="字符串" value="string" />
                    <el-option label="数字" value="number" />
                    <el-option label="日期" value="date" />
                    <el-option label="布尔" value="boolean" />
                  </el-select>
                </template>
              </el-table-column>
              <el-table-column label="说明">
                <template #default="{ row }">
                  <el-input v-model="row.remark" placeholder="可选" size="small" />
                </template>
              </el-table-column>
              <el-table-column label="操作" width="80" align="center">
                <template #default="{ $index }">
                  <el-button size="small" text type="danger" @click="outputParams.splice($index, 1)">删除</el-button>
                </template>
              </el-table-column>
            </el-table>
            <div style="text-align: right; margin-top: 16px">
              <el-button @click="activeStep = 2">上一步</el-button>
              <el-button type="primary" @click="saveConfig">保存配置</el-button>
            </div>
          </el-card>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup name="JobSqlConfig">
import { ref, reactive, getCurrentInstance } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { menuPath } from '@csharp/utils/menuRoute'
import { CircleCheck } from '@element-plus/icons-vue'

const { proxy } = getCurrentInstance()
const route = useRoute()
const router = useRouter()

// Job 基本信息（从路由参数获取）
const jobId = ref(route.query.id || '')
const jobName = ref(route.query.name || '')
const jobType = ref(route.query.type || 'SQL')
const jobDesc = ref(route.query.describe || '')

// 步骤
const activeStep = ref(0)
const steps = [
  { title: '数据源选择', desc: '选择执行 SQL 的数据库' },
  { title: '入参配置', desc: '配置 SQL 中的参数' },
  { title: 'SQL 编写与测试', desc: '编写并测试 SQL 语句' },
  { title: '出参映射', desc: '配置返回字段映射' }
]

// 数据源表单
const dsForm = reactive({
  dataSourceId: '1',
  timeout: 30
})

// 入参列表
const inputParams = ref([
  { name: '', type: 'string', defaultValue: '', required: false }
])

function addInputParam() {
  inputParams.value.push({ name: '', type: 'string', defaultValue: '', required: false })
}

// SQL 表单
const sqlForm = reactive({
  sqlType: 'select',
  sql: ''
})

// 测试结果
const testResult = ref([])
const testColumns = ref([])

function testSql() {
  if (!sqlForm.sql) {
    proxy.$modal.msgWarning('请先输入 SQL 语句')
    return
  }
  // 模拟测试结果
  testColumns.value = ['Id', 'Name', 'CreateTime', 'Status']
  testResult.value = [
    { Id: 1, Name: '测试数据1', CreateTime: '2026-08-05 10:00:00', Status: '正常' },
    { Id: 2, Name: '测试数据2', CreateTime: '2026-08-05 11:00:00', Status: '正常' }
  ]
  proxy.$modal.msgSuccess('测试执行成功')
}

// 出参映射列表
const outputParams = ref([
  { field: '', mapping: '', type: 'string', remark: '' }
])

function addOutputParam() {
  outputParams.value.push({ field: '', mapping: '', type: 'string', remark: '' })
}

// 保存配置
function saveConfig() {
  // TODO: 对接后端保存接口
  proxy.$modal.msgSuccess('配置保存成功（模拟）')
  goBack()
}

// 返回
function goBack() {
  // 按路由末段反查真实路径：菜单挪到任何区块下都能回到集成任务列表
  router.push({ path: menuPath('jobs') })
}
</script>

<style scoped>
.config-layout {
  display: flex;
  gap: 20px;
  min-height: 500px;
}
.left-steps {
  width: 220px;
  flex-shrink: 0;
}
.step-item {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 16px;
  border-radius: 8px;
  cursor: pointer;
  margin-bottom: 8px;
  border: 1px solid #ebeef5;
  transition: all 0.3s;
}
.step-item:hover {
  border-color: #409eff;
}
.step-item.active {
  border-color: #409eff;
  background: #ecf5ff;
}
.step-item.completed {
  border-color: #67c23a;
}
.step-icon {
  width: 32px;
  height: 32px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  border: 2px solid #c0c4cc;
  font-size: 14px;
  font-weight: bold;
  flex-shrink: 0;
}
.step-item.active .step-icon {
  border-color: #409eff;
  background: #409eff;
  color: #fff;
}
.step-item.completed .step-icon {
  border-color: #67c23a;
  background: #67c23a;
  color: #fff;
}
.step-title {
  font-weight: 600;
  font-size: 14px;
}
.step-desc {
  font-size: 12px;
  color: #999;
  margin-top: 2px;
}
.right-panel {
  flex: 1;
  overflow: auto;
}
</style>
