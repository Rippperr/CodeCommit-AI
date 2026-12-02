import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: { host: 'localhost', port: 5173, strictPort: true },
  preview: { host: 'localhost', strictPort: true },
  build: { target: ['chrome111', 'edge111', 'firefox128', 'safari16.4', 'ios16.4'] },
})
