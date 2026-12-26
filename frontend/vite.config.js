import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// Use the local development instance when running, otherwise the Spring default.
async function backend() {
  if (process.env.API_TARGET) return process.env.API_TARGET
  const local = 'http://127.0.0.1:8088'
  try {
    const health = await fetch(local + '/api/health', { signal: AbortSignal.timeout(1000) })
    if (health.ok && (await health.json()).status === 'ok') return local
  } catch {
    // The optional development instance isn't running.
  }
  return 'http://127.0.0.1:8080'
}

export default defineConfig(async ({ command }) => {
  const config = { plugins: [react()] }
  if (command === 'serve' && !process.env.VITEST) {
    const target = await backend()
    const proxy = { '/api': { target, changeOrigin: true }, '/ws': { target, ws: true, changeOrigin: true } }
    config.server = config.preview = { port: 5173, strictPort: true, proxy }
    console.log('Krikbuzz backend →', target)
  }
  return config
})
