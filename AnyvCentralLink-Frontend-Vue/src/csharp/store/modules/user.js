import { defineStore } from 'pinia';

/**
 * C# 页面只需要读取当前用户名 / 用户 ID / 租户，不参与若依登录流程，
 * 因此这里只保留页面实际用到的字段，避免引入整套 ZrAdmin 用户模块。
 */
export default defineStore('csharpUser', {
  state: () => ({
    loginType: 1,
    userInfo: '',
    token: localStorage.getItem('ZR-Token') || '',
    name: '',
    avatar: '',
    roles: [],
    permissions: [],
    userId: 0,
    userName: localStorage.getItem('anyvcentrallink-userName') || '',
    clientId: '',
    tenantId: 'tenant0',
  }),
  actions: {
    refreshToken(token) {
      this.token = token;
    },
    setTenantId(id) {
      this.tenantId = id;
    },
    setClientId(id) {
      this.clientId = id;
    },
  },
});
