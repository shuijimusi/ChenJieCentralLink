<template>
  <a-modal
    :title="`ER 关系图 · ${database || '-'}`"
    :open="open"
    :footer="null"
    :width="1180"
    :body-style="{ paddingTop: '8px' }"
    @cancel="emit('close')"
  >
    <div style="display: flex; align-items: center; gap: 10px; margin-bottom: 10px; flex-wrap: wrap">
      <a-input
        v-model:value="keyword"
        placeholder="搜索表名（命中表 + 直接关联表）"
        allow-clear
        style="width: 240px"
        @press-enter="() => void load()"
      />
      <a-button @click="() => void load()">
        <template #icon><ReloadOutlined /></template>
        刷新
      </a-button>
      <a-button :loading="syncing" @click="() => void syncSchema()">同步结构</a-button>
      <span style="font-size: 12px; color: rgba(26, 26, 26, 0.45)">
        表 {{ graph?.nodes.length ?? 0 }} 张 · 关系 {{ edges.length }} 条
        {{ graph?.truncated ? '（已截断，缩小搜索范围查看）' : '' }}
        {{ graph?.syncedAt ? ` · ${graph.syncedAt}` : '' }}
      </span>
      <div style="margin-left: auto; display: flex; align-items: center; gap: 8px">
        <span style="font-size: 12px; color: rgba(26, 26, 26, 0.55)">自动刷新</span>
        <a-switch v-model:checked="autoRefresh" size="small" />
        <a-button size="small" @click="zoom = Math.max(0.4, Number((zoom - 0.1).toFixed(2)))">-</a-button>
        <span style="font-size: 12px; width: 42px; text-align: center">{{ Math.round(zoom * 100) }}%</span>
        <a-button size="small" @click="zoom = Math.min(1.6, Number((zoom + 0.1).toFixed(2)))">+</a-button>
      </div>
    </div>
    <div
      v-if="focusTable"
      style="display: flex; align-items: center; gap: 10px; margin-bottom: 8px; font-size: 12px; color: #1f2d3d"
    >
      <a-tag color="blue">聚焦：{{ focusTitle }}</a-tag>
      <span>引用 {{ focusRefs.length }} 张 · 被引用 {{ focusChildren.length }} 张</span>
      <a-select v-model:value="focusDepth" size="small" style="width: 96px" @change="() => void load()">
        <a-select-option :value="1">1 跳</a-select-option>
        <a-select-option :value="2">2 跳</a-select-option>
        <a-select-option :value="3">3 跳</a-select-option>
      </a-select>
      <a-button size="small" @click="clearFocus">查看全库</a-button>
      <span style="color: rgba(26, 26, 26, 0.4)">点击任意表可继续聚焦</span>
    </div>
    <div
      style="
        border: 1px solid #ececf0;
        border-radius: 8px;
        background: #fafafa;
        height: calc(100vh - 300px);
        overflow: auto;
      "
    >
      <div v-if="loading" style="padding: 24px; font-size: 13px; color: rgba(26, 26, 26, 0.45)">加载中…</div>
      <div
        v-else-if="!graph || graph.nodes.length === 0"
        style="padding: 24px; font-size: 13px; color: rgba(26, 26, 26, 0.45)"
      >
        暂无结构元数据，点击「同步结构」从源库拉取表 / 字段 / 外键关系
      </div>
      <svg
        v-else
        :width="(layout.width + 48) * zoom"
        :height="(layout.height + 48) * zoom"
        style="display: block"
        :viewBox="`-24 -24 ${layout.width + 48} ${layout.height + 48}`"
      >
        <defs>
          <marker id="er-arrow" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" orient="auto">
            <path d="M 0 0 L 10 5 L 0 10 z" fill="#8c8c99" />
          </marker>
        </defs>
        <g v-for="edge in edgePaths" :key="edge.key">
          <path :d="edge.path" fill="none" stroke="#c2c2cc" stroke-width="1.2" marker-end="url(#er-arrow)" />
          <title>{{ edge.title }}</title>
        </g>
        <g
          v-for="box in nodeBoxes"
          :key="box.node.key"
          :transform="`translate(${box.pos.x},${box.pos.y})`"
          style="cursor: pointer"
          @click="focusOn(box.node.table)"
        >
          <rect :width="box.pos.w" :height="box.pos.h" :rx="6" fill="#fff" stroke="#d9d9e3" stroke-width="1" />
          <path
            :d="`M 0 6 Q 0 0 6 0 L ${box.pos.w - 6} 0 Q ${box.pos.w} 0 ${box.pos.w} 6 L ${box.pos.w} ${HEADER_HEIGHT} L 0 ${HEADER_HEIGHT} Z`"
            fill="#eef3ff"
          />
          <text x="10" y="22" font-size="12.5" font-weight="600" fill="#1f2d3d">{{ box.label }}</text>
          <text
            v-for="(column, index) in box.visible"
            :key="column.name"
            x="10"
            :y="HEADER_HEIGHT + 14 + index * FIELD_HEIGHT"
            font-size="11.5"
            :fill="column.pk ? '#b26a00' : '#4a4a55'"
            :font-weight="column.pk ? 600 : 400"
          >
            {{ column.pk ? 'PK ' : '' }}{{ column.name
            }}<tspan fill="#9a9aa5" font-size="10.5" dx="6">{{ column.type }}</tspan>
            <tspan v-if="column.chineseName" fill="#5b7bb2" font-size="10.5" dx="6">{{ column.chineseName }}</tspan>
          </text>
          <text
            v-if="box.extra > 0"
            x="10"
            :y="HEADER_HEIGHT + 14 + MAX_FIELDS * FIELD_HEIGHT"
            font-size="10.5"
            fill="#9a9aa5"
          >
            +{{ box.extra }} 个字段…
          </text>
        </g>
      </svg>
    </div>
  </a-modal>
