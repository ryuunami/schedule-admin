<script lang="ts" setup>
import type {
  AlertChannel,
  CronPreviewResult,
  JobInstanceRequest,
  JobInstanceView,
  TaskBlueprint,
} from '#/api/schedule';

import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue';

import {
  Alert as TAlert,
  Button as TButton,
  Collapse as TCollapse,
  CollapsePanel as TCollapsePanel,
  Drawer as TDrawer,
  Form as TForm,
  FormItem as TFormItem,
  Input as TInput,
  InputNumber as TInputNumber,
  Option as TOption,
  Select as TSelect,
  Switch as TSwitch,
  Tag as TTag,
  Textarea as TTextarea,
  Tooltip as TTooltip,
} from 'tdesign-vue-next';

import { message } from '#/adapter/tdesign';
import {
  createInstanceApi,
  fetchAlertChannelsApi,
  fetchBlueprintsApi,
  previewCronApi,
  updateInstanceApi,
} from '#/api/schedule';
import {
  COMMON_CRON_PRESETS,
  COMMON_TIME_ZONES,
  formatDateTime,
  prettyFormatJson,
} from '#/utils/schedule';

export interface OpenCreateOptions {
  /** 可选：完整蓝图对象（用于兜底列表未包含的系统内置任务等情况） */
  blueprint?: TaskBlueprint;
  /** 是否锁定任务蓝图下拉框不可切换，默认 false */
  lockBlueprint?: boolean;
  /** 预选的任务蓝图 taskName，不传则默认不选中 */
  taskName?: string;
}

export interface InstanceFormSuccessPayload {
  instance: JobInstanceView;
  mode: 'create' | 'edit';
}

defineOptions({ name: 'InstanceFormDrawer' });

const props = withDefaults(
  defineProps<{
    alertChannels?: AlertChannel[];
    blueprints?: TaskBlueprint[];
    showSuccessMessage?: boolean;
  }>(),
  {
    alertChannels: undefined,
    blueprints: undefined,
    showSuccessMessage: true,
  },
);

const emit = defineEmits<{
  success: [payload: InstanceFormSuccessPayload];
}>();

const drawerVisible = ref(false);
const drawerMode = ref<'create' | 'edit'>('create');
const blueprintLocked = ref(false);
const submitLoading = ref(false);
const advancedPanels = ref<string[]>([]);

const internalBlueprints = ref<TaskBlueprint[]>([]);
const internalAlertChannels = ref<AlertChannel[]>([]);
const extraBlueprint = ref<null | TaskBlueprint>(null);
const editingInstance = ref<JobInstanceView | null>(null);

const cronPreview = ref<CronPreviewResult | null>(null);
const cronLoading = ref(false);
let cronDebounceTimer: null | ReturnType<typeof setTimeout> = null;
let cronRequestSeq = 0;
let lastAutoTaskParams = '';

const form = reactive<{
  alertChannelIds: string[];
  alertEnabled: 'default' | 'false' | 'true';
  alertFailThreshold: number | undefined;
  cronExpression: string;
  displayName: string;
  enabled: boolean;
  remark: string;
  taskInstance: string;
  taskName: string;
  taskParams: string;
  timeoutThresholdMs: number | undefined;
  timeZone: string;
}>({
  alertChannelIds: [],
  alertEnabled: 'default',
  alertFailThreshold: undefined,
  cronExpression: '0 */5 * * * *',
  displayName: '',
  enabled: true,
  remark: '',
  taskInstance: '',
  taskName: '',
  taskParams: '',
  timeoutThresholdMs: undefined,
  timeZone: 'Asia/Shanghai',
});

const allAvailableBlueprints = computed<TaskBlueprint[]>(() => {
  const source =
    props.blueprints && props.blueprints.length > 0
      ? props.blueprints
      : internalBlueprints.value;
  const map = new Map<string, TaskBlueprint>();
  for (const bp of source) {
    map.set(bp.taskName, bp);
  }
  if (extraBlueprint.value && !map.has(extraBlueprint.value.taskName)) {
    map.set(extraBlueprint.value.taskName, extraBlueprint.value);
  }
  return [...map.values()];
});

