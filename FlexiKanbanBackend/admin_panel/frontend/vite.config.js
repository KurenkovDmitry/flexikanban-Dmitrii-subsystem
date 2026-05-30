import { defineConfig, loadEnv } from 'vite';
import react from '@vitejs/plugin-react';
export default defineConfig(function (_a) {
    var mode = _a.mode;
    var env = loadEnv(mode, '.', '');
    return {
        base: env.VITE_APP_BASE || '/admin/app/',
        plugins: [react()],
        server: {
            host: '0.0.0.0',
            port: 5173,
        },
    };
});