</template>

<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from 'vue';
import { message } from 'ant-design-vue';
import { ReloadOutlined } from '@ant-design/icons-vue';
import {
  dataSourceApi,
  type SchemaGraphNode,
  type SchemaGraphResult,
  type SchemaRelationChild,
  type SchemaRelationRef,
} from '../../api';

const NODE_WIDTH = 240;
const COL_GAP = 120;
const ROW_GAP = 56;
const HEADER_HEIGHT = 34;
const FIELD_HEIGHT = 18;
const MAX_FIELDS = 10;

/**
 * 一个库一张 ER 关系图：表 + 字段 + 外键连线，风格参照 IDEA 的数据库关系图。
 * 打开后按 5 秒轮询增量结构（元数据同步由「同步结构」按钮或定时任务触发）。
 */
const props = defineProps<{ open: boolean; database: string; connectionId?: string }>();
const emit = defineEmits<{ close: [] }>();

const graph = ref<SchemaGraphResult | null>(null);
const loading = ref(false);
const syncing = ref(false);
const keyword = ref('');
const autoRefresh = ref(true);
const zoom = ref(1);
/** 聚焦模式：以一张表为中心展开关系网络（引用 / 被引用），为空时展示全库。 */
const focusTable = ref('');
const focusTitle = ref('');
const focusDepth = ref(1);
const focusRefs = ref<SchemaRelationRef[]>([]);
const focusChildren = ref<SchemaRelationChild[]>([]);

const focusOn = (table: string) => {
  focusTable.value = table;
  void load();
};

const clearFocus = () => {
  focusTable.value = '';
  focusRefs.value = [];
  focusChildren.value = [];
  focusTitle.value = '';
  void load();
};

const load = async (silent = false) => {
  if (!props.database) return;
  if (!silent) loading.value = true;
  try {
    if (focusTable.value) {
      const result = await dataSourceApi.metadataRelations({
        database: props.database,
        table: focusTable.value,
        depth: focusDepth.value,
      });
      graph.value = {
        database: result.database,
        nodes: result.nodes ?? [],
        edges: result.edges ?? [],
        truncated: Boolean(result.truncated),
        syncedAt: '',
      };
      focusRefs.value = result.references ?? [];
      focusChildren.value = result.referencedBy ?? [];
      focusTitle.value = result.focus || focusTable.value;
      if (result.message) message.warning(result.message);
      return;
    }
    graph.value = await dataSourceApi.metadataGraph({
      database: props.database,
      keyword: keyword.value || undefined,
      limit: 200,
    });
  } catch (error) {
    if (!silent) message.error(`ER 图加载失败：${(error as Error).message}`);
  } finally {
    if (!silent) loading.value = false;
  }
};

