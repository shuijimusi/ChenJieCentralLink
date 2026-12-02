import { computed, reactive } from 'vue';
import { theme as antTheme } from 'ant-design-vue';

/** 主题状态与 token：与 React 版 AppTheme.tsx / theme.ts 保持一致（spec50 样式不变）。 */

export type ThemeMode = 'light' | 'dark';
export type ThemeSkinKey = 'default' | 'orange' | 'red' | 'yellow' | 'green' | 'cyan' | 'purple';

export interface ThemeSkin {
  key: ThemeSkinKey;
  label: string;
  color: string;
}

export const THEME_SKINS: ThemeSkin[] = [
  { key: 'default', label: '默认蓝', color: '#0070f3' },
  { key: 'orange', label: '橙色', color: '#f97316' },
  { key: 'red', label: '红色', color: '#f43f5e' },
  { key: 'yellow', label: '黄色', color: '#f59e0b' },
  { key: 'green', label: '绿色', color: '#10b981' },
  { key: 'cyan', label: '青色', color: '#14b8a6' },
  { key: 'purple', label: '紫色', color: '#7c5cfc' },
];

const savedMode = localStorage.getItem('theme_dark') === 'true' ? 'dark' : 'light';
const savedSkin = localStorage.getItem('theme_skin') as ThemeSkinKey | null;

export const themeState = reactive({
  mode: savedMode as ThemeMode,
  skin: (THEME_SKINS.some((s) => s.key === savedSkin) ? savedSkin : 'default') as ThemeSkinKey,
});

const hexToRgb = (hex: string) => {
  const value = hex.replace('#', '');
  const full = value.length === 3 ? value.split('').map((c) => c + c).join('') : value;
  return {
    r: parseInt(full.slice(0, 2), 16),
    g: parseInt(full.slice(2, 4), 16),
    b: parseInt(full.slice(4, 6), 16),
  };
};

const mix = (hex: string, target: number, ratio: number) => {
  const { r, g, b } = hexToRgb(hex);
  const to = (v: number) => Math.round(v + (target - v) * ratio);
  return `rgb(${to(r)}, ${to(g)}, ${to(b)})`;
};

const lighten = (hex: string, ratio = 0.2) => mix(hex, 255, ratio);
const darken = (hex: string, ratio = 0.15) => mix(hex, 0, ratio);
const alpha = (hex: string, a: number) => {
  const { r, g, b } = hexToRgb(hex);
  return `rgba(${r}, ${g}, ${b}, ${a})`;
};

export const primaryColor = computed(
  () => THEME_SKINS.find((s) => s.key === themeState.skin)?.color ?? THEME_SKINS[0].color,
);

/** 把主题写到 html[data-theme]/[data-skin] 与根节点 CSS 变量，逻辑与 React 版一致 */
export function applyTheme() {
  const mode = themeState.mode;
  const skin = themeState.skin;
  const color = primaryColor.value;
  const root = document.documentElement;
  root.setAttribute('data-theme', mode);
  root.setAttribute('data-skin', skin);
  root.setAttribute('data-prefers-color-scheme', mode);

  const hover = mode === 'dark' ? lighten(color, 0.18) : lighten(color, 0.12);
  const active = mode === 'dark' ? darken(color, 0.18) : darken(color, 0.15);
  const skinBg: Record<ThemeSkinKey, string> = {
    default: '#e6f6ff',
    orange: '#fff1e7',
    red: '#ffeff1',
    yellow: '#fff9e6',
    green: '#e9f9f1',
    cyan: '#e6fffb',
    purple: '#f1edff',
  };
  const primaryBg = mode === 'dark' ? alpha(color, 0.2) : skinBg[skin];
  const primaryBgHover = mode === 'dark' ? alpha(color, 0.28) : alpha(color, 0.18);

  const vars: Record<string, string> = {
    '--lp-primary': color,
    '--lp-primary-bg': primaryBg,
    '--lp-primary-hover': hover,
    '--ant-color-primary': color,
    '--ant-color-primary-hover': hover,
    '--ant-color-primary-active': active,
    '--ant-color-primary-bg': primaryBg,
    '--ant-color-primary-bg-hover': primaryBgHover,
    '--ant-color-primary-border': alpha(color, 0.35),
    '--ant-color-primary-border-hover': alpha(color, 0.5),
    '--ant-color-primary-text': color,
    '--ant-color-primary-text-hover': hover,
    '--ant-color-primary-text-active': active,
    '--ant-color-link': color,
    '--ant-color-link-hover': hover,
    '--ant-color-link-active': active,
    '--tz-color-primary': color,
    '--tz-color-primary-hover': hover,
    '--tz-color-primary-active': active,
    '--tz-color-primary-bg': primaryBg,
    '--tz-color-primary-bg-hover': primaryBgHover,
    '--tz-color-text-link': color,
    '--ant-tz-color-primary': color,
    '--ant-tz-color-primary-hover': hover,
    '--ant-tz-color-primary-active': active,
    '--ant-tz-color-primary-bg': primaryBg,
    '--ant-tz-color-primary-bg-hover': primaryBgHover,
    '--ant-tz-color-text-link': color,
  };
  Object.entries(vars).forEach(([key, value]) => root.style.setProperty(key, value));

  localStorage.setItem('theme_dark', mode === 'dark' ? 'true' : 'false');
  localStorage.setItem('theme_skin', skin);
}

