import { h, type VNode } from 'vue';
import { DatabaseOutlined, FileTextOutlined, SafetyCertificateOutlined, ToolOutlined } from '@ant-design/icons-vue';
import type { MenuGroup } from '@/layout/sysMenu';

const icon = (comp: VNode['type']): VNode => h(comp);
const item = (path: string, label: string, comp: VNode['type']) => ({ key: path, label, path, icon: icon(comp) });

/**
 * 若依页面融合进本平台「系统管理」（spec87）。
 * 只保留本平台现有页面没有的能力，并按已有分组归位：
 * - 系统工具：表单构建、接口文档
 * - 安全与审计：服务监控、缓存监控
 * - 系统：个人中心
 * 用户/角色/菜单/部门/岗位/字典/参数/通知/日志/代码生成等与本平台页面重复，统一使用本平台页面，不再重复挂菜单。
 */
export const ruoyiMenuGroups: MenuGroup[] = [
  {
    key: 'g-ruoyi-tools',
    label: '系统工具',
    items: [
      item('/tool/build', '表单构建', ToolOutlined),
      item('/tool/swagger', '接口文档', SafetyCertificateOutlined),
    ],
  },
  {
    key: 'g-ruoyi-monitor',
    label: '安全与审计',
    items: [
      item('/monitor/server', '服务监控', DatabaseOutlined),
      item('/monitor/cache', '缓存监控', DatabaseOutlined),
    ],
  },
  {
    key: 'g-ruoyi-profile',
    label: '系统',
    items: [item('/system/user/profile', '个人中心', FileTextOutlined)],
  },
];