watch([() => props.open, () => props.database], ([open]) => {
  if (!open) return;
  keyword.value = '';
  zoom.value = 1;
  focusTable.value = '';
  focusRefs.value = [];
  focusChildren.value = [];
  focusTitle.value = '';
  void load();
});

let timer: number | undefined;
const clearTimer = () => {
  if (timer !== undefined) {
    window.clearInterval(timer);
    timer = undefined;
  }
};
watch([() => props.open, autoRefresh], ([open, auto]) => {
  clearTimer();
  if (open && auto) timer = window.setInterval(() => void load(true), 5000);
});
onUnmounted(clearTimer);

const syncSchema = async () => {
  if (!props.connectionId) {
    message.warning('当前库没有对应的数据库连接，无法同步结构');
    return;
  }
  syncing.value = true;
  try {
    const result = await dataSourceApi.syncMetadata(props.connectionId);
    message.success(
      `结构已增量同步：表 ${result.tables} 张、字段 ${result.columns} 个、关系 ${result.relations} 条（变更 ${result.added + result.updated}）`,
    );
    await load();
  } catch (error) {
    message.error(`结构同步失败：${(error as Error).message}`);
  } finally {
    syncing.value = false;
  }
};

const layout = computed(() => {
  const nodes = graph.value?.nodes ?? [];
  const cols = Math.max(1, Math.min(4, Math.ceil(Math.sqrt(Math.max(nodes.length, 1)))));
  const positions = new Map<string, { x: number; y: number; w: number; h: number }>();
  let y = 0;
  for (let start = 0; start < nodes.length; start += cols) {
    const row = nodes.slice(start, start + cols);
    let rowHeight = HEADER_HEIGHT + FIELD_HEIGHT * 2;
    row.forEach((node, index) => {
      const visible = Math.min(node.columns.length, MAX_FIELDS);
      const height = HEADER_HEIGHT + Math.max(visible, 1) * FIELD_HEIGHT + 10;
      rowHeight = Math.max(rowHeight, height);
      positions.set(node.key, {
        x: index * (NODE_WIDTH + COL_GAP),
        y,
        w: NODE_WIDTH,
        h: height,
      });
    });
    y += rowHeight + ROW_GAP;
  }
  const width = cols * NODE_WIDTH + (cols - 1) * COL_GAP;
  return { positions, width: Math.max(width, NODE_WIDTH), height: Math.max(y, 200) };
});

const edges = computed(() => graph.value?.edges ?? []);

const edgePaths = computed(() =>
  edges.value
    .map((edge) => {
      const from = layout.value.positions.get(edge.from);
      const to = layout.value.positions.get(edge.to);
      if (!from || !to) return null;
      const x1 = from.x + from.w;
      const y1 = from.y + from.h / 2;
      const x2 = to.x;
      const y2 = to.y + to.h / 2;
      const sameColumn = Math.abs(x1 - x2) < 4;
      const path = sameColumn
        ? `M ${from.x + from.w / 2} ${from.y + from.h} C ${from.x + from.w / 2} ${from.y + from.h + 40}, ${to.x + to.w / 2} ${to.y - 40}, ${to.x + to.w / 2} ${to.y}`
        : `M ${x1} ${y1} C ${x1 + 50} ${y1}, ${x2 - 50} ${y2}, ${x2} ${y2}`;
      return {
        key: `${edge.name}-${edge.from}-${edge.fromColumn}`,
        path,
        title: `${edge.name}: ${edge.fromColumn} → ${edge.toColumn}`,
      };
    })
    .filter((item): item is { key: string; path: string; title: string } => Boolean(item)),
);

/** 表头显示「原表名 · 中文别名」，没有别名时只显示表名。 */
const tableLabel = (node: SchemaGraphNode) => {
  const alias = node.alias && node.alias !== node.table ? node.alias : '';
  const text = alias ? `${node.table} · ${alias}` : node.table;
  return text.length > 26 ? `${text.slice(0, 26)}…` : text;
};

const nodeBoxes = computed(() => (graph.value?.nodes ?? []).flatMap((node) => {
    const pos = layout.value.positions.get(node.key);
    if (!pos) return [];
    return [
      {
        node,
        pos,
        visible: node.columns.slice(0, MAX_FIELDS),
        extra: node.columns.length - MAX_FIELDS,
        label: tableLabel(node),
      },
    ];
  }),
);
</script>
