import { defineConfig } from '@playwright/test'

// Takes the README's website screenshots (npm run screenshots), from this checkout's own dev server on a port of its
// own, so a dev server already running on 5173 (perhaps another checkout's) isn't used.
export default defineConfig({
  testDir: '.',
  reporter: 'list',
  use: {
    baseURL: 'http://localhost:5174',
    browserName: 'chromium',
    viewport: { width: 1280, height: 800 },
  },
  webServer: {
    command: 'npm run dev -- --port 5174 --strictPort',
    cwd: '..',
    url: 'http://localhost:5174',
  },
})
