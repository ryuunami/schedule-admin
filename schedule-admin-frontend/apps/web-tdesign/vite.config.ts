import { defineConfig, viteCssLayerPlugin } from '@vben/vite-config';

export default defineConfig(async () => {
  return {
    application: {},
    vite: {
      plugins: [
        // tdesign 的 css 包进 @layer td，使 Tailwind 工具类可覆盖组件样式
        viteCssLayerPlugin({
          layerName: 'td',
          packageName: 'tdesign-vue-next',
        }),
      ],
      server: {
        proxy: {
          '/schedule-admin/api': {
            changeOrigin: true,
            target: 'http://127.0.0.1:8080',
          },
          '/runtime-config.js': {
            changeOrigin: true,
            rewrite: () => '/schedule-admin/runtime-config.js',
            target: 'http://127.0.0.1:8080',
          },
        },
      },
    },
  };
});
