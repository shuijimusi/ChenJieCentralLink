import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { primaryColor, themeState } from '../theme';

/** 登录页 / 激活页配色：与全局深浅色主题保持一致，外层底色两页共用。 */
export interface AuthPalette {
  dark: boolean;
  pageBg: string;
  cardBg: string;
  cardBorder: string;
  cardShadow: string;
  title: string;
  text: string;
  inputBg: string;
  inputBorder: string;
  primary: string;
}

/** 对应 React 版 theme/authTheme.ts 的 useAuthPalette。 */
export function useAuthPalette() {
  return computed<AuthPalette>(() => {
    const dark = themeState.mode === 'dark';
    return {
      dark,
      pageBg: dark ? '#0b0d12' : '#e6f6fe',
      cardBg: dark ? '#14171f' : '#ffffff',
      cardBorder: dark ? '1px solid rgba(255,255,255,0.08)' : 'none',
      cardShadow: dark ? '0 6px 24px rgba(0,0,0,0.45)' : '0 6px 24px rgba(21,74,148,0.06)',
      title: dark ? 'rgba(255,255,255,0.92)' : '#1a1a1a',
      text: dark ? 'rgba(255,255,255,0.65)' : 'rgba(26,26,26,0.65)',
      inputBg: dark ? 'rgba(255,255,255,0.06)' : '#fbfbfb',
      inputBorder: dark ? 'rgba(255,255,255,0.10)' : '#fbfbfb',
      primary: primaryColor.value,
    };
  });
}

/** 以 1120×560 为基准的等比缩放，上限 1.25，避免卡片在大屏上显得过肥。 */
export function useAuthScale(max = 1.25) {
  const calc = () => Math.min(window.innerWidth / 1120, window.innerHeight / 560, max);
  const scale = ref(calc());

  onMounted(() => {
    scale.value = calc();
    window.addEventListener('resize', calc);
  });
  onBeforeUnmount(() => window.removeEventListener('resize', calc));

  return computed(() => Math.max(scale.value, 0.55));
}

/** 给主题色加透明度，用于品牌图着色。 */
export function withAlpha(hex: string, alpha: number) {
  const value = hex.replace('#', '');
  const full = value.length === 3 ? value.split('').map((c) => c + c).join('') : value;
  const r = parseInt(full.slice(0, 2), 16) || 0;
  const g = parseInt(full.slice(2, 4), 16) || 0;
  const b = parseInt(full.slice(4, 6), 16) || 0;
  return `rgba(${r}, ${g}, ${b}, ${alpha})`;
}
