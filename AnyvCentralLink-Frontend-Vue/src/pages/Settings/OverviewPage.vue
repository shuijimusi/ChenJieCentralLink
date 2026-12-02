<template>
  <PageShell title="系统概览">
    <template #actions>
      <a-button :loading="loading" @click="load">⟳ 刷新</a-button>
    </template>

    <div class="lp-overview">
      <div class="lp-lead">了解您的组织、AI 应用平台运行状况，体验组织管理入口</div>

      <div class="lp-statGrid">
        <div class="lp-statCard">
          <span class="lp-statIcon blue"><TeamOutlined /></span>
          <div class="lp-statLabel">成员</div>
          <div class="lp-statValue">{{ stats.users }}</div>
          <div class="lp-statDetail">工作用户 {{ stats.workUsers }}/{{ stats.seats }}</div>
        </div>
        <div class="lp-statCard">
          <span class="lp-statIcon purple"><LockOutlined /></span>
          <div class="lp-statLabel">角色</div>
          <div class="lp-statValue">{{ stats.roles }}</div>
          <div class="lp-statDetail">{{ stats.roles > 0 ? '已配置角色' : '暂无配置角色' }}</div>
        </div>
        <div class="lp-statCard">
          <span class="lp-statIcon green"><BookOutlined /></span>
          <div class="lp-statLabel">知识库</div>
          <div class="lp-statValue">{{ stats.knowledgeBases }}</div>
          <div class="lp-statDetail">全部就绪</div>
        </div>
        <div class="lp-statCard">
          <span class="lp-statIcon green"><ApiOutlined /></span>
          <div class="lp-statLabel">AI模型</div>
          <div class="lp-statValue">{{ stats.aiModels }}</div>
          <div class="lp-statDetail">全部健康</div>
        </div>
      </div>

      <div class="lp-mainGrid">
        <div class="lp-panel">
          <div class="lp-panelHeader">
            <span class="lp-panelTitle"><AuditOutlined /> 待办事项</span>
            <span class="lp-countPill">0</span>
          </div>
          <div class="lp-panelBody">
            <div class="lp-todoList"><EmptyBlock text="暂无待处理事项" /></div>
          </div>
        </div>

        <div class="lp-panel">
          <div class="lp-panelHeader"><span class="lp-panelTitle">快捷操作</span></div>
          <div class="lp-panelBody">
            <div class="lp-quickGrid">
              <a-button
                v-for="(action, index) in quickActions"
                :key="action.label"
                class="lp-quickButton"
                @click="router.push(action.path)"
              >
                <template #icon>
                  <span class="lp-quickIcon">
                    <PlusOutlined v-if="index === 2" />
                    <component :is="action.icon" v-else />
                  </span>
                </template>
                {{ action.label }}
              </a-button>
            </div>
          </div>
        </div>
      </div>

      <div class="lp-panel lp-recentPanel">
        <div class="lp-panelHeader">
          <span class="lp-panelTitle">最近审计</span>
          <div class="lp-panelHeaderExtra">
            <span class="lp-link" @click="router.push('/settings/logs/audit')">查看全部</span>
          </div>
        </div>
        <a-table
          class="lp-plainTable"
          row-key="id"
          size="middle"
          :pagination="false"
          :data-source="stats.recentAudits || []"
          :columns="auditColumns"
        />
      </div>
    </div>
  </PageShell>
</template>

<script setup lang="ts">
import { h, onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import { message } from 'ant-design-vue';
import {
  ApiOutlined,
  AuditOutlined,
  BookOutlined,
  DeleteOutlined,
  LockOutlined,
  PlusOutlined,
  SafetyOutlined,
  TeamOutlined,
  UserAddOutlined,
} from '@ant-design/icons-vue';
import PageShell from '../../components/live/PageShell.vue';
import EmptyBlock from '../../components/live/EmptyBlock.vue';
import { overviewApi, type OverviewStats } from '../../api';
import type { CrudColumn } from '../../components/live/types';

const router = useRouter();
const loading = ref(false);
const stats = reactive<OverviewStats>({
  users: 0,
  activeUsers: 0,
  pendingUsers: 0,
  roles: 0,
  tables: 0,
  connections: 0,
  published: 0,
  pendingPublish: 0,
  mcpOnline: 0,
  knowledgeBases: 0,
  aiModels: 0,
  workUsers: 0,
  seats: 0,
  recentAudits: [],
});

const load = () => {
  loading.value = true;
  overviewApi
    .stats()
    .then((data) => Object.assign(stats, data))
    .catch((error) => message.error(`概览加载失败：${(error as Error).message}`))
    .finally(() => (loading.value = false));
};

const quickActions = [
  { label: '添加用户', icon: UserAddOutlined, path: '/settings/users' },
  { label: '新建知识库', icon: BookOutlined, path: '/dataspace/knowledge-center/knowledge-base' },
  { label: '配置水印', icon: SafetyOutlined, path: '/settings/security/watermark' },
  { label: '查看审计', icon: AuditOutlined, path: '/settings/logs/audit' },
  { label: '查看回收站', icon: DeleteOutlined, path: '/settings/recycle-bin' },
];

const auditColumns: CrudColumn[] = [
  { title: '时间', dataIndex: 'time', width: 190 },
  { title: '用户', dataIndex: 'user', width: 140 },
  { title: '操作', dataIndex: 'action', width: 140, render: (v: string) => h('span', { class: 'lp-link' }, v) },
  {
    title: '对象',
    dataIndex: 'detail',
    render: (v: string) =>
      h(
        'span',
        {
          style: 'display:block;max-width:900px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap',
          title: v,
        },
        v,
      ),
  },
];

onMounted(load);
</script>
