<script lang="ts" setup>
import type { PrimaryTableCol } from 'tdesign-vue-next';

import type {
  AlertChannel,
  AlertChannelRequest,
  AlertChannelType,
} from '#/api/schedule';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button as TButton,
  Card as TCard,
  Checkbox as TCheckbox,
  Drawer as TDrawer,
  Form as TForm,
  FormItem as TFormItem,
  Input as TInput,
  InputNumber as TInputNumber,
  Option as TOption,
  Popconfirm as TPopconfirm,
  Select as TSelect,
  Space as TSpace,
  Switch as TSwitch,
  Table as TTable,
  Tag as TTag,
} from 'tdesign-vue-next';

import { message } from '#/adapter/tdesign';
import {
  createAlertChannelApi,
  deleteAlertChannelApi,
  fetchAlertChannelsApi,
  testAlertChannelApi,
  updateAlertChannelApi,
} from '#/api/schedule';

defineOptions({ name: 'ScheduleAlerts' });

const loading = ref(false);
const channels = ref<AlertChannel[]>([]);
const testingId = ref<null | string>(null);

const drawerVisible = ref(false);
const drawerMode = ref<'create' | 'edit'>('create');
const submitLoading = ref(false);
const editingChannelId = ref('');

const form = reactive<{
  atAll: boolean;
  atMobiles: string;
  channelName: string;
  channelType: AlertChannelType;
  cooldownMinutes: number;
  defaultChannel: boolean;
  enabled: boolean;
  notifyOnDead: boolean;
  notifyOnFailure: boolean;
  notifyOnRecovery: boolean;
  notifyOnSuccess: boolean;
  secret: string;
  webhookUrl: string;
}>({
  atAll: false,
  atMobiles: '',
  channelName: '',
  channelType: 'DINGTALK',
  cooldownMinutes: 10,
  defaultChannel: true,
  enabled: true,
  notifyOnDead: true,
  notifyOnFailure: true,
  notifyOnRecovery: true,
  notifyOnSuccess: false,
  secret: '',
  webhookUrl: '',
});

const columns: PrimaryTableCol[] = [
  { colKey: 'channelName', minWidth: 170, title: '通道名称' },
  { colKey: 'channelType', title: '类型', width: 120 },
  { colKey: 'webhookUrl', ellipsis: true, minWidth: 230, title: 'Webhook 地址' },
  { colKey: 'events', minWidth: 210, title: '订阅事件' },
  { colKey: 'cooldownMinutes', title: '冷却防风暴', width: 110 },
  { colKey: 'enabled', title: '状态', width: 90 },
  { colKey: 'actions', fixed: 'right', title: '操作', width: 205 },
];

async function loadChannels() {
  loading.value = true;
  try {
    channels.value = await fetchAlertChannelsApi();
  } finally {
    loading.value = false;
  }
}

function openCreate() {
  drawerMode.value = 'create';
  editingChannelId.value = '';
  form.channelName = '';
  form.channelType = 'DINGTALK';
  form.webhookUrl = '';
  form.secret = '';
  form.atMobiles = '';
  form.atAll = false;
  form.enabled = true;
  form.defaultChannel = true;
  form.cooldownMinutes = 10;
  form.notifyOnFailure = true;
  form.notifyOnDead = true;
  form.notifyOnRecovery = true;
  form.notifyOnSuccess = false;
  drawerVisible.value = true;
}

function openEdit(row: AlertChannel) {
  drawerMode.value = 'edit';
  editingChannelId.value = row.channelId;
  form.channelName = row.channelName;
  form.channelType = row.channelType;
  form.webhookUrl = row.webhookUrl;
  form.secret = row.secret || '';
  form.atMobiles = row.atMobiles || '';
  form.atAll = row.atAll;
  form.enabled = row.enabled;
  form.defaultChannel = row.defaultChannel;
  form.cooldownMinutes = row.cooldownMinutes;
  form.notifyOnFailure = row.notifyOnFailure;
  form.notifyOnDead = row.notifyOnDead;
  form.notifyOnRecovery = row.notifyOnRecovery;
  form.notifyOnSuccess = row.notifyOnSuccess;
  drawerVisible.value = true;
}

