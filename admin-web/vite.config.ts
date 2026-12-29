import { defineConfig } from 'vitest/config'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  base: process.env.VITE_BASE_PATH || '/',
  plugins: [vue()],
  server: {
    port: 5173,
    proxy: {
      '/api': { target: process.env.VITE_PROXY_TARGET || 'http://127.0.0.1:8080', changeOrigin: true },
    },
  },
  build: {
    rollupOptions: { output: { manualChunks: { 'vue-core': ['vue', 'vue-router', 'pinia'] } } },
  },
  test: { pool: 'threads', poolOptions: { threads: { singleThread: true } } },
})
