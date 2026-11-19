import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { defineConfig } from 'vitest/config'

const rootDir = fileURLToPath(new URL('.', import.meta.url))

export default defineConfig({
  resolve: {
    alias: {
      '@': path.resolve(rootDir, 'src'),
      '@shared': path.resolve(rootDir, 'src/shared'),
      '@client': path.resolve(rootDir, 'src/client'),
      '@worker': path.resolve(rootDir, 'src/worker'),
    },
  },
  test: {
    environment: 'node',
  },
})
