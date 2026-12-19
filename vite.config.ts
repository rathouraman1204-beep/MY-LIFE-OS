import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import tailwindcss from '@tailwindcss/vite';
import path from 'path';

export default defineConfig({
  plugins: [react(), tailwindcss()],
  resolve: {
    alias: {
      '@': path.resolve(__dirname, './src'),
    },
  },
  build: {
    rollupOptions: {
      input: process.env.VITE_DIRECT_ANDROID === '1'
        ? { main: path.resolve(__dirname,'index.html'), quick: path.resolve(__dirname,'quick.html') }
        : path.resolve(__dirname,'index.html'),
      output: {
        manualChunks: {
          'react-vendor': ['react', 'react-dom', 'react-router-dom'],
          'charts-vendor': ['recharts'],
          'motion-vendor': ['framer-motion'],
          'db-vendor': ['dexie', 'dexie-react-hooks', 'zod', 'zustand'],
          'supabase-vendor': ['@supabase/supabase-js'],
        },
      },
    },
  },
});
