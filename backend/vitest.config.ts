import path from 'node:path';
import { defineConfig } from 'vitest/config';

export default defineConfig({
  resolve: {
    alias: {
      '@backend': path.resolve(__dirname, '.'),
      '@contracts': path.resolve(__dirname, '../contracts'),
    },
  },
  test: {
    environment: 'node',
    include: ['tests/**/*.test.ts', '../supabase/tests/**/*.test.ts'],
    globals: false,
  },
});
