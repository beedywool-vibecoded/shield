import { fileURLToPath, URL } from 'node:url';
import { defineConfig } from 'vite';
import vue from '@vitejs/plugin-vue';
import { kitPlugin } from '@beedywool/kit/vite';

// The web part of the Capacitor app: built into dist/, which `npx cap sync android` copies into the
// APK. No server and no service worker (main.ts installs the kit with `pwa: false`).
export default defineConfig({
    plugins: [vue(), kitPlugin()],
    resolve: { alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) } },
    build: { target: 'es2022' },
});
