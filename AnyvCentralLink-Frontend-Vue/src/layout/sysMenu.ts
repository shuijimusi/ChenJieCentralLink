import { h, type VNode } from 'vue';
import {
  ApiOutlined,
  AppstoreOutlined,
  AuditOutlined,
  BankOutlined,
  BookOutlined,
  ClockCircleOutlined,
  CloudUploadOutlined,
  CodeOutlined,
  DatabaseOutlined,
  DeleteOutlined,
  DownloadOutlined,
  FileTextOutlined,
  HomeOutlined,
  IdcardOutlined,
  LinkOutlined,
  LoginOutlined,
  MenuOutlined,
  SafetyCertificateOutlined,
  SettingOutlined,
  SoundOutlined,
  SwapOutlined,
  TableOutlined,
  TeamOutlined,
  ThunderboltOutlined,
  ToolOutlined,
} from '@ant-design/icons-vue';
import { sysApi, type SysMenuNode } from '../api';
import { ruoyiMenuGroups } from '../ruoyi/menu';

/** 菜单数据结构与 React 版 sysMenu.tsx 保持一致（spec50 样式不变）。 */
export interface MenuItem {
  key: string;
  label: string;
  icon: VNode;
  path: string;
}

export interface MenuGroup {
  key: string;
  label: string;
  items: MenuItem[];
}

export interface NavItem {
  key: string;
  label: string;
  path: string;
  icon: VNode;
  groups: MenuGroup[];
}

const iconMap: Record<string, any> = {
  ApiOutlined,
  AppstoreOutlined,
  AuditOutlined,
  BankOutlined,
  BookOutlined,
  ClockCircleOutlined,
  CloudUploadOutlined,
  CodeOutlined,
  DatabaseOutlined,
  DeleteOutlined,
  DownloadOutlined,
  FileTextOutlined,
  HomeOutlined,
  IdcardOutlined,
  LinkOutlined,
  LoginOutlined,
  MenuOutlined,
  SafetyCertificateOutlined,
  SettingOutlined,
  SoundOutlined,
  SwapOutlined,
  TableOutlined,
  TeamOutlined,
  ThunderboltOutlined,
  ToolOutlined,
};

export const resolveIcon = (name?: string): VNode =>
  h(name && iconMap[name] ? iconMap[name] : AppstoreOutlined);

const enabled = (node: SysMenuNode) => node.visible !== '1' && node.status !== '1';
const byOrder = (a: SysMenuNode, b: SysMenuNode) => (a.orderNum ?? 0) - (b.orderNum ?? 0);

function toItem(node: SysMenuNode): MenuItem {
  const path = node.path || '';
  return { key: path || `menu-${node.menuId}`, label: node.menuName, icon: resolveIcon(node.icon), path };
}

function firstPath(node: SysMenuNode): string {
  if (node.menuType !== 'M' && node.path && node.path.startsWith('/')) {
    return node.path;
  }
  for (const child of [...(node.children || [])].sort(byOrder)) {
    const path = firstPath(child);
    if (path) return path;
  }
  return node.path && node.path.startsWith('/') ? node.path : '';
}

/** 把 sys_menu 树转换成顶部导航 + 左侧分组菜单。 */
export function buildNavs(tree: SysMenuNode[]): NavItem[] {
  return (tree || [])
    .filter((node) => node.menuType === 'M' && enabled(node))
    .sort(byOrder)
    .map((root) => {
      const children = (root.children || []).filter(enabled).sort(byOrder);
      const direct = children.filter((child) => child.menuType !== 'M');
      const subGroups = children.filter((child) => child.menuType === 'M');
      const groups: MenuGroup[] = [];
      if (direct.length) {
        groups.push({ key: `g-${root.menuId}`, label: root.menuName, items: direct.map(toItem) });
      }
      subGroups.forEach((group) => {
        const items = (group.children || []).filter(enabled).sort(byOrder).map(toItem);
        if (items.length) {
          groups.push({ key: `g-${group.menuId}`, label: group.menuName, items });
        }
      });
      return {
        key: `nav-${root.menuId}`,
        label: root.menuName,
        path: firstPath(root),
        icon: resolveIcon(root.icon),
        groups,
      };
    });
}

