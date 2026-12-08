<script lang="ts" setup>
import type { PageInfo, PrimaryTableCol } from 'tdesign-vue-next';

import type { InstanceFormSuccessPayload } from '../components/InstanceFormDrawer.vue';

import type { BlueprintType, TaskBlueprint } from '#/api/schedule';

import { computed, h, onActivated, onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';

import { Page } from '@vben/common-ui';

import {
  Button as TButton,
  Card as TCard,
  Checkbox as TCheckbox,
  Drawer as TDrawer,
  Input as TInput,
  Option as TOption,
  Select as TSelect,
  Space as TSpace,
  Table as TTable,
  Tag as TTag,
} from 'tdesign-vue-next';

import { message, notification } from '#/adapter/tdesign';
import {
  fetchBlueprintsApi,
  queryBlueprintsPageApi,
} from '#/api/schedule';
import { getBlueprintTypeMeta, prettyFormatJson } from '#/utils/schedule';

import InstanceFormDrawer from '../components/InstanceFormDrawer.vue';

defineOptions({ name: 'ScheduleBlueprints' });

const router = useRouter();
const loading = ref(false);
const records = ref<TaskBlueprint[]>([]);
const total = ref(0);
const allBlueprints = ref<TaskBlueprint[]>([]);

const filters = reactive<{
  dynamicConfigurable: '' | 'false' | 'true';
  group: string;
  includeInternal: boolean;
  keyword: string;
  page: number;
  size: number;
  type: '' | BlueprintType;
}>({
  dynamicConfigurable: '',
  group: '',
  includeInternal: false,
  keyword: '',
  page: 1,
  size: 20,
  type: '',
});

const detailVisible = ref(false);
const detailBlueprint = ref<null | TaskBlueprint>(null);
const instanceDrawerRef = ref<InstanceType<typeof InstanceFormDrawer> | null>(
  null,
);

const groupOptions = computed(() => {
  const set = new Set<string>();
  for (const bp of allBlueprints.value) {
    if (bp.group) {
      set.add(bp.group);
    }
  }
  return [...set].sort();
});

const columns: PrimaryTableCol[] = [
  { colKey: 'displayName', minWidth: 210, title: '任务蓝图' },
  { colKey: 'group', title: '分组', width: 115 },
  { colKey: 'type', title: '蓝图类型', width: 120 },
  { colKey: 'description', ellipsis: true, minWidth: 230, title: '业务描述' },
  { colKey: 'stats', minWidth: 220, title: '关联实例状态' },
  { colKey: 'actions', fixed: 'right', title: '操作', width: 225 },
];

async function loadAllGroups() {
  allBlueprints.value = await fetchBlueprintsApi(true);
}

async function loadBlueprints() {
  loading.value = true;
  try {
    const res = await queryBlueprintsPageApi({
      dynamicConfigurable:
        filters.dynamicConfigurable === ''
          ? undefined
          : filters.dynamicConfigurable === 'true',
      group: filters.group || undefined,
      includeInternal: filters.includeInternal,
      keyword: filters.keyword.trim() || undefined,
      page: filters.page,
      size: filters.size,
      type: filters.type || undefined,
    });
    records.value = res.records;
    total.value = res.total;
  } finally {
    loading.value = false;
  }
}

function handleSearch() {
  filters.page = 1;
  void loadBlueprints();
}

function handleReset() {
  filters.keyword = '';
  filters.group = '';
  filters.type = '';
  filters.dynamicConfigurable = '';
  filters.includeInternal = false;
  filters.page = 1;
  void loadBlueprints();
}

function handlePageChange(pageInfo: PageInfo) {
  filters.page = pageInfo.current;
  filters.size = pageInfo.pageSize;
  void loadBlueprints();
}

function openDetail(row: TaskBlueprint) {
  detailBlueprint.value = row;
  detailVisible.value = true;
}

function goInstances(taskName: string) {
  void router.push({
    path: '/instances',
    query: { taskName },
  });
}

function openCreateInstance(row: TaskBlueprint) {
  instanceDrawerRef.value?.openCreate({
    blueprint: row,
    taskName: row.taskName,
  });
}

function handleInstanceCreated(payload: InstanceFormSuccessPayload) {
  void Promise.all([loadBlueprints(), loadAllGroups()]);
  const taskName = payload.instance.taskName;
  const instanceLabel =
    payload.instance.displayName || payload.instance.taskInstance;
  const notifyPromise = notification.success({
    closeBtn: true,
    content: `已为任务蓝图 [${taskName}] 创建动态实例 [${instanceLabel}]。`,
    duration: 6000,
    footer: () =>
      h('div', { class: 'mt-2 flex justify-end' }, [
        h(
          TButton,
          {
            onClick: () => {
              void notifyPromise.then((ins) => ins.close());
              goInstances(taskName);
            },
            size: 'small',
            theme: 'primary',
            variant: 'text',
          },
          () => '查看关联实例',
        ),
      ]),
    title: '动态任务实例创建成功',
  });
}

async function copyText(text: string) {
  try {
    await navigator.clipboard.writeText(text);
    void message.success('已复制到剪贴板');
  } catch {
    void message.warning('复制失败，请手动选中复制');
  }
}

let initialized = false;

onMounted(async () => {
  await Promise.all([loadAllGroups(), loadBlueprints()]);
  initialized = true;
});

onActivated(() => {
  if (!initialized) return;
  void loadBlueprints();
});
</script>

<template>
  <Page
    description="展示系统自动扫描发现的所有 db-scheduler 蓝图任务定义，支持按名称、分组、类型检索与分页管理"
    title="任务管理"
  >
    <template #extra>
      <TSpace>
        <TButton
          theme="default"
          variant="outline"
          @click="router.push('/instances')"
        >
          进入实例管理
        </TButton>
        <TButton :loading="loading" theme="primary" @click="loadBlueprints">
          刷新
        </TButton>
      </TSpace>
    </template>

    <TCard :bordered="true">
      <div class="mb-4 flex flex-wrap items-center gap-3">
        <TInput
          v-model="filters.keyword"
          class="w-64"
          clearable
          placeholder="搜索蓝图名称、taskName 或描述"
          @enter="handleSearch"
        />
        <TSelect
          v-model="filters.group"
          class="w-36"
          clearable
          filterable
          placeholder="任务分组"
          @change="handleSearch"
        >
          <TOption v-for="g in groupOptions" :key="g" :label="g" :value="g" />
        </TSelect>
        <TSelect
          v-model="filters.type"
          class="w-36"
          clearable
          placeholder="蓝图类型"
          @change="handleSearch"
        >
          <TOption label="动态周期" value="DYNAMIC_RECURRING" />
          <TOption label="静态周期" value="STATIC_RECURRING" />
          <TOption label="一次性任务" value="ONE_TIME" />
          <TOption label="自定义周期" value="PERSISTENT_CUSTOM" />
          <TOption label="自定义" value="CUSTOM" />
        </TSelect>
        <TSelect
          v-model="filters.dynamicConfigurable"
          class="w-36"
          clearable
          placeholder="支持动态配置"
          @change="handleSearch"
        >
          <TOption label="支持动态 Cron" value="true" />
          <TOption label="仅查看/触发" value="false" />
        </TSelect>
        <TCheckbox v-model="filters.includeInternal" @change="handleSearch">
          显示内置任务
        </TCheckbox>
        <TSpace size="small">
          <TButton theme="primary" @click="handleSearch">查询</TButton>
          <TButton theme="default" variant="outline" @click="handleReset">
            重置
          </TButton>
        </TSpace>
      </div>

      <TTable
        :columns="columns"
        :data="records"
        :loading="loading"
        :pagination="{
          current: filters.page,
          pageSize: filters.size,
          total,
          showJumper: true,
        }"
        empty="未扫描到符合条件的任务蓝图"
        hover
        row-key="taskName"
        size="medium"
        @page-change="handlePageChange"
      >
        <template #displayName="{ row }">
          <div class="flex items-center gap-1.5">
            <span class="font-medium">{{ row.displayName }}</span>
            <TTag
              v-if="row.systemInternal"
              size="small"
              theme="warning"
              variant="outline"
            >
              系统内置
            </TTag>
          </div>
          <div class="font-mono text-xs text-gray-400">{{ row.taskName }}</div>
        </template>

        <template #group="{ row }">
          <TTag size="small" theme="default" variant="outline">
            {{ row.group }}
          </TTag>
        </template>

        <template #type="{ row }">
          <TTag
            :theme="getBlueprintTypeMeta(row.type).theme"
            size="small"
            variant="light"
          >
            {{ getBlueprintTypeMeta(row.type).label }}
          </TTag>
        </template>

        <template #description="{ row }">
          <span v-if="row.description">{{ row.description }}</span>
          <span v-else class="text-xs text-gray-400">-</span>
        </template>

        <template #stats="{ row }">
          <TSpace size="small">
            <TTag
              class="cursor-pointer"
              size="small"
              theme="default"
              variant="outline"
              @click="goInstances(row.taskName)"
            >
              共 {{ row.totalInstances }}
            </TTag>
            <TTag
              v-if="row.runningCount > 0"
              size="small"
              theme="success"
              variant="light"
            >
              运行 {{ row.runningCount }}
            </TTag>
            <TTag
              v-if="row.scheduledCount > 0"
              size="small"
              theme="primary"
              variant="light"
            >
              待调度 {{ row.scheduledCount }}
            </TTag>
            <TTag
              v-if="row.failingCount > 0"
              size="small"
              theme="danger"
              variant="light"
            >
              异常 {{ row.failingCount }}
            </TTag>
            <TTag
              v-if="row.disabledCount > 0"
              size="small"
              theme="default"
              variant="light"
            >
              停用 {{ row.disabledCount }}
            </TTag>
          </TSpace>
        </template>

        <template #actions="{ row }">
          <TSpace size="small">
            <TButton
              size="small"
              theme="primary"
              variant="text"
              @click="goInstances(row.taskName)"
            >
              查看实例
            </TButton>
            <TButton
              v-if="row.dynamicConfigurable"
              size="small"
              theme="primary"
              variant="text"
              @click="openCreateInstance(row)"
            >
              新增实例
            </TButton>
            <TButton
              size="small"
              theme="default"
              variant="text"
              @click="openDetail(row)"
            >
              详情
            </TButton>
          </TSpace>
        </template>
      </TTable>
    </TCard>

    <!-- 蓝图详情抽屉 -->
    <TDrawer
      v-model:visible="detailVisible"
      :footer="false"
      header="任务蓝图详情"
      size="580px"
    >
      <div v-if="detailBlueprint" class="space-y-4 text-sm">
        <div
          class="grid grid-cols-2 gap-3 rounded-md bg-gray-50 p-3.5 dark:bg-gray-800/60"
        >
          <div>
            <span class="text-gray-400">显示名称：</span>
            <span class="font-medium">{{ detailBlueprint.displayName }}</span>
          </div>
          <div>
            <span class="text-gray-400">蓝图标识：</span>
            <span class="font-mono text-xs">{{ detailBlueprint.taskName }}</span>
          </div>
          <div>
            <span class="text-gray-400">任务分组：</span>
            <span>{{ detailBlueprint.group }}</span>
          </div>
          <div>
            <span class="text-gray-400">蓝图类型：</span>
            <TTag
              :theme="getBlueprintTypeMeta(detailBlueprint.type).theme"
              size="small"
              variant="light"
            >
              {{ getBlueprintTypeMeta(detailBlueprint.type).label }}
            </TTag>
          </div>
          <div class="col-span-2">
            <span class="text-gray-400">载荷类型（Data Class）：</span>
            <span class="font-mono text-xs">{{ detailBlueprint.dataClass }}</span>
          </div>
          <div class="col-span-2">
            <span class="text-gray-400">动态 Cron 支持：</span>
            <span>{{ detailBlueprint.dynamicConfigurable ? '支持（可在页面新增与修改实例）' : '否（由代码控制调度周期）' }}</span>
          </div>
        </div>

        <div>
          <div class="mb-1.5 font-medium">业务说明</div>
          <div class="rounded border border-gray-200 p-3 text-xs text-gray-600 dark:border-gray-700 dark:text-gray-300">
            {{ detailBlueprint.description || '未填写描述（可通过 @TaskMeta 注解补充）' }}
          </div>
        </div>

        <div>
          <div class="mb-1.5 font-medium">实例运行统计</div>
          <div class="grid grid-cols-4 gap-2 text-center text-xs">
            <div class="rounded bg-gray-50 p-2.5 dark:bg-gray-800">
              <div class="text-gray-400">运行中</div>
              <div class="mt-1 text-base font-semibold text-emerald-600">
                {{ detailBlueprint.runningCount }}
              </div>
            </div>
            <div class="rounded bg-gray-50 p-2.5 dark:bg-gray-800">
              <div class="text-gray-400">待调度</div>
              <div class="mt-1 text-base font-semibold text-blue-600">
                {{ detailBlueprint.scheduledCount }}
              </div>
            </div>
            <div class="rounded bg-gray-50 p-2.5 dark:bg-gray-800">
              <div class="text-gray-400">异常重试</div>
              <div class="mt-1 text-base font-semibold text-red-500">
                {{ detailBlueprint.failingCount }}
              </div>
            </div>
            <div class="rounded bg-gray-50 p-2.5 dark:bg-gray-800">
              <div class="text-gray-400">已停用</div>
              <div class="mt-1 text-base font-semibold text-gray-500">
                {{ detailBlueprint.disabledCount }}
              </div>
            </div>
          </div>
        </div>

        <div>
          <div class="mb-1.5 flex items-center justify-between">
            <span class="font-medium">参数 JSON 模板示例</span>
            <TButton
              v-if="detailBlueprint.paramExample"
              size="small"
              theme="primary"
              variant="text"
              @click="copyText(prettyFormatJson(detailBlueprint.paramExample))"
            >
              复制模板
            </TButton>
          </div>
          <pre
            v-if="detailBlueprint.paramExample"
            class="max-h-52 overflow-auto rounded bg-gray-900 p-3 text-xs text-gray-100"
          >{{ prettyFormatJson(detailBlueprint.paramExample) }}</pre>
          <div v-else class="text-xs text-gray-400">未配置参数示例</div>
        </div>

        <div class="flex justify-end gap-2 pt-2">
          <TButton
            theme="default"
            variant="outline"
            @click="
              detailVisible = false;
              goInstances(detailBlueprint.taskName);
            "
          >
            查看关联实例
          </TButton>
          <TButton
            v-if="detailBlueprint.dynamicConfigurable"
            theme="primary"
            @click="
              detailVisible = false;
              openCreateInstance(detailBlueprint);
            "
          >
            为此蓝图新建实例
          </TButton>
        </div>
      </div>
    </TDrawer>

    <!-- 公用动态实例新增抽屉 -->
    <InstanceFormDrawer
      ref="instanceDrawerRef"
      :blueprints="allBlueprints"
      :show-success-message="false"
      @success="handleInstanceCreated"
    />
  </Page>
</template>
