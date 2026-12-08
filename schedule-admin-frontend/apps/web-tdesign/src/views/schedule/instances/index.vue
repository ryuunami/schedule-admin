<script lang="ts" setup>
import type { PageInfo, PrimaryTableCol } from 'tdesign-vue-next';

import type {
  AlertChannel,
  InstanceStatus,
  JobInstanceView,
  TaskBlueprint,
} from '#/api/schedule';

import {
  computed,
  onActivated,
  onDeactivated,
  onMounted,
  reactive,
  ref,
  watch,
} from 'vue';
import { useRoute, useRouter } from 'vue-router';

import { Page } from '@vben/common-ui';

import {
  Button as TButton,
  Card as TCard,
  Input as TInput,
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
  deleteInstanceApi,
  disableInstanceApi,
  enableInstanceApi,
  fetchAlertChannelsApi,
  fetchBlueprintsApi,
  queryInstancesApi,
  triggerInstanceApi,
} from '#/api/schedule';
import {
  formatDateTime,
  getBlueprintTypeMeta,
  getInstanceStatusMeta,
} from '#/utils/schedule';

import InstanceFormDrawer from '../components/InstanceFormDrawer.vue';

defineOptions({ name: 'ScheduleInstances' });

const route = useRoute();
const router = useRouter();

const loading = ref(false);
const blueprints = ref<TaskBlueprint[]>([]);
const alertChannels = ref<AlertChannel[]>([]);
const instances = ref<JobInstanceView[]>([]);
const total = ref(0);
const instanceDrawerRef = ref<InstanceType<typeof InstanceFormDrawer> | null>(
  null,
);

const filters = reactive<{
  enabled: '' | 'false' | 'true';
  keyword: string;
  page: number;
  size: number;
  status: '' | InstanceStatus;
  taskName: string;
}>({
  enabled: '',
  keyword: '',
  page: 1,
  size: 20,
  status: '',
  taskName: '',
});

const dynamicBlueprints = computed(() =>
  blueprints.value.filter((b) => b.dynamicConfigurable),
);

const columns: PrimaryTableCol[] = [
  { colKey: 'displayName', minWidth: 180, title: '任务实例' },
  { colKey: 'blueprint', minWidth: 200, title: '所属任务蓝图' },
  { colKey: 'cronExpression', minWidth: 165, title: 'Cron / 时区' },
  { colKey: 'status', title: '运行状态', width: 105 },
  { colKey: 'enabled', title: '启停', width: 82 },
  { colKey: 'nextExecutionTime', title: '下次执行时间', width: 170 },
  { colKey: 'lastRun', title: '最近执行', width: 185 },
  { colKey: 'consecutiveFailures', title: '连续失败', width: 92 },
  { colKey: 'actions', fixed: 'right', title: '操作', width: 225 },
];

async function loadMeta() {
  const [bpRes, chRes] = await Promise.all([
    fetchBlueprintsApi(false),
    fetchAlertChannelsApi(),
  ]);
  blueprints.value = bpRes;
  alertChannels.value = chRes;
}

async function loadInstances() {
  loading.value = true;
  try {
    const res = await queryInstancesApi({
      enabled:
        filters.enabled === '' ? undefined : filters.enabled === 'true',
      keyword: filters.keyword || undefined,
      page: filters.page,
      size: filters.size,
      status: filters.status || undefined,
      taskName: filters.taskName || undefined,
    });
    instances.value = res.records;
    total.value = res.total;
  } finally {
    loading.value = false;
  }
}

async function refreshAll() {
  await Promise.all([loadMeta(), loadInstances()]);
}

function handlePageChange(pageInfo: PageInfo) {
  filters.page = pageInfo.current;
  filters.size = pageInfo.pageSize;
  void loadInstances();
}

function openCreateDrawer() {
  instanceDrawerRef.value?.openCreate();
}

function openEditDrawer(row: JobInstanceView) {
  instanceDrawerRef.value?.openEdit(row);
}

async function handleToggleEnabled(row: JobInstanceView, nextVal: boolean) {
  if (nextVal) {
    await enableInstanceApi(row.taskName, row.taskInstance);
    void message.success(`已启用实例 [${row.taskInstance}]`);
  } else {
    await disableInstanceApi(row.taskName, row.taskInstance);
    void message.success(`已停用实例 [${row.taskInstance}]（配置已保留）`);
  }
  await refreshAll();
}