const blueprintSelectOptions = computed(() => {
  const options = allAvailableBlueprints.value
    .filter((b) => b.dynamicConfigurable)
    .map((b) => ({
      label: `${b.displayName} (${b.taskName})`,
      value: b.taskName,
    }));

  if (
    drawerMode.value === 'edit' &&
    editingInstance.value &&
    !options.some((o) => o.value === editingInstance.value?.taskName)
  ) {
    options.unshift({
      label: `${editingInstance.value.blueprintDisplayName || editingInstance.value.taskName} (${editingInstance.value.taskName})`,
      value: editingInstance.value.taskName,
    });
  }

  return options;
});

const effectiveAlertChannels = computed<AlertChannel[]>(() =>
  props.alertChannels === undefined
    ? internalAlertChannels.value
    : props.alertChannels,
);

const selectedBlueprintMeta = computed(() =>
  allAvailableBlueprints.value.find((b) => b.taskName === form.taskName),
);

function clearCronTimer() {
  if (cronDebounceTimer) {
    clearTimeout(cronDebounceTimer);
    cronDebounceTimer = null;
  }
}

async function ensureMetaLoaded() {
  const tasks: Promise<void>[] = [];
  if (!props.blueprints || props.blueprints.length === 0) {
    tasks.push(
      fetchBlueprintsApi(true)
        .then((res) => {
          internalBlueprints.value = res;
        })
        .catch(() => {
          // 保持已加载数据或空列表
        }),
    );
  }
  if (props.alertChannels === undefined) {
    tasks.push(
      fetchAlertChannelsApi()
        .then((res) => {
          internalAlertChannels.value = res;
        })
        .catch(() => {
          // 保持已加载数据或空列表
        }),
    );
  }
  if (tasks.length > 0) {
    await Promise.all(tasks);
  }
}

async function runCronPreview() {
  const expr = form.cronExpression.trim();
  const seq = ++cronRequestSeq;
  if (!expr) {
    cronPreview.value = null;
    cronLoading.value = false;
    return;
  }
  cronLoading.value = true;
  try {
    const res = await previewCronApi({
      count: 5,
      cronExpression: expr,
      timeZone: form.timeZone,
    });
    if (seq === cronRequestSeq) {
      cronPreview.value = res;
    }
  } catch {
    if (seq === cronRequestSeq) {
      cronPreview.value = null;
    }
  } finally {
    if (seq === cronRequestSeq) {
      cronLoading.value = false;
    }
  }
}

function openCreate(options: OpenCreateOptions = {}) {
  clearCronTimer();
  drawerMode.value = 'create';
  blueprintLocked.value = Boolean(options.lockBlueprint);
  editingInstance.value = null;
  extraBlueprint.value = options.blueprint ?? null;
  advancedPanels.value = [];

  const presetTaskName = options.taskName?.trim() || '';
  const presetMeta = presetTaskName
    ? (options.blueprint?.taskName === presetTaskName
        ? options.blueprint
        : allAvailableBlueprints.value.find(
            (b) => b.taskName === presetTaskName,
          ))
    : undefined;
  const initialParams = presetMeta?.paramExample
    ? prettyFormatJson(presetMeta.paramExample)
    : '';

  form.taskName = presetTaskName;
  form.taskInstance = '';
  form.displayName = '';
  form.cronExpression = '0 */5 * * * *';
  form.timeZone = 'Asia/Shanghai';
  form.taskParams = initialParams;
  lastAutoTaskParams = initialParams;
  form.enabled = true;
  form.remark = '';
  form.alertEnabled = 'default';
  form.alertFailThreshold = undefined;
  form.timeoutThresholdMs = undefined;
  form.alertChannelIds = [];

  cronPreview.value = null;
  drawerVisible.value = true;
  void ensureMetaLoaded().then(() => {
    if (
      drawerVisible.value &&
      drawerMode.value === 'create' &&
      form.taskName &&
      !form.taskParams.trim() &&
      selectedBlueprintMeta.value?.paramExample
    ) {
      const formatted = prettyFormatJson(
        selectedBlueprintMeta.value.paramExample,
      );
      form.taskParams = formatted;
      lastAutoTaskParams = formatted;
    }
  });
  void runCronPreview();
}