async function submitForm() {
  if (!form.channelName.trim()) {
    void message.warning('请输入通道名称');
    return;
  }
  if (!form.webhookUrl.trim()) {
    void message.warning('请输入 Webhook 地址');
    return;
  }

  const payload: AlertChannelRequest = {
    atAll: form.atAll,
    atMobiles: form.atMobiles.trim() || undefined,
    channelName: form.channelName.trim(),
    channelType: form.channelType,
    cooldownMinutes: form.cooldownMinutes,
    defaultChannel: form.defaultChannel,
    enabled: form.enabled,
    notifyOnDead: form.notifyOnDead,
    notifyOnFailure: form.notifyOnFailure,
    notifyOnRecovery: form.notifyOnRecovery,
    notifyOnSuccess: form.notifyOnSuccess,
    secret: form.secret.trim() || undefined,
    webhookUrl: form.webhookUrl.trim(),
  };

  submitLoading.value = true;
  try {
    if (drawerMode.value === 'create') {
      await createAlertChannelApi(payload);
      void message.success('告警通道创建成功');
    } else {
      await updateAlertChannelApi(editingChannelId.value, payload);
      void message.success('告警通道已更新');
    }
    drawerVisible.value = false;
    await loadChannels();
  } finally {
    submitLoading.value = false;
  }
}

async function handleTest(row: AlertChannel) {
  testingId.value = row.channelId;
  try {
    await testAlertChannelApi(row.channelId);
    void message.success(`测试消息已推送至 [${row.channelName}]`);
  } finally {
    testingId.value = null;
  }
}

async function handleDelete(row: AlertChannel) {
  await deleteAlertChannelApi(row.channelId);
  void message.success(`已删除告警通道 [${row.channelName}]`);
  await loadChannels();
}

onMounted(() => {
  void loadChannels();
});
</script>