/** ant-design-vue 主题配置（对应 React 版 ConfigProvider） */
export const themeConfig = computed(() => {
  const dark = themeState.mode === 'dark';
  const color = primaryColor.value;
  const neutral = dark
    ? {
        colorBgLayout: '#0B0D12',
        colorBgContainer: '#14171F',
        colorBgElevated: '#1B1F2A',
        colorText: 'rgba(255,255,255,0.92)',
        colorTextSecondary: 'rgba(255,255,255,0.75)',
        colorTextTertiary: 'rgba(255,255,255,0.55)',
        colorTextQuaternary: 'rgba(255,255,255,0.35)',
        colorBorder: 'rgba(255,255,255,0.16)',
        colorBorderSecondary: 'rgba(255,255,255,0.08)',
        colorFillAlter: 'rgba(255,255,255,0.04)',
      }
    : {};
  return {
    algorithm: dark ? antTheme.darkAlgorithm : antTheme.defaultAlgorithm,
    token: {
      colorPrimary: color,
      colorInfo: '#3b82f6',
      colorLink: color,
      colorSuccess: '#10b981',
      colorWarning: '#f59e0b',
      colorError: '#f43f5e',
      borderRadius: 4,
      borderRadiusLG: 8,
      colorBgLayout: '#f5f5f5',
      colorBgContainer: '#ffffff',
      colorBorder: 'rgba(26, 26, 26, 0.15)',
      colorBorderSecondary: 'rgba(26, 26, 26, 0.08)',
      colorText: 'rgba(26, 26, 26, 0.88)',
      colorTextSecondary: 'rgba(26, 26, 26, 0.8)',
      colorTextTertiary: 'rgba(26, 26, 26, 0.6)',
      colorTextQuaternary: 'rgba(26, 26, 26, 0.4)',
      colorFillAlter: 'rgba(26, 26, 26, 0.02)',
      controlHeight: 32,
      controlHeightSM: 26,
      fontSize: 13,
      fontFamily:
        'Inter, "Noto Sans SC", "PingFang SC", "Microsoft YaHei", system-ui, -apple-system, sans-serif',
      boxShadow: '0 1px 2px rgba(15, 23, 42, 0.05)',
      boxShadowSecondary: '0 6px 16px rgba(0, 0, 0, 0.08)',
      ...neutral,
    },
    components: {
      Layout: {
        headerHeight: 48,
        headerPadding: 0,
        headerBg: dark ? '#14171F' : '#FFFFFF',
        siderBg: dark ? '#14171F' : '#ffffff',
        bodyBg: dark ? '#0B0D12' : '#ffffff',
      },
      Menu: {
        itemBg: dark ? '#14171F' : '#ffffff',
        itemSelectedBg: alpha(color, dark ? 0.2 : 0.1),
        itemSelectedColor: color,
        itemHoverBg: dark ? 'rgba(255,255,255,0.06)' : 'rgba(0,0,0,0.04)',
        itemHeight: 32,
        itemMarginInline: 12,
        itemBorderRadius: 4,
        iconSize: 18,
        collapsedIconSize: 18,
        groupTitleColor: dark ? 'rgba(255,255,255,0.55)' : 'rgba(26,26,26,0.6)',
        groupTitleFontSize: 12,
        groupTitleLineHeight: '14px',
        fontSize: 14,
      },
      Table: {
        headerBg: dark ? '#1B1F2A' : '#fafafa',
        headerColor: dark ? 'rgba(255,255,255,0.75)' : 'rgba(26,26,26,0.8)',
        headerSplitColor: 'transparent',
        rowHoverBg: dark ? '#1B1F2A' : '#fafafa',
        borderColor: dark ? 'rgba(255,255,255,0.08)' : '#f0f0f0',
        cellPaddingBlock: 11,
        cellPaddingInline: 12,
        headerBorderRadius: 0,
        fontSize: 13,
      },
      Card: { borderRadiusLG: 8 },
      Button: {
        primaryShadow: 'none',
        defaultShadow: 'none',
        defaultBorderColor: dark ? 'rgba(255,255,255,0.16)' : 'rgba(26,26,26,0.15)',
        defaultColor: dark ? 'rgba(255,255,255,0.92)' : 'rgba(26,26,26,0.88)',
        fontWeight: 400,
      },
      Tabs: {
        itemSelectedColor: color,
        inkBarColor: color,
        itemColor: dark ? 'rgba(255,255,255,0.75)' : 'rgba(26,26,26,0.8)',
        horizontalItemGutter: 24,
        titleFontSize: 13,
      },
      Segmented: {
        itemSelectedBg: dark ? '#1B1F2A' : '#ffffff',
        trackBg: dark ? '#14171F' : '#ffffff',
        itemSelectedColor: dark ? 'rgba(255,255,255,0.92)' : 'rgba(26,26,26,0.88)',
        itemColor: dark ? 'rgba(255,255,255,0.75)' : 'rgba(26,26,26,0.8)',
      },
      Switch: { colorPrimary: color, colorPrimaryHover: lighten(color, 0.12) },
      Select: { optionSelectedBg: alpha(color, dark ? 0.25 : 0.1) },
      Empty: { colorTextDescription: dark ? 'rgba(255,255,255,0.45)' : 'rgba(26,26,26,0.45)' },
    },
  };
});

export function setMode(mode: ThemeMode) {
  themeState.mode = mode;
  applyTheme();
}

export function setSkin(skin: ThemeSkinKey) {
  themeState.skin = skin;
  applyTheme();
}
