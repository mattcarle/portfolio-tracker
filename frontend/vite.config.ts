import { readFileSync } from 'node:fs';
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

const backend = 'https://localhost:8080';

// Self-signed dev certificate (see ../certs, generated once; git-ignored). Shared with the backend.
const https = {
  key: readFileSync('../certs/localhost-key.pem'),
  cert: readFileSync('../certs/localhost-cert.pem'),
};

// secure:false because the backend's dev certificate is self-signed.
const proxied = { target: backend, secure: false };

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    https,
    // Proxy API calls so the browser sees a single origin (session + CSRF cookies just work).
    proxy: {
      '/api': proxied,
      '/v3': proxied,
      '/swagger-ui': proxied,
      '/swagger-ui.html': proxied,
    },
  },
  build: {
    // Build straight into Spring Boot's static resources so `mvn package` bundles the UI.
    outDir: '../src/main/resources/static',
    emptyOutDir: true,
  },
});
