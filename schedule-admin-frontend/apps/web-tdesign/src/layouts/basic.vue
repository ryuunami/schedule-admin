<script lang="ts" setup>
import { computed } from 'vue';

import { BasicLayout, UserDropdown } from '@vben/layouts';
import { preferences } from '@vben/preferences';
import { useUserStore } from '@vben/stores';

import { getRuntimeConfig } from '#/config/runtime';
import { useAuthStore } from '#/store';

const userStore = useUserStore();
const authStore = useAuthStore();
const runtime = getRuntimeConfig();

const avatar = computed(() => {
  return userStore.userInfo?.avatar || preferences.app.defaultAvatar;
});

const displayName = computed(() => {
  return userStore.userInfo?.realName || 'Admin';
});

async function handleLogout() {
  await authStore.logout(false);
}
</script>

<template>
  <BasicLayout
    :avatar="avatar"
    :text="displayName"
    @clear-preferences-and-logout="handleLogout"
    @logout="handleLogout"
  >
    <template #user-dropdown>
      <UserDropdown
        :avatar="avatar"
        :description="runtime.authEnabled ? 'AK/SK 认证已启用' : '免鉴权模式'"
        :menus="[]"
        :tag-text="`v${runtime.version}`"
        :text="displayName"
        @clear-preferences-and-logout="handleLogout"
        @logout="handleLogout"
      />
    </template>
  </BasicLayout>
</template>
