import { defineConfig } from 'vite';
import { env } from 'node:process';
import react from '@vitejs/plugin-react';

export default defineConfig({
  plugins: [react()],
  server: { proxy: { '/api': env.BACKEND_PROXY || 'http://localhost:8080' } },
});