/** 后端未就绪时的兜底菜单（与 sys_menu 种子保持一致）。 */
export const fallbackNavs: NavItem[] = [
  {
    key: 'nav-dataspace',
    label: '数据空间',
    path: '/dataspace/data-center/enterprise-data',
    icon: resolveIcon('DatabaseOutlined'),
    groups: [
      {
        key: 'g-data-center',
        label: '数据中心',
        items: [
          { key: '/dataspace/data-center/enterprise-data', label: '企业数据', icon: resolveIcon('TableOutlined'), path: '/dataspace/data-center/enterprise-data' },
          { key: '/dataspace/data-center/source-data', label: '数据源数据', icon: resolveIcon('DatabaseOutlined'), path: '/dataspace/data-center/source-data' },
          { key: '/dataspace/data-center/custom-data', label: '自建数据', icon: resolveIcon('DatabaseOutlined'), path: '/dataspace/data-center/custom-data' },
          { key: '/dataspace/data-center/sync-logs', label: '同步增量日志', icon: resolveIcon('FileTextOutlined'), path: '/dataspace/data-center/sync-logs' },
        ],
      },
      {
        key: 'g-governance',
        label: '数据治理',
        items: [
          { key: '/dataspace/smds-lite/runs', label: '执行日志', icon: resolveIcon('FileTextOutlined'), path: '/dataspace/smds-lite/runs' },
        ],
      },
    ],
  },
  {
    key: 'nav-app',
    label: '应用管理',
    path: '/app-publish-manage',
    icon: resolveIcon('CloudUploadOutlined'),
    groups: [
      {
        key: 'g-app',
        label: '应用管理',
        items: [
          { key: '/app-publish-manage', label: '应用管理', icon: resolveIcon('CloudUploadOutlined'), path: '/app-publish-manage' },
          { key: '/app-download-manage', label: '应用下载管理', icon: resolveIcon('DownloadOutlined'), path: '/app-download-manage' },
        ],
      },
    ],
  },
  {
    key: 'nav-mcp',
    label: '中控连接',
    path: '/mcp-manage/tools',
    icon: resolveIcon('ApiOutlined'),
    groups: [
      {
        key: 'g-mcp',
        label: 'MCP管理',
        items: [
          { key: '/mcp-manage/tools', label: '工具管理', icon: resolveIcon('ApiOutlined'), path: '/mcp-manage/tools' },
          { key: '/mcp-manage/logs', label: '调用日志', icon: resolveIcon('FileTextOutlined'), path: '/mcp-manage/logs' },
          { key: '/mcp-manage/suggestions', label: '自进化监控', icon: resolveIcon('ThunderboltOutlined'), path: '/mcp-manage/suggestions' },
          { key: '/mcp-manage/settings', label: 'MCP参数配置', icon: resolveIcon('SettingOutlined'), path: '/mcp-manage/settings' },
        ],
      },
      {
        key: 'g-connector',
        label: '连接器',
        items: [
          { key: '/mcp-connect/bridges', label: '连接器管理', icon: resolveIcon('ApiOutlined'), path: '/mcp-connect/bridges' },
          { key: '/mcp-connect/connections', label: '数据连接', icon: resolveIcon('DatabaseOutlined'), path: '/mcp-connect/connections' },
          { key: '/mcp-connect/jobs', label: '定时任务', icon: resolveIcon('ClockCircleOutlined'), path: '/mcp-connect/jobs' },
          { key: '/mcp-connect/streams', label: '连接流', icon: resolveIcon('SwapOutlined'), path: '/mcp-connect/streams' },
        ],
      },
      {
        key: 'g-param',
        label: '参数管理',
        items: [
          { key: '/mcp-connect/platform', label: '开放平台', icon: resolveIcon('ApiOutlined'), path: '/mcp-connect/platform' },
          { key: '/mcp-connect/properties', label: '全局参数', icon: resolveIcon('SettingOutlined'), path: '/mcp-connect/properties' },
        ],
      },
      {
        key: 'g-third',
        label: '第三方连接',
        items: [
          { key: '/mcp-connect/triggers', label: '消息触发', icon: resolveIcon('SwapOutlined'), path: '/mcp-connect/triggers' },
          { key: '/mcp-connect/bots', label: '机器人配置', icon: resolveIcon('SoundOutlined'), path: '/mcp-connect/bots' },
          { key: '/mcp-connect/oa-etl', label: 'OA ETL', icon: resolveIcon('SwapOutlined'), path: '/mcp-connect/oa-etl' },
        ],
      },
    ],
  },
  {
    key: 'nav-settings',
    label: '系统管理',
    path: '/settings/overview',
    icon: resolveIcon('SettingOutlined'),
    groups: [
      {
        key: 'g-overview',
        label: '系统管理',
        items: [{ key: '/settings/overview', label: '系统概览', icon: resolveIcon('HomeOutlined'), path: '/settings/overview' }],
      },
      {
        key: 'g-org',
        label: '组织与权限',
        items: [
          { key: '/settings/users', label: '用户管理', icon: resolveIcon('TeamOutlined'), path: '/settings/users' },
          { key: '/settings/permissions', label: '权限管理', icon: resolveIcon('SafetyCertificateOutlined'), path: '/settings/permissions' },
          { key: '/settings/organization', label: '企业设置', icon: resolveIcon('BankOutlined'), path: '/settings/organization' },
        ],
      },
      ...ruoyiMenuGroups,
    ],
  },
];

