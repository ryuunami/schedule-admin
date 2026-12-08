<script lang="ts" setup>
import type { PrimaryTableCol } from 'tdesign-vue-next';

import type {
  DashboardSummary,
  ExecutionLog,
  TaskBlueprint,
} from '#/api/schedule';

import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';

import { Page } from '@vben/common-ui';

import {
  Button as TButton,
  Card as TCard,
  Drawer as TDrawer,
  Loading as TLoading,
  Space as TSpace,
  Table as TTable,
  Tag as TTag,
  Tooltip as TTooltip,
} from 'tdesign-vue-next';

import {
  fetchBlueprintsApi,
  fetchDashboardSummaryApi,
  fetchLogDetailApi,
} from '#/api/schedule';
import {
  formatDateTime,
  formatDuration,
  getBlueprintTypeMeta,
  getExecutionStatusMeta,
  getTriggerTypeLabel,
  prettyFormatJson,
} from '#/utils/schedule';

defineOptions({ name: 'ScheduleDashboard' });

const router = useRouter();
const loading = ref(false);
const summary = ref<DashboardSummary | null>(null);
const blueprints = ref<TaskBlueprint[]>([]);

const detailVisible = ref(false);
const detailLoading = ref(false);
const detailLog = ref<ExecutionLog | null>(null);

const maxDailyTotal = computed(() => {
  const list = summary.value?.dailyTrends ?? [];
  const max = Math.max(...list.map((d) => d.total), 1);
  return max;
});

const failureColumns: PrimaryTableCol[] = [
  { colKey: 'taskName', title: '任务蓝图', width: 170 },
  { colKey: 'taskInstance', title: '任务实例', width: 160 },
  { colKey: 'status', title: '状态', width: 100 },
  { colKey: 'triggerType', title: '触发方式', width: 100 },
  { colKey: 'startTime', title: '开始时间', width: 175 },
  { colKey: 'durationMs', title: '耗时', width: 95 },
  {
    colKey: 'exceptionMessage',
    ellipsis: true,
    minWidth: 220,
    title: '异常信息',
  },
  { colKey: 'actions', fixed: 'right', title: '操作', width: 90 },
];

async function loadData() {
  loading.value = true;
  try {
    const [sumRes, bpRes] = await Promise.all([
      fetchDashboardSummaryApi(),
      fetchBlueprintsApi(false),
    ]);
    summary.value = sumRes;
    blueprints.value = bpRes;
  } finally {
    loading.value = false;
  }
}

async function openLogDetail(row: ExecutionLog) {
  detailVisible.value = true;
  detailLoading.value = true;
  detailLog.value = row;
  try {
    detailLog.value = await fetchLogDetailApi(row.id);
  } finally {
    detailLoading.value = false;
  }
}

function goBlueprints() {
  void router.push('/tasks');
}

function goInstancesByBlueprint(taskName?: string) {
  void router.push({
    path: '/instances',
    query: taskName ? { taskName } : {},
  });
}

function goLogs() {
  void router.push('/logs');
}

onMounted(() => {
  void loadData();
});
</script>

