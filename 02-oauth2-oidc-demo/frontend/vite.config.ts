import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

export default defineConfig({
  plugins: [react()],
  server: {
    // 127.0.0.1 rather than localhost: it is the loopback form recommended for native and browser
    // OAuth clients, and it is what the provider has registered as a redirect URI.
    host: '127.0.0.1',
    port: 5174,
  },
})
