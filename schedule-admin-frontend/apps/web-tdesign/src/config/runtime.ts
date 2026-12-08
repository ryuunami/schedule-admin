export interface ScheduleAdminRuntimeConfig {
  apiBaseUrl: string;
  uiBasePath: string;
  authEnabled: boolean;
  title: string;
  version: string;
}

declare global {
  interface Window {
    __SCHEDULE_ADMIN_CONFIG__?: Partial<ScheduleAdminRuntimeConfig>;
  }
}

const defaultConfig: ScheduleAdminRuntimeConfig = {
  apiBaseUrl: import.meta.env.VITE_GLOB_API_URL || './api',
  uiBasePath: '/schedule-admin',
  authEnabled: true,
  title: import.meta.env.VITE_APP_TITLE || 'Schedule Admin',
  version: '0.0.1',
};

let cachedConfig: ScheduleAdminRuntimeConfig | null = null;

export function getRuntimeConfig(): ScheduleAdminRuntimeConfig {
  if (cachedConfig) {
    return cachedConfig;
  }
  const injected = window.__SCHEDULE_ADMIN_CONFIG__ ?? {};
  cachedConfig = {
    apiBaseUrl: injected.apiBaseUrl || defaultConfig.apiBaseUrl,
    uiBasePath: injected.uiBasePath || defaultConfig.uiBasePath,
    authEnabled:
      typeof injected.authEnabled === 'boolean'
        ? injected.authEnabled
        : defaultConfig.authEnabled,
    title: injected.title || defaultConfig.title,
    version: injected.version || defaultConfig.version,
  };
  return cachedConfig;
}

export function patchRuntimeConfig(
  patch: Partial<ScheduleAdminRuntimeConfig>,
): ScheduleAdminRuntimeConfig {
  const current = getRuntimeConfig();
  cachedConfig = {
    ...current,
    ...patch,
  };
  return cachedConfig;
}
