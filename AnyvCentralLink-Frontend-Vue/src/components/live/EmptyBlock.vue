<template>
  <div class="lp-empty">
    <div class="lp-emptyArt">
      <svg viewBox="0 0 104 74" fill="none" xmlns="http://www.w3.org/2000/svg">
        <ellipse cx="50" cy="66" rx="30" ry="4" fill="#F5F5F5" />
        <path
          d="M18 20a4 4 0 0 1 4-4h14l5 5h27a4 4 0 0 1 4 4v27a4 4 0 0 1-4 4H22a4 4 0 0 1-4-4V20Z"
          fill="#E8F3FF"
          stroke="#BBD9FB"
          stroke-width="1.4"
        />
        <path d="M18 28h52" stroke="#BBD9FB" stroke-width="1.2" />
        <circle cx="72" cy="48" r="12" fill="#F5F9FF" stroke="#7FB8F5" stroke-width="1.6" />
        <path d="M80.5 56.5 87 63" stroke="#7FB8F5" stroke-width="2.2" stroke-linecap="round" />
        <path d="M31 40h18M31 46h26" stroke="#CFE4FA" stroke-width="2" stroke-linecap="round" />
        <circle cx="90" cy="18" r="3" fill="#DCEEFF" />
      </svg>
    </div>
    <span>{{ text }}</span>
    <slot />
  </div>
</template>

<script setup lang="ts">
/** 空状态插图（对应 React 版 EmptyBlock）。 */
withDefaults(defineProps<{ text?: string }>(), { text: '暂无数据' });
</script>
