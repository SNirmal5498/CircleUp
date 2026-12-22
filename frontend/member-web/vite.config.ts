import { defineConfig, loadEnv } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '');
  const defaultTarget = env.VITE_DEV_PROXY_TARGET || 'http://localhost:8085';
  const authTarget = env.VITE_AUTH_PROXY_TARGET || defaultTarget;
  const userTarget = env.VITE_USER_PROXY_TARGET || defaultTarget;
  const groupTarget = env.VITE_GROUP_PROXY_TARGET || defaultTarget;

  return {
    plugins: [react()],
    server: {
      host: '0.0.0.0',
      port: 5173,
      strictPort: true,

      allowedHosts: [
        'iqpum-110-172-151-105.free.pinggy.net',
      ],

      proxy: {
        '/api/auth': {
          target: authTarget,
          changeOrigin: true,
        },
        '/api/users': {
          target: userTarget,
          changeOrigin: true,
        },
        '/api/groups': {
          target: groupTarget,
          changeOrigin: true,
        },
        '/api/invitations': {
          target: groupTarget,
          changeOrigin: true,
        },
        '/api': {
          target: defaultTarget,
          changeOrigin: true,
        },
      },
    },
  };
});