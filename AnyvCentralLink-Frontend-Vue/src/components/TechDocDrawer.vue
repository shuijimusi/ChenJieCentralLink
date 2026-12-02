<template>
  <a-drawer
    :open="open"
    :width="960"
    :body-style="{ padding: 0, display: 'flex', minHeight: 0 }"
    @close="emit('close')"
  >
    <template #title>
      <span style="display: inline-flex; align-items: center; gap: 8px">
        <FileTextOutlined style="color: #247fff" />平台技术文档
      </span>
    </template>
    <template #extra>
      <span style="display: inline-flex; gap: 8px">
        <a-button size="small" @click="exportMarkdown">
          <template #icon><DownloadOutlined /></template>
          导出 Markdown
        </a-button>
        <a-button size="small" @click="exportHtml">
          <template #icon><DownloadOutlined /></template>
          导出 HTML
        </a-button>
      </span>
    </template>

    <aside
      style="width: 240px; flex: 0 0 240px; border-right: 1px solid #eef1f6; padding: 12px 10px; background: #fafbfe; overflow: auto"
    >
      <div
        v-for="item in TECH_DOCS"
        :key="item.id"
        :style="navStyle(item.id === activeId)"
        @click="activeId = item.id"
      >
        {{ item.title }}
      </div>
      <div style="margin-top: 12px; padding: 0 12px; font-size: 12px; color: rgba(26, 26, 26, 0.45); line-height: 18px">
        文档内容与平台实际接口一致，可导出后随项目交付。
      </div>
    </aside>

    <section style="flex: 1; min-width: 0; overflow: auto; padding: 20px 28px 40px">
      <h2 style="margin: 0 0 6px; font-size: 20px">{{ doc.title }}</h2>
      <p style="margin: 0 0 18px; font-size: 13px; color: rgba(26, 26, 26, 0.55); line-height: 20px">
        {{ doc.summary }}
      </p>

      <div v-for="section in doc.sections" :key="section.heading" style="margin-bottom: 22px">
        <h3 style="font-size: 15px; margin: 0 0 8px; padding-left: 8px; border-left: 3px solid #247fff">
          {{ section.heading }}
        </h3>
        <p
          v-for="text in section.paragraphs || []"
          :key="text"
          style="margin: 0 0 8px; font-size: 13px; line-height: 22px; color: rgba(26, 26, 26, 0.82)"
        >
          {{ text }}
        </p>
        <ul
          v-if="section.bullets && section.bullets.length"
          style="margin: 0 0 8px; padding-left: 20px; font-size: 13px; line-height: 22px; color: rgba(26, 26, 26, 0.82)"
        >
          <li v-for="item in section.bullets" :key="item" style="margin-bottom: 4px">{{ item }}</li>
        </ul>
        <div v-if="section.table" style="overflow-x: auto; margin: 8px 0">
          <table style="width: 100%; border-collapse: collapse; font-size: 12.5px">
            <thead>
              <tr>
                <th
                  v-for="head in section.table.headers"
                  :key="head"
                  style="border: 1px solid #e5e9f2; background: #f6f8fc; padding: 7px 10px; text-align: left"
                >
                  {{ head }}
                </th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="(row, rowIndex) in section.table.rows" :key="rowIndex">
                <td
                  v-for="(cell, cellIndex) in row"
                  :key="cellIndex"
                  style="border: 1px solid #e5e9f2; padding: 7px 10px; vertical-align: top; line-height: 20px"
                >
                  {{ cell }}
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <div v-if="section.code" style="margin-top: 10px">
          <div
            style="display: flex; align-items: center; justify-content: space-between; background: #1b2437; color: #a9b6cc; font-size: 12px; padding: 6px 12px; border-top-left-radius: 8px; border-top-right-radius: 8px"
          >
            <span>{{ section.code.title || section.code.lang }}</span>
            <span
              style="cursor: pointer; display: inline-flex; align-items: center; gap: 4px"
              @click="copyCode(section.code.content)"
            >
              <CopyOutlined /> 复制
            </span>
          </div>
          <pre
            style="margin: 0; background: #0f172a; color: #e2e8f0; padding: 14px 16px; border-bottom-left-radius: 8px; border-bottom-right-radius: 8px; overflow: auto; font-size: 12.5px; line-height: 20px; max-height: 460px"
          ><code>{{ section.code.content }}</code></pre>
        </div>
      </div>

      <div style="margin-top: 24px; border-top: 1px dashed #e5e9f2; padding-top: 14px">
        <a-segmented :options="segOptions" :value="activeId" @change="(value) => (activeId = String(value))" />
      </div>
    </section>
  </a-drawer>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { message } from 'ant-design-vue';
import { CopyOutlined, DownloadOutlined, FileTextOutlined } from '@ant-design/icons-vue';
import { TECH_DOCS, findDoc, type TechDoc } from '../docs/techDocs';

