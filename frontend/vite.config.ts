import { defineConfig, loadEnv } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), 'GATEWAY_')
  const target = env.GATEWAY_TARGET || 'http://127.0.0.1:8090'
  const proxy = { '/api/': target, '/actuator/health': target }
  return {
    plugins: [react(), tailwindcss()], server: { proxy }, preview: { proxy },
    optimizeDeps: { include: ['firebase/firestore', 'firebase/storage'] },
  }
})
