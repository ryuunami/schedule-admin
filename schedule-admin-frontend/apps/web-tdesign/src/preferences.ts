import { defineOverridesPreferences } from '@vben/preferences';

import { getRuntimeConfig } from '#/config/runtime';

const runtime = getRuntimeConfig();

const INLINE_AVATAR =
  'data:image/svg+xml;utf8,<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 64 64"><rect width="64" height="64" rx="32" fill="%230052d9"/><text x="50%25" y="54%25" dominant-baseline="middle" text-anchor="middle" fill="%23ffffff" font-family="sans-serif" font-size="26" font-weight="600">SA</text></svg>';

export const overridesPreferences = defineOverridesPreferences({
  app: {
    accessMode: 'frontend',
    defaultAvatar: INLINE_AVATAR,
    defaultHomePath: '/dashboard',
    enableRefreshToken: false,
    locale: 'zh-CN',
    name: runtime.title || 'Schedule Admin',
  },
  copyright: {
    companyName: 'Schedule Admin',
    companySiteLink: '',
    date: '2026',
    enable: true,
    icp: '',
    icpLink: '',
  },
  logo: {
    enable: true,
    source: '',
  },
  widget: {
    globalSearch: false,
    languageToggle: false,
    lockScreen: false,
    notification: false,
  },
});