function openEdit(row: JobInstanceView) {
  clearCronTimer();
  drawerMode.value = 'edit';
  blueprintLocked.value = true;
  editingInstance.value = row;
  extraBlueprint.value = null;

  form.taskName = row.taskName;
  form.taskInstance = row.taskInstance;
  form.displayName = row.displayName || '';
  form.cronExpression = row.cronExpression || '';
  form.timeZone = row.timeZone || 'Asia/Shanghai';
  form.taskParams = row.taskParams ? prettyFormatJson(row.taskParams) : '';
  lastAutoTaskParams = form.taskParams;
  form.enabled = row.enabled;
  form.remark = row.remark || '';
  form.alertEnabled =
    row.alertEnabled === null || row.alertEnabled === undefined
      ? 'default'
      : (String(row.alertEnabled) as 'false' | 'true');
  form.alertFailThreshold = row.alertFailThreshold ?? undefined;
  form.timeoutThresholdMs = row.timeoutThresholdMs ?? undefined;
  form.alertChannelIds = row.alertChannelIds
    ? row.alertChannelIds
        .split(',')
        .map((s) => s.trim())
        .filter(Boolean)
    : [];

  const hasAlertOverrides =
    form.alertEnabled !== 'default' ||
    form.alertFailThreshold !== undefined ||
    form.timeoutThresholdMs !== undefined ||
    form.alertChannelIds.length > 0;
  advancedPanels.value = hasAlertOverrides ? ['alert'] : [];

  cronPreview.value = null;
  drawerVisible.value = true;
  void ensureMetaLoaded();
  void runCronPreview();
}

watch(
  () => [form.cronExpression, form.timeZone],
  () => {
    if (!drawerVisible.value) return;
    clearCronTimer();
    cronDebounceTimer = setTimeout(() => {
      void runCronPreview();
    }, 350);
  },
);

watch(
  () => form.taskName,
  () => {
    if (!drawerVisible.value || drawerMode.value !== 'create') return;
    const nextExample = selectedBlueprintMeta.value?.paramExample
      ? prettyFormatJson(selectedBlueprintMeta.value.paramExample)
      : '';
    const currentTrimmed = form.taskParams.trim();
    const isUntouched =
      !currentTrimmed || currentTrimmed === lastAutoTaskParams.trim();
    if (isUntouched) {
      form.taskParams = nextExample;
      lastAutoTaskParams = nextExample;
    }
  },
);

watch(
  () => drawerVisible.value,
  (visible) => {
    if (!visible) {
      clearCronTimer();
    }
  },
);

onBeforeUnmount(() => {
  clearCronTimer();
});

function applyParamExample() {
  if (selectedBlueprintMeta.value?.paramExample) {
    const formatted = prettyFormatJson(
      selectedBlueprintMeta.value.paramExample,
    );
    form.taskParams = formatted;
    lastAutoTaskParams = formatted;
  }
}

function formatParamsInput() {
  if (!form.taskParams.trim()) return;
  try {
    form.taskParams = JSON.stringify(JSON.parse(form.taskParams), null, 2);
  } catch {
    void message.warning('当前内容不是合法 JSON 格式，请检查语法');
  }
}

