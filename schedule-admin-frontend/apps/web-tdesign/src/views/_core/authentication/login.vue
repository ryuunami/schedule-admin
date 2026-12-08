<script lang="ts" setup>
import type { VbenFormSchema } from '@vben/common-ui';

import { computed } from 'vue';

import { AuthenticationLogin, z } from '@vben/common-ui';

import { useAuthStore } from '#/store';

defineOptions({ name: 'Login' });

const authStore = useAuthStore();

const formSchema = computed((): VbenFormSchema[] => {
  return [
    {
      component: 'VbenInput',
      componentProps: {
        placeholder: '请输入后端配置的 AccessKey',
      },
      fieldName: 'accessKey',
      label: 'AccessKey',
      rules: z.string().min(1, { message: '请输入 AccessKey' }),
    },
    {
      component: 'VbenInputPassword',
      componentProps: {
        placeholder: '请输入后端配置的 SecretKey',
      },
      fieldName: 'secretKey',
      label: 'SecretKey',
      rules: z.string().min(1, { message: '请输入 SecretKey' }),
    },
  ];
});
</script>

<template>
  <AuthenticationLogin
    :form-schema="formSchema"
    :loading="authStore.loginLoading"
    :show-code-login="false"
    :show-forget-password="false"
    :show-qrcode-login="false"
    :show-register="false"
    :show-remember-me="false"
    :show-third-party-login="false"
    sub-title="请输入 schedule-admin.auth 配置的 AccessKey 与 SecretKey"
    title="欢迎使用 Schedule Admin"
    @submit="authStore.authLogin"
  />
</template>
