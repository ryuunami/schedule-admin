import type {
  BlueprintType,
  ExecutionStatus,
  InstanceStatus,
  TriggerType,
} from '#/api/schedule';

import dayjs from 'dayjs';

export function formatDateTime(val?: null | string): string {
  if (!val) return '-';
  const d = dayjs(val);
  return d.isValid() ? d.format('YYYY-MM-DD HH:mm:ss') : val;
}

export function formatDuration(ms?: null | number): string {
  if (ms === null || ms === undefined) return '-';
  if (ms < 1000) return `${ms} ms`;
  if (ms < 60_000) return `${(ms / 1000).toFixed(2)} s`;
  const min = Math.floor(ms / 60_000);
  const sec = ((ms % 60_000) / 1000).toFixed(1);
  return `${min}m ${sec}s`;
}

export function getBlueprintTypeMeta(type: BlueprintType): {
  label: string;
  theme: 'default' | 'primary' | 'success' | 'warning';
} {
  switch (type) {
    case 'DYNAMIC_RECURRING': {
      return { label: '动态周期', theme: 'primary' };
    }
    case 'ONE_TIME': {
      return { label: '一次性任务', theme: 'warning' };
    }
    case 'PERSISTENT_CUSTOM': {
      return { label: '自定义周期', theme: 'success' };
    }
    case 'STATIC_RECURRING': {
      return { label: '静态周期', theme: 'default' };
    }
    default: {
      return { label: '自定义', theme: 'default' };
    }
  }
}

export function getInstanceStatusMeta(status: InstanceStatus): {
  label: string;
  theme: 'danger' | 'default' | 'primary' | 'success' | 'warning';
} {
  switch (status) {
    case 'DISABLED': {
      return { label: '已停用', theme: 'default' };
    }
    case 'FAILING': {
      return { label: '异常重试', theme: 'danger' };
    }
    case 'RUNNING': {
      return { label: '执行中', theme: 'success' };
    }
    case 'SCHEDULED': {
      return { label: '待调度', theme: 'primary' };
    }
  }
}

export function getExecutionStatusMeta(status: ExecutionStatus): {
  label: string;
  theme: 'danger' | 'success' | 'warning';
} {
  switch (status) {
    case 'DEAD': {
      return { label: '心跳超时', theme: 'warning' };
    }
    case 'FAILED': {
      return { label: '执行失败', theme: 'danger' };
    }
    case 'SUCCESS': {
      return { label: '执行成功', theme: 'success' };
    }
  }
}

export function getTriggerTypeLabel(type: TriggerType): string {
  return type === 'MANUAL' ? '手动触发' : '定时调度';
}

export function prettyFormatJson(raw?: null | string): string {
  if (!raw) return '';
  try {
    return JSON.stringify(JSON.parse(raw), null, 2);
  } catch {
    return raw;
  }
}

export const COMMON_CRON_PRESETS = [
  { cron: '0 * * * * *', label: '每分钟' },
  { cron: '0 */5 * * * *', label: '每5分钟' },
  { cron: '0 */15 * * * *', label: '每15分钟' },
  { cron: '0 0 * * * *', label: '每小时整点' },
  { cron: '0 0 0 * * *', label: '每天 00:00' },
  { cron: '0 0 2 * * *', label: '每天 02:00' },
  { cron: '0 0 9 * * MON-FRI', label: '工作日 09:00' },
];

export const COMMON_TIME_ZONES = [
  'Asia/Shanghai',
  'UTC',
  'Asia/Tokyo',
  'Asia/Singapore',
  'Europe/London',
  'America/New_York',
];
