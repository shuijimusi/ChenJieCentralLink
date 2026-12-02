/**
 * 若依页面接入层：注册 Element Plus、若依插件/指令/全局组件与全局方法。
 * 来源 RuoYi-Vue3/src/main.js，仅把 @/ 换成 @ruoyi/，不改造页面本身。
 */
import type { App } from 'vue';
import ElementPlus from 'element-plus';
import 'element-plus/dist/index.css';
import 'element-plus/theme-chalk/dark/css-vars.css';
import zhCn from 'element-plus/es/locale/lang/zh-cn';
import * as ElementPlusIconsVue from '@element-plus/icons-vue';
import Cookies from 'js-cookie';
import 'virtual:svg-icons-register';

import './assets/styles/index.scss';

import store from './store';
import directive from './directive';
import installPlugins from './plugins';
import { download } from './utils/request';
import SvgIcon from './components/SvgIcon';
import elementIcons from './components/SvgIcon/svgicon';
import { useDict } from './utils/dict';
import { getConfigKey } from './api/system/config';
import { parseTime, resetForm, addDateRange, handleTree, selectDictLabel, selectDictLabels } from './utils/ruoyi';

import Pagination from './components/Pagination';
import RightToolbar from './components/RightToolbar';
import Editor from './components/Editor';
import FileUpload from './components/FileUpload';
import ImageUpload from './components/ImageUpload';
import ImagePreview from './components/ImagePreview';
import DictTag from './components/DictTag';

export function installRuoYi(app: App) {
  app.config.globalProperties.useDict = useDict;
  app.config.globalProperties.download = download;
  app.config.globalProperties.parseTime = parseTime;
  app.config.globalProperties.resetForm = resetForm;
  app.config.globalProperties.handleTree = handleTree;
  app.config.globalProperties.addDateRange = addDateRange;
  app.config.globalProperties.getConfigKey = getConfigKey;
  app.config.globalProperties.selectDictLabel = selectDictLabel;
  app.config.globalProperties.selectDictLabels = selectDictLabels;

  app.component('DictTag', DictTag);
  app.component('Pagination', Pagination);
  app.component('FileUpload', FileUpload);
  app.component('ImageUpload', ImageUpload);
  app.component('ImagePreview', ImagePreview);
  app.component('RightToolbar', RightToolbar);
  app.component('Editor', Editor);

  app.use(store);
  app.use(installPlugins as never);
  app.use(elementIcons as never);
  app.component('svg-icon', SvgIcon);

  directive(app);

  app.use(ElementPlus, {
    locale: zhCn,
    size: (Cookies.get('size') as 'large' | 'default' | 'small') || 'default',
  });
}
