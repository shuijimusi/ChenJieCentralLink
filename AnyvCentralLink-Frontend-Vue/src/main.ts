import { createApp } from 'vue';
import Antd from 'ant-design-vue';

// 若依页面样式与 Element Plus 先加载，本平台样式后加载可覆盖全局字体等
import { installRuoYi } from './ruoyi/install';

import './styles/live-fonts.css';
import './styles/live-tokens.css';
import './styles/live-app-shell.css';
import './styles/live-main-layout.css';
import './styles/live-setting.css';
import './styles/global.css';
import './styles/live-pages.css';

import App from './App.vue';
import router from './router';
import { applyTheme } from './theme';

applyTheme();

// 平台通过 URL 参数传入用户身份，视为已认证并留存登录态（与 React 版一致）
const userName = new URLSearchParams(window.location.search).get('UserName');
if (userName) {
  localStorage.setItem('anyvcentrallink-userName', userName);
  localStorage.setItem('anyvcentrallink-token', userName);
  localStorage.setItem('ZR-Token', userName);
}

const app = createApp(App);
app.use(Antd);
installRuoYi(app);

// C# 搬运页面保留了 ZrAdmin 的 $t('btn.xxx') 文案调用；本平台未引入 i18n，
// 这里提供最小字典，避免模板渲染时 $t 未定义导致按钮区域空白。
const csharpText: Record<string, string> = {
  'btn.cancel': '取消',
  'btn.submit': '确定',
  'btn.confirm': '确定',
  'btn.ok': '确定',
  'btn.save': '保存',
  'btn.add': '新增',
  'btn.edit': '修改',
  'btn.delete': '删除',
  'btn.remove': '删除',
  'btn.query': '搜索',
  'btn.reset': '重置',
  'btn.refresh': '刷新',
  'btn.export': '导出',
  'btn.import': '导入',
  'btn.close': '关闭',
  'btn.back': '返回',
  'btn.view': '查看',
  'btn.detail': '详情',
  'btn.test': '测试',
  'btn.run': '执行',
  'btn.download': '下载',
  'btn.upload': '上传',
  'btn.preview': '预览',
  'btn.copy': '复制',
};
app.config.globalProperties.$t = (key: string) => csharpText[key] ?? key;

app.use(router).mount('#root');