async function submitForm() {
  if (!form.taskName) {
    void message.warning('请选择动态任务蓝图');
    return;
  }
  if (!form.taskInstance.trim()) {
    void message.warning('请输入任务实例 ID');
    return;
  }
  if (!form.cronExpression.trim()) {
    void message.warning('请输入 Cron 表达式');
    return;
  }
  if (cronPreview.value && !cronPreview.value.valid) {
    void message.error(`Cron 表达式无效：${cronPreview.value.errorMessage}`);
    return;
  }

  const payload: JobInstanceRequest = {
    alertChannelIds: form.alertChannelIds.length
      ? form.alertChannelIds.join(',')
      : null,
    alertEnabled:
      form.alertEnabled === 'default' ? null : form.alertEnabled === 'true',
    alertFailThreshold: form.alertFailThreshold ?? null,
    cronExpression: form.cronExpression.trim(),
    displayName: form.displayName.trim() || undefined,
    enabled: form.enabled,
    remark: form.remark.trim() || undefined,
    taskInstance: form.taskInstance.trim(),
    taskName: form.taskName,
    taskParams: form.taskParams.trim() || undefined,
    timeoutThresholdMs: form.timeoutThresholdMs ?? null,
    timeZone: form.timeZone,
  };

  submitLoading.value = true;
  try {
    let savedInstance: JobInstanceView;
    if (drawerMode.value === 'create') {
      savedInstance = await createInstanceApi(payload);
      if (props.showSuccessMessage) {
        void message.success('动态任务实例创建成功');
      }
    } else {
      savedInstance = await updateInstanceApi(
        form.taskName,
        form.taskInstance,
        payload,
      );
      if (props.showSuccessMessage) {
        void message.success('任务实例配置已更新');
      }
    }
    drawerVisible.value = false;
    emit('success', { instance: savedInstance, mode: drawerMode.value });
  } finally {
    submitLoading.value = false;
  }
}

defineExpose({
  openCreate,
  openEdit,
});
</script>

