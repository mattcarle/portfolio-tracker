import { readFileSync } from 'node:fs';
import { defineConfig, loadEnv } from 'vite';
import react from '@vitejs/plugin-react';

const backend = 'https://localhost:8083';

// Self-signed dev certificate (see ../certs, generated once; git-ignored). Shared with the backend.
// Only read for the dev server - the certs don't exist inside the Docker image build.
const devHttps = () => ({
  key: readFileSync('../certs/localhost-key.pem'),
  cert: readFileSync('../certs/localhost-cert.pem'),
});

export default defineConfig(({ mode, command }) => {
  const env = loadEnv(mode, process.cwd(), '');

  // Deployed, the app is served at https://<domain>/portfolio-tracker/ behind the shared
  // carle7-edge proxy (see frontend/Caddyfile), not the site root, so every built asset reference
  // needs this prefix. Keep in sync with frontend/Dockerfile's APP_BASE_PATH and the Caddyfile.
  const basePath = env.APP_BASE_PATH || '/portfolio-tracker/';
  const apiPathPrefix = basePath.replace(/\/$/, '');

  return {
    base: basePath,
    plugins: [react()],
    server: {
      port: 5176,
      strictPort: true,
      // listen on every network interface, not just localhost, so the dev server can be reached on the LAN
      host: true,
      https: command === 'serve' ? devHttps() : undefined,
      // The frontend calls <basePath>/api/... in dev too (as deployed); the backend itself is
      // mapped at bare /api, so the prefix is stripped. secure:false: self-signed dev certificate.
      proxy: {
        [`${apiPathPrefix}/api`]: {
          target: backend,
          secure: false,
          rewrite: (path: string) => path.replace(new RegExp(`^${apiPathPrefix}`), ''),
        },
      },
    },
  };
});
