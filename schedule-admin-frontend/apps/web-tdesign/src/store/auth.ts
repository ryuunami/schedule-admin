import type { Recordable, UserInfo } from '@vben/types';

import { ref } from 'vue';
import { useRouter } from 'vue-router';

import { LOGIN_PATH } from '@vben/constants';
import { preferences } from '@vben/preferences';
import { resetAllStores, useAccessStore, useUserStore } from '@vben/stores';

import { defineStore } from 'pinia';

import { notification } from '#/adapter/tdesign';
import { fetchCurrentUserApi, scheduleLoginApi } from '#/api/schedule';
import { getRuntimeConfig } from '#/config/runtime';

export const useAuthStore = defineStore('auth', () => {
  const accessStore = useAccessStore();
  const userStore = useUserStore();
  const router = useRouter();

  const loginLoading = ref(false);

  function buildUserInfo(accessKey: string): UserInfo {
    return {
      avatar: '',
      desc: '定时调度管理员',
      homePath: '/dashboard',
      realName: accessKey || 'Admin',
      roles: ['admin'],
      token: accessStore.accessToken || '',
      userId: accessKey || 'admin',
      username: accessKey || 'admin',
    };
  }

  async function authLogin(
    params: Recordable<any>,
    onSuccess?: () => Promise<void> | void,
  ) {
    let userInfo: null | UserInfo = null;
    try {
      loginLoading.value = true;
      const resp = await scheduleLoginApi({
        accessKey: String(params.accessKey ?? '').trim(),
        secretKey: String(params.secretKey ?? '').trim(),
      });

      const token = resp.token || 'anonymous';
      accessStore.setAccessToken(token);
      userInfo = buildUserInfo(resp.accessKey);
      userStore.setUserInfo(userInfo);
      accessStore.setAccessCodes(['*']);

      if (accessStore.loginExpired) {
        accessStore.setLoginExpired(false);
      } else if (onSuccess) {
        await onSuccess();
      } else {
        await router.push(userInfo.homePath || preferences.app.defaultHomePath);
      }

      void notification.success({
        content: `欢迎回来，${userInfo.realName}`,
        duration: 2500,
        title: '登录成功',
      });
    } catch {
      // 错误提示已由请求拦截器统一弹出，此处吞掉异常避免控制台未捕获 Promise 报错
    } finally {
      loginLoading.value = false;
    }

    return { userInfo };
  }

  async function fetchUserInfo() {
    if (!getRuntimeConfig().authEnabled) {
      const info = buildUserInfo('anonymous');
      userStore.setUserInfo(info);
      return info;
    }
    const me = await fetchCurrentUserApi();
    const info = buildUserInfo(me.accessKey);
    userStore.setUserInfo(info);
    return info;
  }

  async function logout(redirect: boolean = true) {
    resetAllStores();
    accessStore.setLoginExpired(false);

    if (!getRuntimeConfig().authEnabled) {
      await router.replace('/dashboard');
      return;
    }

    const currentRoute = router.currentRoute.value;
    const alreadyOnLogin = currentRoute.path === LOGIN_PATH;

    await router.replace({
      path: LOGIN_PATH,
      query:
        redirect && !alreadyOnLogin
          ? { redirect: encodeURIComponent(currentRoute.fullPath) }
          : {},
    });
  }

  function $reset() {
    loginLoading.value = false;
  }

  return {
    $reset,
    authLogin,
    fetchUserInfo,
    loginLoading,
    logout,
  };
});
