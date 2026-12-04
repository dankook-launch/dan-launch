import { mergeConfig } from 'vite';
import base from '../vite.config';
export default mergeConfig(base, { server: { proxy: { '/api': { target: process.env.E2E_BACKEND_URL ?? 'http://localhost:8080', changeOrigin: false } } } });