/** 数据空间左栏固定菜单（spec70）：企业数据 / 数据源数据 / 自建数据 / 执行日志。 */
const fixedDataSpaceGroups = fallbackNavs.find((nav) => nav.key === 'nav-dataspace')?.groups ?? [];

export function withFixedDataSpaceMenu(navs: NavItem[]): NavItem[] {
  const target = navs.find((nav) => nav.label === '数据空间' || nav.key === 'nav-dataspace');
  if (!target) {
    const dataspace = fallbackNavs.find((nav) => nav.key === 'nav-dataspace');
    return dataspace ? [dataspace, ...navs] : navs;
  }
  return navs.map((nav) => (nav === target ? { ...nav, groups: fixedDataSpaceGroups } : nav));
}

/** 后端菜单树渲染后，把若依独有页面并入「系统管理」对应分组（spec87：不再单独挂若依分组）。 */
export function withRuoYiMenu(navs: NavItem[]): NavItem[] {
  if (!navs.length) return navs;
  const mergeGroups = (groups: MenuGroup[]): MenuGroup[] => {
    const next = groups.map((group) => ({ ...group, items: [...group.items] }));
    ruoyiMenuGroups.forEach((extra) => {
      const existing = next.find((group) => group.label === extra.label || group.key === extra.key);
      if (!existing) {
        next.push({ ...extra, items: [...extra.items] });
        return;
      }
      extra.items.forEach((entry) => {
        if (!existing.items.some((item) => item.path === entry.path)) {
          existing.items.push(entry);
        }
      });
    });
    return next;
  };
  const target = navs.find((nav) => nav.label === '系统管理') ?? navs.find((nav) => nav.key === 'nav-settings');
  if (!target) {
    return [
      ...navs,
      {
        key: 'nav-settings',
        label: '系统管理',
        path: '/settings/overview',
        icon: resolveIcon('SettingOutlined'),
        groups: mergeGroups([]),
      },
    ];
  }
  return navs.map((nav) => (nav === target ? { ...nav, groups: mergeGroups(nav.groups) } : nav));
}

export async function loadNavs(): Promise<NavItem[]> {
  const tree = await sysApi.menusTree();
  const navs = buildNavs(tree);
  return navs.length ? navs : fallbackNavs;
}
