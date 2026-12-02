<template>
  <div class="lp-pageShell">
    <section class="lp-card">
      <header class="lp-pageHeader">
        <div class="lp-titleWrap">
          <h1 class="lp-pageTitle">{{ title }}</h1>
          <div v-if="subtitle" class="lp-subtitle">{{ subtitle }}</div>
        </div>
        <div v-if="$slots.actions" class="lp-actions">
          <slot name="actions" />
        </div>
      </header>
      <div class="lp-body">
        <slot />
      </div>
    </section>
  </div>
</template>

<script setup lang="ts">
/** 页面壳：与 React 版 LiveUI.PageShell 的 DOM 结构、类名保持一致。 */
defineProps<{ title: string; subtitle?: string }>();
</script>
