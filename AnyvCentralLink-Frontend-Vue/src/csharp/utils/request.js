import axios from 'axios';
import { ElMessage } from 'element-plus';
import { getToken } from '@csharp/utils/auth';

/**
 * C# 沃维平台页面的请求兼容层。
 * 这些页面按 ZrAdmin 约定读取 res.code / res.rows / res.data，
 * 因此这里直接把后端返回体原样透出，不做平台 React 版的二次包装。
 */
const service = axios.create({
  baseURL: '',
  timeout: 30000,
});

service.interceptors.request.use((config) => {
  if (config.url && !/^[a-z][a-z\d+\-.]*:/i.test(config.url) && !config.url.startsWith('/')) {
    config.url = '/' + config.url;
  }
  // spec110：/connect/** 等遗留接口已改为要求签名 JWT，这里带上平台登录态。
  // 只发给同源地址，避免把令牌带到第三方域名。
  const token = getToken();
  if (token && isSameOrigin(config.url)) {
    config.headers = config.headers || {};
    config.headers.Authorization = 'Bearer ' + token;
  }
  return config;
});

/** 同源判断：相对地址或与当前页面同协议同主机。 */
function isSameOrigin(url) {
  if (!url) return true;
  if (url.startsWith('/')) return true;
  try {
    const target = new URL(url, window.location.origin);
    return target.origin === window.location.origin;
  } catch {
    return false;
  }
}

service.interceptors.response.use(
  (res) => {
    if (res.config && (res.config.responseType === 'blob' || res.config.responseType === 'arraybuffer')) {
      return res;
    }
    return res.data;
  },
  (error) => {
    const status = error.response ? error.response.status : 0;
    if (status === 404) {
      return Promise.reject({ code: 404, msg: `${error.config?.url || ''} 接口尚未实现` });
    }
    ElMessage.error(error.message || '请求失败');
    return Promise.reject({ code: status || 500, msg: error.message || '请求失败' });
  },
);

export default service;