<template>
  <TDrawer
    v-model:visible="drawerVisible"
    :header="drawerMode === 'create' ? '新建动态定时实例' : '编辑动态定时实例'"
    size="600px"
  >
    <TForm :data="form" label-align="top">
      <TFormItem label="任务蓝图" required-mark>
        <TSelect
          v-model="form.taskName"
          :clearable="drawerMode === 'create' && !blueprintLocked"
          :disabled="drawerMode === 'edit' || blueprintLocked"
          filterable
          placeholder="请选择动态周期蓝图任务（支持搜索）"
        >
          <TOption
            v-for="opt in blueprintSelectOptions"
            :key="opt.value"
            :label="opt.label"
            :value="opt.value"
          />
        </TSelect>
        <div
          v-if="selectedBlueprintMeta?.description"
          class="mt-1 text-xs text-gray-400"
        >
          {{ selectedBlueprintMeta.description }}
        </div>
      </TFormItem>

      <div class="grid grid-cols-2 gap-3">
        <TFormItem label="实例 ID（唯一标识）" required-mark>
          <TInput
            v-model="form.taskInstance"
            :disabled="drawerMode === 'edit'"
            placeholder="例如 tenant-001"
          />
        </TFormItem>
        <TFormItem label="实例显示名称">
          <TInput
            v-model="form.displayName"
            placeholder="例如 租户A订单同步"
          />
        </TFormItem>
      </div>

      <div class="grid grid-cols-3 gap-3">
        <TFormItem
          class="col-span-2"
          label="Cron 表达式（6位：秒 分 时 日 月 周）"
          required-mark
        >
          <TInput
            v-model="form.cronExpression"
            placeholder="例如 0 */5 * * * *"
          />
        </TFormItem>
        <TFormItem label="时区">
          <TSelect v-model="form.timeZone" creatable filterable>
            <TOption
              v-for="tz in COMMON_TIME_ZONES"
              :key="tz"
              :label="tz"
              :value="tz"
            />
          </TSelect>
        </TFormItem>
      </div>

      <div class="-mt-2 mb-3 flex flex-wrap gap-1.5">
        <TTag
          v-for="preset in COMMON_CRON_PRESETS"
          :key="preset.cron"
          class="cursor-pointer"
          size="small"
          theme="primary"
          variant="outline"
          @click="form.cronExpression = preset.cron"
        >
          {{ preset.label }}
        </TTag>
      </div>

      <div class="mb-4">
        <TAlert
          v-if="cronPreview && !cronPreview.valid"
          :message="`Cron 表达式错误：${cronPreview.errorMessage}`"
          theme="error"
        />
        <div
          v-else-if="cronPreview?.valid"
          class="rounded-md border border-emerald-200 bg-emerald-50/70 p-2.5 text-xs dark:border-emerald-900 dark:bg-emerald-950/30"
        >
          <div class="mb-1 font-medium text-emerald-700 dark:text-emerald-300">
            未来 5 次预计触发时间（{{ cronPreview.timeZone }}）：
          </div>
          <div
            class="grid grid-cols-1 gap-0.5 font-mono text-gray-600 sm:grid-cols-2 dark:text-gray-300"
          >
            <div v-for="(t, idx) in cronPreview.nextExecutionTimes" :key="t">
              {{ idx + 1 }}. {{ formatDateTime(t) }}
            </div>
          </div>
        </div>
        <div v-else-if="cronLoading" class="text-xs text-gray-400">
          正在校验 Cron 表达式...
        </div>
      </div>

      <TFormItem label="业务参数（JSON 字符串，可选）">
        <div class="w-full">
          <div class="mb-1.5 flex items-center justify-end gap-2">
            <TButton
              v-if="selectedBlueprintMeta?.paramExample"
              size="small"
              theme="primary"
              variant="text"
              @click="applyParamExample"
            >
              填充参数模板
            </TButton>
            <TButton
              size="small"
              theme="default"
              variant="text"
              @click="formatParamsInput"
            >
              格式化 JSON
            </TButton>
          </div>
          <TTextarea
            v-model="form.taskParams"
            :autosize="{ minRows: 3, maxRows: 8 }"
            class="font-mono text-xs"
            placeholder="例如 {&quot;batchSize&quot;: 500}"
          />
        </div>
      </TFormItem>

      <div class="grid grid-cols-3 gap-3">
        <TFormItem label="保存后立即启用">
          <TSwitch v-model="form.enabled" />
        </TFormItem>
        <TFormItem class="col-span-2" label="备注说明">
          <TInput
            v-model="form.remark"
            placeholder="可选，记录负责人或业务用途"
          />
        </TFormItem>
      </div>

      <TCollapse
        v-model="advancedPanels"
        class="mt-2"
        expand-icon-placement="right"
      >
        <TCollapsePanel
          header="高级：实例级预警覆盖策略（可选，留空继承全局）"
          value="alert"
        >
          <div class="grid grid-cols-2 gap-3">
            <TFormItem label="实例告警开关">
              <TSelect v-model="form.alertEnabled">
                <TOption label="继承全局设置" value="default" />
                <TOption label="强制开启" value="true" />
                <TOption label="强制关闭" value="false" />
              </TSelect>
            </TFormItem>
            <TFormItem label="连续失败告警阈值">
              <TInputNumber
                v-model="form.alertFailThreshold"
                :min="1"
                class="w-full"
                placeholder="留空继承全局"
                theme="normal"
              />
            </TFormItem>
          </div>

          <div class="mt-2 grid grid-cols-2 gap-3">
            <TFormItem label="执行超时阈值（毫秒）">
              <TTooltip content="单次执行耗时超过此值将触发超时告警，留空不检查">
                <TInputNumber
                  v-model="form.timeoutThresholdMs"
                  :min="100"
                  class="w-full"
                  placeholder="如 60000"
                  theme="normal"
                />
              </TTooltip>
            </TFormItem>
            <TFormItem label="指定告警通道">
              <TSelect
                v-model="form.alertChannelIds"
                clearable
                multiple
                placeholder="留空走默认通道"
              >
                <TOption
                  v-for="ch in effectiveAlertChannels"
                  :key="ch.channelId"
                  :label="ch.channelName"
                  :value="ch.channelId"
                />
              </TSelect>
            </TFormItem>
          </div>
        </TCollapsePanel>
      </TCollapse>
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
        <TButton :loading="submitLoading" theme="primary" @click="submitForm">
          {{ drawerMode === 'create' ? '创建并保存' : '保存修改' }}
        </TButton>
      </div>
    </template>
  </TDrawer>
</template>
