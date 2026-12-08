import type { RequestClientOptions } from '@vben/request';

import {
  defaultResponseInterceptor,
  errorMessageResponseInterceptor,
  RequestClient,
} from '@vben/request';
import { useAccessStore } from '@vben/stores';

import { message } from '#/adapter/tdesign';
import { getRuntimeConfig } from '#/config/runtime';
import { useAuthStore } from '#/store';

let reAuthInProgress = false;

function createRequestClient(options?: RequestClientOptions) {
  const client = new RequestClient({
    ...options,
    baseURL: getRuntimeConfig().apiBaseUrl,
  });

  client.addRequestInterceptor({
    fulfilled: async (config) => {
      config.baseURL = getRuntimeConfig().apiBaseUrl;
      const accessStore = useAccessStore();
      if (accessStore.accessToken) {
        config.headers.Authorization = `Bearer ${accessStore.accessToken}`;
      }
      return config;
    },
  });

  client.addResponseInterceptor(
    defaultResponseInterceptor({
      codeField: 'code',
      dataField: 'data',
      successCode: 0,
    }),
  );

  client.addResponseInterceptor(
    errorMessageResponseInterceptor(async (msg: string, error) => {
      const status = error?.response?.status;
      const requestUrl = String(error?.config?.url ?? '');
      const requestPath = requestUrl.split('?')[0] ?? '';
      const isLoginRequest =
        requestPath === '/auth/login' || requestPath.endsWith('/auth/login');

      if (status === 401 && getRuntimeConfig().authEnabled && !isLoginRequest) {
        if (!reAuthInProgress) {
          reAuthInProgress = true;
          try {
            const authStore = useAuthStore();
            await authStore.logout(true);
          } finally {
            reAuthInProgress = false;
          }
        }
        return;
      }
      const responseData = error?.response?.data ?? {};
      const errorMessage = responseData?.message ?? responseData?.error ?? '';
      void message.error(errorMessage || msg || '请求失败');
    }),
  );

  return client;
}

export const requestClient = createRequestClient({
  responseReturn: 'data',
});

export const baseRequestClient = new RequestClient({
  baseURL: getRuntimeConfig().apiBaseUrl,
});