async function handleTriggerNow(row: JobInstanceView) {
  await triggerInstanceApi(row.taskName, row.taskInstance);
  void message.success(
    row.enabled
      ? `已立即触发 [${row.taskInstance}]`
      : `已提交 [${row.taskInstance}] 临时单次试跑`,
  );
  await loadInstances();
}

async function handleDelete(row: JobInstanceView) {
  await deleteInstanceApi(row.taskName, row.taskInstance);
  void message.success(`已删除实例 [${row.taskInstance}]`);
  await refreshAll();
}

function goInstanceLogs(row: JobInstanceView) {
  void router.push({
    path: '/logs',
    query: {
      taskInstance: row.taskInstance,
      taskName: row.taskName,
    },
  });
}

let initialized = false;
let isActive = false;
let lastQueryTaskName = '';

function syncRouteTaskName() {
  const nextQueryTaskName =
    typeof route.query.taskName === 'string' ? route.query.taskName : '';
  if (nextQueryTaskName) {
    if (filters.taskName !== nextQueryTaskName) {
      filters.taskName = nextQueryTaskName;
      filters.page = 1;
    }
    lastQueryTaskName = nextQueryTaskName;
    return;
  }
  if (lastQueryTaskName) {
    filters.taskName = '';
    filters.page = 1;
    lastQueryTaskName = '';
  }
}

function clearRouteTaskQueryIfNeeded() {
  lastQueryTaskName = '';
  if (route.query.taskName) {
    void router.replace({ path: '/instances' });
  }
}

function handleTaskFilterChange() {
  clearRouteTaskQueryIfNeeded();
  filters.page = 1;
  void loadInstances();
}

function handleReset() {
  clearRouteTaskQueryIfNeeded();
  filters.keyword = '';
  filters.taskName = '';
  filters.status = '';
  filters.enabled = '';
  filters.page = 1;
  void loadInstances();
}

watch(
  () => route.query.taskName,
  () => {
    if (!initialized || !isActive || route.path !== '/instances') return;
    const prevTaskName = filters.taskName;
    syncRouteTaskName();
    if (filters.taskName !== prevTaskName) {
      void loadInstances();
    }
  },
);

onMounted(async () => {
  isActive = true;
  syncRouteTaskName();
  await refreshAll();
  initialized = true;
});

onActivated(() => {
  isActive = true;
  if (!initialized) return;
  syncRouteTaskName();
  void refreshAll();
});

onDeactivated(() => {
  isActive = false;
});
</script>