/** 平台技术文档抽屉：与 React 版 TechDocDrawer 结构、文案一致。 */
const props = defineProps<{ open: boolean; docId: string }>();
const emit = defineEmits<{ close: [] }>();

const activeId = ref(props.docId);

watch(
  () => [props.open, props.docId] as const,
  ([open, docId]) => {
    if (open) activeId.value = docId;
  },
);

const doc = computed<TechDoc>(() => findDoc(activeId.value));
const segOptions = computed(() => TECH_DOCS.map((item) => ({ label: item.title, value: item.id })));

const navStyle = (active: boolean) => ({
  padding: '10px 12px',
  marginBottom: '6px',
  borderRadius: '8px',
  cursor: 'pointer',
  fontSize: '13px',
  lineHeight: '20px',
  color: active ? '#247fff' : '#1a1a1a',
  background: active ? '#eaf2ff' : 'transparent',
  fontWeight: active ? 600 : 400,
});

const escapeHtml = (value: string) =>
  value.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');

const toMarkdown = (target: TechDoc) => {
  const lines: string[] = [`# ${target.title}`, '', `> ${target.summary}`, ''];
  target.sections.forEach((section) => {
    lines.push(`## ${section.heading}`, '');
    section.paragraphs?.forEach((text) => lines.push(text, ''));
    if (section.bullets?.length) {
      section.bullets.forEach((item) => lines.push(`- ${item}`));
      lines.push('');
    }
    if (section.table) {
      const { headers, rows } = section.table;
      lines.push(`| ${headers.join(' | ')} |`);
      lines.push(`| ${headers.map(() => '---').join(' | ')} |`);
      rows.forEach((row) => lines.push(`| ${row.join(' | ')} |`));
      lines.push('');
    }
    if (section.code) {
      lines.push('```' + section.code.lang, section.code.content, '```', '');
    }
  });
  return lines.join('\n');
};

const toHtml = (target: TechDoc) => {
  const body: string[] = [];
  target.sections.forEach((section) => {
    body.push(`<h2>${escapeHtml(section.heading)}</h2>`);
    section.paragraphs?.forEach((text) => body.push(`<p>${escapeHtml(text)}</p>`));
    if (section.bullets?.length) {
      body.push('<ul>' + section.bullets.map((item) => `<li>${escapeHtml(item)}</li>`).join('') + '</ul>');
    }
    if (section.table) {
      const { headers, rows } = section.table;
      body.push(
        '<table><thead><tr>' +
          headers.map((head) => `<th>${escapeHtml(head)}</th>`).join('') +
          '</tr></thead><tbody>' +
          rows.map((row) => '<tr>' + row.map((cell) => `<td>${escapeHtml(cell)}</td>`).join('') + '</tr>').join('') +
          '</tbody></table>',
      );
    }
    if (section.code) {
      body.push(`<pre><code>${escapeHtml(section.code.content)}</code></pre>`);
    }
  });
  return `<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8" />
<title>${escapeHtml(target.title)}</title>
<style>
  body { margin: 0; padding: 40px 56px; font-family: system-ui, -apple-system, "Microsoft YaHei", sans-serif; color: #1a1a1a; line-height: 1.75; background: #fff; }
  h1 { font-size: 26px; }
  h2 { font-size: 18px; margin-top: 32px; border-left: 4px solid #247fff; padding-left: 10px; }
  p, li { font-size: 14px; }
  table { width: 100%; border-collapse: collapse; margin: 12px 0; }
  th, td { border: 1px solid #e5e9f2; padding: 8px 10px; font-size: 13px; text-align: left; vertical-align: top; }
  th { background: #f6f8fc; }
  pre { background: #0f172a; color: #e2e8f0; padding: 16px; border-radius: 10px; overflow: auto; font-size: 12.5px; line-height: 1.65; }
  .summary { color: #6b7280; font-size: 14px; }
</style>
</head>
<body>
<h1>${escapeHtml(target.title)}</h1>
<p class="summary">${escapeHtml(target.summary)}</p>
${body.join('\n')}
</body>
</html>`;
};

const download = (filename: string, content: string, mime: string) => {
  const blob = new Blob([content], { type: `${mime};charset=utf-8` });
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = url;
  anchor.download = filename;
  document.body.appendChild(anchor);
  anchor.click();
  document.body.removeChild(anchor);
  URL.revokeObjectURL(url);
};

const exportMarkdown = () => {
  download(`${doc.value.title}.md`, toMarkdown(doc.value), 'text/markdown');
  message.success('已导出 Markdown');
};

const exportHtml = () => {
  download(`${doc.value.title}.html`, toHtml(doc.value), 'text/html');
  message.success('已导出 HTML');
};

const copyCode = async (content: string) => {
  try {
    await navigator.clipboard.writeText(content);
    message.success('已复制代码');
  } catch {
    message.error('复制失败，请手动选择复制');
  }
};
</script>