<template>
  <Page
    description="管理钉钉群自定义机器人与通用 Webhook 预警通道，支持加签验签、冷却防风暴及一键测试推送"
    title="告警通道"
  >
    <template #extra>
      <TSpace>
        <TButton theme="default" variant="outline" @click="loadChannels">
          刷新
        </TButton>
        <TButton theme="primary" @click="openCreate">新增告警通道</TButton>
      </TSpace>
    </template>

    <TCard :bordered="true">
      <TTable
        :columns="columns"
        :data="channels"
        :loading="loading"
        empty="尚未配置告警通道，点击右上角「新增告警通道」或在 application.yml 中配置默认钉钉 Webhook"
        hover
        row-key="channelId"
        size="medium"
      >
        <template #channelName="{ row }">
          <div class="flex items-center gap-1.5">
            <span class="font-medium">{{ row.channelName }}</span>
            <TTag
              v-if="row.defaultChannel"
              size="small"
              theme="primary"
              variant="light"
            >
              默认
            </TTag>
            <TTag
              v-if="row.readOnly"
              size="small"
              theme="warning"
              variant="outline"
            >
              YML 只读
            </TTag>
          </div>
          <div class="font-mono text-xs text-gray-400">{{ row.channelId }}</div>
        </template>

        <template #channelType="{ row }">
          <TTag
            :theme="row.channelType === 'DINGTALK' ? 'primary' : 'default'"
            size="small"
            variant="light"
          >
            {{ row.channelType === 'DINGTALK' ? '钉钉机器人' : '通用 Webhook' }}
          </TTag>
        </template>

        <template #events="{ row }">
          <TSpace size="small">
            <TTag v-if="row.notifyOnFailure" size="small" theme="danger" variant="light">
              失败
            </TTag>
            <TTag v-if="row.notifyOnDead" size="small" theme="warning" variant="light">
              死任务
            </TTag>
            <TTag v-if="row.notifyOnRecovery" size="small" theme="success" variant="light">
              恢复
            </TTag>
            <TTag v-if="row.notifyOnSuccess" size="small" theme="primary" variant="light">
              成功
            </TTag>
          </TSpace>
        </template>

        <template #cooldownMinutes="{ row }">
          {{ row.cooldownMinutes }} 分钟
        </template>

        <template #enabled="{ row }">
          <TTag
            :theme="row.enabled ? 'success' : 'default'"
            size="small"
            variant="light"
          >
            {{ row.enabled ? '已启用' : '已停用' }}
          </TTag>
        </template>

        <template #actions="{ row }">
          <TSpace size="small">
            <TButton
              :loading="testingId === row.channelId"
              size="small"
              theme="primary"
              variant="text"
              @click="handleTest(row)"
            >
              测试推送
            </TButton>
            <TButton
              :disabled="row.readOnly"
              size="small"
              theme="primary"
              variant="text"
              @click="openEdit(row)"
            >
              编辑
            </TButton>
            <TPopconfirm
              :content="`确认删除告警通道 [${row.channelName}]？`"
              theme="danger"
              @confirm="handleDelete(row)"
            >
              <TButton
                :disabled="row.readOnly"
                size="small"
                theme="danger"
                variant="text"
              >
                删除
              </TButton>
            </TPopconfirm>
          </TSpace>
        </template>
      </TTable>
    </TCard>

    <TDrawer
      v-model:visible="drawerVisible"
      :header="drawerMode === 'create' ? '新增告警通道' : '编辑告警通道'"
      size="540px"
    >
      <TForm :data="form" label-align="top">
        <div class="grid grid-cols-2 gap-3">
          <TFormItem label="通道名称" required-mark>
            <TInput v-model="form.channelName" placeholder="例如 研发告警钉钉群" />
          </TFormItem>
          <TFormItem label="通道类型" required-mark>
            <TSelect v-model="form.channelType">
              <TOption label="钉钉群自定义机器人" value="DINGTALK" />
              <TOption label="通用 JSON Webhook" value="WEBHOOK" />
            </TSelect>
          </TFormItem>
        </div>

        <TFormItem label="Webhook 地址" required-mark>
          <TInput
            v-model="form.webhookUrl"
            placeholder="https://oapi.dingtalk.com/robot/send?access_token=..."
          />
        </TFormItem>

        <TFormItem label="加签密钥 Secret（可选，编辑时保持 ****** 则保留原值）">
          <TInput
            v-model="form.secret"
            placeholder="钉钉 SEC... 密钥或 Webhook HMAC 签名密钥"
            type="password"
          />
        </TFormItem>

        <div v-if="form.channelType === 'DINGTALK'" class="grid grid-cols-3 gap-3">
          <TFormItem class="col-span-2" label="@ 提醒手机号（多个逗号分隔）">
            <TInput v-model="form.atMobiles" placeholder="13800138000,13900139000" />
          </TFormItem>
          <TFormItem label="@ 所有人">
            <TSwitch v-model="form.atAll" />
          </TFormItem>
        </div>

        <div class="grid grid-cols-3 gap-3">
          <TFormItem label="冷却静默（分钟）">
            <TInputNumber
              v-model="form.cooldownMinutes"
              :min="0"
              class="w-full"
              theme="normal"
            />
          </TFormItem>
          <TFormItem label="设为默认通道">
            <TSwitch v-model="form.defaultChannel" />
          </TFormItem>
          <TFormItem label="启用通道">
            <TSwitch v-model="form.enabled" />
          </TFormItem>
        </div>

        <TFormItem label="触发预警的事件类型">
          <div class="grid grid-cols-2 gap-2.5 pt-1">
            <TCheckbox v-model="form.notifyOnFailure">任务执行失败 / 超时告警</TCheckbox>
            <TCheckbox v-model="form.notifyOnDead">心跳超时 / 死任务告警</TCheckbox>
            <TCheckbox v-model="form.notifyOnRecovery">失败后首次恢复通知</TCheckbox>
            <TCheckbox v-model="form.notifyOnSuccess">每次执行成功通知</TCheckbox>
          </div>
        </TFormItem>
      </TForm>

      <template #footer>
        <div class="flex justify-end gap-2">
          <TButton
            theme="default"
            variant="outline"
            @click="drawerVisible = false"
          >
            取消
          </TButton>
          <TButton
            :loading="submitLoading"
            theme="primary"
            @click="submitForm"
          >
            保存配置
          </TButton>
        </div>
      </template>
    </TDrawer>
  </Page>
</template>