<template>
  <Page
    description="集中管理运行中与已配置的调度实例，支持动态修改 Cron 表达式、启停调度、立即触发与参数配置"
    title="实例管理"
  >
    <template #extra>
      <TSpace>
        <TButton
          theme="default"
          variant="outline"
          @click="router.push('/tasks')"
        >
          查看任务蓝图
        </TButton>
        <TButton theme="default" variant="outline" @click="refreshAll">
          刷新
        </TButton>
        <TButton
          :disabled="!dynamicBlueprints.length"
          theme="primary"
          @click="openCreateDrawer()"
        >
          新建动态实例
        </TButton>
      </TSpace>
    </template>

    <TCard :bordered="true">
      <div class="mb-4 flex flex-wrap items-center gap-3">
        <TInput
          v-model="filters.keyword"
          class="w-60"
          clearable
          placeholder="搜索蓝图、实例 ID、名称或备注"
          @enter="
            filters.page = 1;
            loadInstances();
          "
        />
        <TSelect
          v-model="filters.taskName"
          class="w-60"
          clearable
          filterable
          placeholder="按任务蓝图筛选（支持搜索）"
          @change="handleTaskFilterChange"
        >
          <TOption
            v-for="bp in blueprints"
            :key="bp.taskName"
            :label="`${bp.displayName} (${bp.taskName})`"
            :value="bp.taskName"
          />
        </TSelect>
        <TSelect
          v-model="filters.status"
          class="w-36"
          clearable
          placeholder="运行状态"
          @change="
            filters.page = 1;
            loadInstances();
          "
        >
          <TOption label="待调度" value="SCHEDULED" />
          <TOption label="执行中" value="RUNNING" />
          <TOption label="异常重试" value="FAILING" />
          <TOption label="已停用" value="DISABLED" />
        </TSelect>
        <TSelect
          v-model="filters.enabled"
          class="w-32"
          clearable
          placeholder="启用状态"
          @change="
            filters.page = 1;
            loadInstances();
          "
        >
          <TOption label="已启用" value="true" />
          <TOption label="已停用" value="false" />
        </TSelect>
        <TButton
          theme="primary"
          @click="
            filters.page = 1;
            loadInstances();
          "
        >
          查询
        </TButton>
        <TButton theme="default" variant="outline" @click="handleReset">
          重置
        </TButton>
      </div>

      <TTable
        :columns="columns"
        :data="instances"
        :loading="loading"
        :pagination="{
          current: filters.page,
          pageSize: filters.size,
          total,
          showJumper: true,
        }"
        empty="暂无任务实例，可点击右上角「新建动态实例」快速配置定时作业"
        hover
        row-key="taskInstance"
        size="medium"
        @page-change="handlePageChange"
      >
        <template #displayName="{ row }">
          <div class="font-medium">{{ row.displayName }}</div>
          <div class="font-mono text-xs text-gray-400">
            {{ row.taskInstance }}
          </div>
        </template>

        <template #blueprint="{ row }">
          <div class="flex items-center gap-1.5">
            <span class="truncate text-sm">{{ row.blueprintDisplayName }}</span>
            <TTag
              :theme="getBlueprintTypeMeta(row.blueprintType).theme"
              size="small"
              variant="light"
            >
              {{ getBlueprintTypeMeta(row.blueprintType).label }}
            </TTag>
          </div>
          <div class="font-mono text-xs text-gray-400">{{ row.taskName }}</div>
        </template>

        <template #cronExpression="{ row }">
          <template v-if="row.cronExpression">
            <div class="font-mono text-xs font-medium">
              {{ row.cronExpression }}
            </div>
            <div class="text-[11px] text-gray-400">
              {{ row.timeZone || 'Asia/Shanghai' }}
            </div>
          </template>
          <span v-else class="text-xs text-gray-400">代码固定周期</span>
        </template>

        <template #status="{ row }">
          <TTag
            :theme="getInstanceStatusMeta(row.status).theme"
            size="small"
            variant="light"
          >
            {{ getInstanceStatusMeta(row.status).label }}
          </TTag>
        </template>

        <template #enabled="{ row }">
          <TSwitch
            v-if="row.dynamicConfigurable"
            :value="row.enabled"
            size="small"
            @change="(val) => handleToggleEnabled(row, Boolean(val))"
          />
          <span v-else class="text-xs text-gray-400">-</span>
        </template>

        <template #nextExecutionTime="{ row }">
          {{ formatDateTime(row.nextExecutionTime) }}
        </template>

        <template #lastRun="{ row }">
          <div v-if="row.lastSuccess" class="text-xs text-emerald-600">
            成功: {{ formatDateTime(row.lastSuccess) }}
          </div>
          <div v-if="row.lastFailure" class="text-xs text-red-500">
            失败: {{ formatDateTime(row.lastFailure) }}
          </div>
          <span
            v-if="!row.lastSuccess && !row.lastFailure"
            class="text-xs text-gray-400"
          >
            尚未执行
          </span>
        </template>

        <template #consecutiveFailures="{ row }">
          <span
            :class="
              row.consecutiveFailures > 0
                ? 'font-semibold text-red-500'
                : 'text-gray-400'
            "
          >
            {{ row.consecutiveFailures }}
          </span>
        </template>

        <template #actions="{ row }">
          <TSpace size="small">
            <TPopconfirm
              :content="
                row.enabled
                  ? `确认立即触发实例 [${row.taskInstance}] 执行一次？`
                  : `实例当前已停用，确认发起一次临时试跑（不改变停用状态）？`
              "
              @confirm="handleTriggerNow(row)"
            >
              <TButton
                :disabled="row.picked"
                size="small"
                theme="primary"
                variant="text"
              >
                立即触发
              </TButton>
            </TPopconfirm>

            <TButton
              v-if="row.dynamicConfigurable"
              size="small"
              theme="primary"
              variant="text"
              @click="openEditDrawer(row)"
            >
              编辑
            </TButton>

            <TButton
              size="small"
              theme="default"
              variant="text"
              @click="goInstanceLogs(row)"
            >
              日志
            </TButton>

            <TPopconfirm
              :content="`确定删除实例 [${row.taskInstance}]？删除后将停止调度（历史日志仍保留）。`"
              theme="danger"
              @confirm="handleDelete(row)"
            >
              <TButton size="small" theme="danger" variant="text">删除</TButton>
            </TPopconfirm>
          </TSpace>
        </template>
      </TTable>
    </TCard>

    <!-- 公用新增/编辑动态实例抽屉 -->
    <InstanceFormDrawer
      ref="instanceDrawerRef"
      :alert-channels="alertChannels"
      :blueprints="blueprints"
      @success="refreshAll"
    />
  </Page>
</template>