<template>
  <Page
    description="实时监控定时任务蓝图、调度实例状态、近 7 日执行趋势及异常告警情况"
    title="调度概览"
  >
    <template #extra>
      <TSpace>
        <TButton theme="default" variant="outline" @click="goBlueprints">
          任务管理
        </TButton>
        <TButton theme="default" variant="outline" @click="goInstancesByBlueprint()">
          实例管理
        </TButton>
        <TButton :loading="loading" theme="primary" @click="loadData">
          刷新数据
        </TButton>
      </TSpace>
    </template>

    <TLoading :loading="loading">
      <!-- 顶部 4 张核心 KPI 卡片 -->
      <div class="mb-4 grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <TCard :bordered="true" hover-shadow>
          <div class="text-sm text-gray-500">已扫描任务蓝图</div>
          <div class="mt-2 flex items-baseline justify-between">
            <span class="text-3xl font-semibold">
              {{ summary?.totalBlueprints ?? 0 }}
            </span>
            <TTag size="small" theme="primary" variant="light">
              动态可配
              {{ blueprints.filter((b) => b.dynamicConfigurable).length }}
            </TTag>
          </div>
          <div class="mt-2 text-xs text-gray-400">
            自动发现 Spring 容器中的 db-scheduler Bean
          </div>
        </TCard>

        <TCard :bordered="true" hover-shadow>
          <div class="text-sm text-gray-500">调度实例总数</div>
          <div class="mt-2 flex items-baseline justify-between">
            <span class="text-3xl font-semibold">
              {{ summary?.totalInstances ?? 0 }}
            </span>
            <TSpace size="small">
              <TTag size="small" theme="success" variant="light">
                运行 {{ summary?.runningInstances ?? 0 }}
              </TTag>
              <TTag size="small" theme="primary" variant="light">
                待调度 {{ summary?.scheduledInstances ?? 0 }}
              </TTag>
            </TSpace>
          </div>
          <div class="mt-2 flex items-center gap-3 text-xs text-gray-400">
            <span
              :class="
                (summary?.failingInstances ?? 0) > 0
                  ? 'font-medium text-red-500'
                  : ''
              "
            >
              异常重试: {{ summary?.failingInstances ?? 0 }}
            </span>
            <span>已停用: {{ summary?.disabledInstances ?? 0 }}</span>
          </div>
        </TCard>

        <TCard :bordered="true" hover-shadow>
          <div class="text-sm text-gray-500">今日执行与成功率</div>
          <div class="mt-2 flex items-baseline justify-between">
            <span class="text-3xl font-semibold">
              {{ summary?.todayTotalExecutions ?? 0 }}
            </span>
            <TTag
              :theme="
                (summary?.todaySuccessRate ?? 100) >= 95
                  ? 'success'
                  : (summary?.todaySuccessRate ?? 100) >= 80
                    ? 'warning'
                    : 'danger'
              "
              size="small"
              variant="light"
            >
              成功率 {{ summary?.todaySuccessRate ?? 100 }}%
            </TTag>
          </div>
          <div class="mt-2 flex items-center gap-3 text-xs text-gray-400">
            <span class="text-emerald-600">
              成功: {{ summary?.todaySuccessExecutions ?? 0 }}
            </span>
            <span class="text-red-500">
              失败: {{ summary?.todayFailedExecutions ?? 0 }}
            </span>
          </div>
        </TCard>

        <TCard :bordered="true" hover-shadow>
          <div class="text-sm text-gray-500">今日平均耗时</div>
          <div class="mt-2 flex items-baseline justify-between">
            <span class="text-3xl font-semibold">
              {{ formatDuration(summary?.todayAvgDurationMs ?? 0) }}
            </span>
            <TTag size="small" theme="default" variant="light">全任务均值</TTag>
          </div>
          <div class="mt-2 text-xs text-gray-400">
            基于今日已完成执行记录实时计算
          </div>
        </TCard>
      </div>

      <!-- 中部：近 7 日执行趋势 + 蓝图分布 -->
      <div class="mb-4 grid grid-cols-1 gap-4 lg:grid-cols-12">
        <TCard :bordered="true" class="lg:col-span-7" title="近 7 日执行趋势">
          <template #actions>
            <div class="flex items-center gap-4 text-xs text-gray-500">
              <span class="flex items-center gap-1.5">
                <span class="inline-block h-2.5 w-2.5 rounded-sm bg-emerald-500" />
                成功
              </span>
              <span class="flex items-center gap-1.5">
                <span class="inline-block h-2.5 w-2.5 rounded-sm bg-red-500" />
                失败 / 超时
              </span>
            </div>
          </template>

          <div
            v-if="summary?.dailyTrends?.length"
            class="flex h-52 items-end justify-between gap-3 px-2 pt-6"
          >
            <div
              v-for="point in summary.dailyTrends"
              :key="point.date"
              class="flex h-full flex-1 flex-col items-center justify-end gap-2"
            >
              <TTooltip
                :content="`${point.date}：共 ${point.total} 次（成功 ${point.success}，失败 ${point.failed}）`"
              >
                <div
                  class="flex h-36 w-full max-w-12 flex-col justify-end overflow-hidden rounded-t bg-gray-100 dark:bg-gray-800"
                >
                  <div
                    v-if="point.failed > 0"
                    :style="{
                      height: `${Math.max(4, Math.round((point.failed / maxDailyTotal) * 100))}%`,
                    }"
                    class="w-full bg-red-500 transition-all"
                  />
                  <div
                    v-if="point.success > 0"
                    :style="{
                      height: `${Math.max(4, Math.round((point.success / maxDailyTotal) * 100))}%`,
                    }"
                    class="w-full bg-emerald-500 transition-all"
                  />
                </div>
              </TTooltip>
              <div class="text-xs font-medium text-gray-600 dark:text-gray-300">
                {{ point.total }}
              </div>
              <div class="text-[11px] text-gray-400">
                {{ point.date.slice(5) }}
              </div>
            </div>
          </div>
          <div v-else class="py-12 text-center text-sm text-gray-400">
            暂无趋势数据
          </div>
        </TCard>

        <TCard :bordered="true" class="lg:col-span-5" title="任务蓝图分布">
          <template #actions>
            <TButton
              size="small"
              theme="primary"
              variant="text"
              @click="goBlueprints"
            >
              管理全部
            </TButton>
          </template>
          <div class="max-h-56 space-y-2.5 overflow-y-auto pr-1">
            <div
              v-for="bp in blueprints"
              :key="bp.taskName"
              class="flex cursor-pointer items-center justify-between rounded-md border border-gray-200/80 px-3 py-2 transition hover:border-blue-400 dark:border-gray-700"
              @click="goInstancesByBlueprint(bp.taskName)"
            >
              <div class="min-w-0 flex-1 pr-2">
                <div class="flex items-center gap-2">
                  <span class="truncate text-sm font-medium">
                    {{ bp.displayName }}
                  </span>
                  <TTag
                    :theme="getBlueprintTypeMeta(bp.type).theme"
                    size="small"
                    variant="light"
                  >
                    {{ getBlueprintTypeMeta(bp.type).label }}
                  </TTag>
                </div>
                <div class="mt-0.5 truncate text-xs text-gray-400">
                  {{ bp.taskName }}
                </div>
              </div>
              <div class="flex shrink-0 items-center gap-1.5 text-xs">
                <TTag size="small" variant="outline">
                  实例 {{ bp.totalInstances }}
                </TTag>
                <TTag
                  v-if="bp.failingCount > 0"
                  size="small"
                  theme="danger"
                  variant="light"
                >
                  异常 {{ bp.failingCount }}
                </TTag>
              </div>
            </div>
            <div
              v-if="!blueprints.length"
              class="py-10 text-center text-sm text-gray-400"
            >
              未扫描到任务蓝图 Bean
            </div>
          </div>
        </TCard>
      </div>

      <!-- 底部：最近失败执行记录 -->
      <TCard :bordered="true" title="最近失败与超时记录">
        <template #actions>
          <TButton
            size="small"
            theme="primary"
            variant="text"
            @click="goLogs"
          >
            查看全部日志
          </TButton>
        </template>
        <TTable
          :columns="failureColumns"
          :data="summary?.recentFailures ?? []"
          empty="近期无异常执行记录，调度运行良好"
          hover
          row-key="id"
          size="small"
        >
          <template #status="{ row }">
            <TTag
              :theme="getExecutionStatusMeta(row.status).theme"
              size="small"
              variant="light"
            >
              {{ getExecutionStatusMeta(row.status).label }}
            </TTag>
          </template>
          <template #triggerType="{ row }">
            {{ getTriggerTypeLabel(row.triggerType) }}
          </template>
          <template #startTime="{ row }">
            {{ formatDateTime(row.startTime) }}
          </template>
          <template #durationMs="{ row }">
            {{ formatDuration(row.durationMs) }}
          </template>
          <template #actions="{ row }">
            <TButton
              size="small"
              theme="primary"
              variant="text"
              @click="openLogDetail(row)"
            >
              详情
            </TButton>
          </template>
        </TTable>
      </TCard>
    </TLoading>

    <!-- 日志详情抽屉 -->
    <TDrawer
      v-model:visible="detailVisible"
      :footer="false"
      header="异常执行详情"
      size="640px"
    >
      <TLoading :loading="detailLoading">
        <div v-if="detailLog" class="space-y-4 text-sm">
          <div class="grid grid-cols-2 gap-3 rounded-md bg-gray-50 p-3 dark:bg-gray-800/60">
            <div>
              <span class="text-gray-400">任务蓝图：</span>
              <span class="font-medium">{{ detailLog.taskName }}</span>
            </div>
            <div>
              <span class="text-gray-400">实例 ID：</span>
              <span class="font-medium">{{ detailLog.taskInstance }}</span>
            </div>
            <div>
              <span class="text-gray-400">开始时间：</span>
              <span>{{ formatDateTime(detailLog.startTime) }}</span>
            </div>
            <div>
              <span class="text-gray-400">执行耗时：</span>
              <span>{{ formatDuration(detailLog.durationMs) }}</span>
            </div>
          </div>

          <div v-if="detailLog.taskParams">
            <div class="mb-1.5 font-medium">任务入参</div>
            <pre
              class="max-h-40 overflow-auto rounded bg-gray-900 p-3 text-xs text-gray-100"
            >{{ prettyFormatJson(detailLog.taskParams) }}</pre>
          </div>

          <div v-if="detailLog.exceptionMessage">
            <div class="mb-1.5 font-medium text-red-500">异常摘要</div>
            <div class="rounded border border-red-200 bg-red-50 p-2.5 text-xs text-red-700 dark:border-red-900 dark:bg-red-950/40 dark:text-red-300">
              {{ detailLog.exceptionClass }}: {{ detailLog.exceptionMessage }}
            </div>
          </div>

          <div v-if="detailLog.exceptionStacktrace">
            <div class="mb-1.5 font-medium">异常堆栈</div>
            <pre
              class="max-h-80 overflow-auto rounded bg-gray-900 p-3 text-xs leading-relaxed text-red-200"
            >{{ detailLog.exceptionStacktrace }}</pre>
          </div>
        </div>
      </TLoading>
    </TDrawer>
  </Page>
</template>
