import type { RouteRecordRaw } from 'vue-router';

/**
 * 若依内容子页面路由（不含若依登录页/布局外壳）。
 * 路径沿用若依原生路径，保证页面内部的 router.push / $tab.openPage 跳转可直接命中。
 */
export const ruoyiRoutes: RouteRecordRaw[] = [
  { path: 'system/user', component: () => import('./views/system/user/index.vue'), meta: { title: '用户管理' } },
  { path: 'system/user/profile', component: () => import('./views/system/user/profile/index.vue'), meta: { title: '个人中心' } },
  { path: 'system/user-auth/role/:userId', component: () => import('./views/system/user/authRole.vue'), meta: { title: '分配角色' } },
  { path: 'system/role', component: () => import('./views/system/role/index.vue'), meta: { title: '角色管理' } },
  { path: 'system/role-auth/user/:roleId', component: () => import('./views/system/role/authUser.vue'), meta: { title: '分配用户' } },
  { path: 'system/menu', component: () => import('./views/system/menu/index.vue'), meta: { title: '菜单管理' } },
  { path: 'system/dept', component: () => import('./views/system/dept/index.vue'), meta: { title: '部门管理' } },
  { path: 'system/post', component: () => import('./views/system/post/index.vue'), meta: { title: '岗位管理' } },
  { path: 'system/dict', component: () => import('./views/system/dict/index.vue'), meta: { title: '字典管理' } },
  { path: 'system/dict-data/index/:dictId', component: () => import('./views/system/dict/data.vue'), meta: { title: '字典数据' } },
  { path: 'system/config', component: () => import('./views/system/config/index.vue'), meta: { title: '参数设置' } },
  { path: 'system/notice', component: () => import('./views/system/notice/index.vue'), meta: { title: '通知公告' } },

  { path: 'monitor/operlog', component: () => import('./views/monitor/operlog/index.vue'), meta: { title: '操作日志' } },
  { path: 'monitor/operlog/detail/index/:operId', component: () => import('./views/monitor/operlog/detail.vue'), meta: { title: '操作日志详情' } },
  { path: 'monitor/logininfor', component: () => import('./views/monitor/logininfor/index.vue'), meta: { title: '登录日志' } },
  { path: 'monitor/online', component: () => import('./views/monitor/online/index.vue'), meta: { title: '在线用户' } },
  { path: 'monitor/job', component: () => import('./views/monitor/job/index.vue'), meta: { title: '定时任务' } },
  { path: 'monitor/job-log/index/:jobId', component: () => import('./views/monitor/job/log.vue'), meta: { title: '调度日志' } },
  { path: 'monitor/cache', component: () => import('./views/monitor/cache/index.vue'), meta: { title: '缓存监控' } },
  { path: 'monitor/server', component: () => import('./views/monitor/server/index.vue'), meta: { title: '服务监控' } },

  { path: 'tool/gen', component: () => import('./views/tool/gen/index.vue'), meta: { title: '代码生成' } },
  { path: 'tool/gen-edit/index/:tableId', component: () => import('./views/tool/gen/editTable.vue'), meta: { title: '修改生成配置' } },
  { path: 'tool/build', component: () => import('./views/tool/build/index.vue'), meta: { title: '表单构建' } },
  { path: 'tool/swagger', component: () => import('./views/tool/swagger/index.vue'), meta: { title: '接口文档' } },

  { path: 'redirect/:path(.*)', component: () => import('./views/redirect/index.vue'), meta: { title: '重定向' } },
];
