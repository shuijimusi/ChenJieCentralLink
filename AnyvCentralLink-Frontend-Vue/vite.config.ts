import { defineConfig } from 'vite';
import vue from '@vitejs/plugin-vue';
import autoImport from 'unplugin-auto-import/vite';
import setupExtend from 'unplugin-vue-setup-extend-plus/vite';
import { createSvgIconsPlugin } from 'vite-plugin-svg-icons';
import { fileURLToPath, URL } from 'node:url';
import path from 'node:path';

export default defineConfig({
  plugins: [
    vue(),
    // 若依页面大量使用 ref/reactive/getCurrentInstance 等未显式 import 的写法
    autoImport({ imports: ['vue', 'vue-router', 'pinia'], dts: false }),
    setupExtend({}),
    createSvgIconsPlugin({
      iconDirs: [path.resolve(process.cwd(), 'src/ruoyi/assets/icons/svg')],
      symbolId: 'icon-[dir]-[name]',
    }),
  ],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
      '@ruoyi': fileURLToPath(new URL('./src/ruoyi', import.meta.url)),
      '@csharp': fileURLToPath(new URL('./src/csharp', import.meta.url)),
    },
    extensions: ['.mjs', '.js', '.ts', '.jsx', '.tsx', '.json', '.vue'],
  },
  server: {
    // spec150：允许局域网/内网穿透域名访问本地开发服务（不加会被 Vite 的 Host 校验拦截为 403）
    host: '0.0.0.0',
    port: 5181,
    strictPort: true,
    allowedHosts: true,
    proxy: {
      // spec150：本地开发前端 5181 / 后端 5182，前端热更新，后端变更才重启
      // 注意：必须用正则/带斜杠前缀，避免 '/app-publish' 把前端路由 '/app-publish-manage'、
      // '/mcp' 把 '/mcp-manage' 一并代理到后端导致 404。
      '^/api/': 'http://127.0.0.1:5182',
      '^/mcp$': 'http://127.0.0.1:5182',
      '^/mcp/': 'http://127.0.0.1:5182',
      '^/publish/': 'http://127.0.0.1:5182',
      '^/app-publish/': 'http://127.0.0.1:5182',
      '^/legacy/': 'http://127.0.0.1:5182',
      '^/download$': 'http://127.0.0.1:5182',
      '^/download/': 'http://127.0.0.1:5182',
      // 若依接口：后端去掉 /dev-api 前缀后按 /system、/monitor 等原生路径提供
      '^/dev-api/': {
        target: 'http://127.0.0.1:5182',
        changeOrigin: true,
        rewrite: (p) => p.replace(/^\/dev-api/, ''),
      },
    },
  },
  build: {
    outDir: 'dist',
    chunkSizeWarningLimit: 1200,
    rollupOptions: {
      output: {
        // spec110：把体积大、变更少的第三方库拆成独立 chunk，首屏只下载用得上的部分
        manualChunks: {
          vue: ['vue', 'vue-router', 'pinia', '@vueuse/core'],
          antd: ['ant-design-vue', '@ant-design/icons-vue'],
          element: ['element-plus', '@element-plus/icons-vue'],
          echarts: ['echarts'],
          flow: ['@antv/x6'],
          editor: [
            'md-editor-v3',
            '@vueup/vue-quill',
            'codemirror',
            '@codemirror/state',
            '@codemirror/view',
            '@codemirror/lang-javascript',
          ],
        },
      },
    },
  },
});
