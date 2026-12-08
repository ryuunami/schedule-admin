import { requestClient } from './request';

export type BlueprintType =
  | 'CUSTOM'
  | 'DYNAMIC_RECURRING'
  | 'ONE_TIME'
  | 'PERSISTENT_CUSTOM'
  | 'STATIC_RECURRING';

export type InstanceStatus = 'DISABLED' | 'FAILING' | 'RUNNING' | 'SCHEDULED';
export type ExecutionStatus = 'DEAD' | 'FAILED' | 'SUCCESS';
export type TriggerType = 'MANUAL' | 'SCHEDULED';
export type AlertChannelType = 'DINGTALK' | 'WEBHOOK';

export interface PageResult<T> {
  page: number;
  records: T[];
  size: number;
  total: number;
}

export interface PublicConfigResp {
  authEnabled: boolean;
  title: string;
  version: string;
}

export interface LoginResp {
  accessKey: string;
  expiresAt: string;
  token: string;
}

export interface CurrentUserResp {
  accessKey: string;
  authEnabled: boolean;
}

export interface TaskBlueprint {
  dataClass: string;
  description: string;
  disabledCount: number;
  displayName: string;
  dynamicConfigurable: boolean;
  failingCount: number;
  group: string;
  paramExample: string;
  runningCount: number;
  scheduledCount: number;
  systemInternal: boolean;
  taskName: string;
  totalInstances: number;
  type: BlueprintType;
}

export interface JobInstanceView {
  alertChannelIds?: null | string;
  alertEnabled?: boolean | null;
  alertFailThreshold?: null | number;
  blueprintDisplayName: string;
  blueprintType: BlueprintType;
  consecutiveFailures: number;
  cronExpression?: null | string;
  displayName: string;
  dynamicConfigurable: boolean;
  enabled: boolean;
  group: string;
  lastFailure?: null | string;
  lastSuccess?: null | string;
  nextExecutionTime?: null | string;
  picked: boolean;
  pickedBy?: null | string;
  remark?: null | string;
  status: InstanceStatus;
  taskInstance: string;
  taskName: string;
  taskParams?: null | string;
  timeoutThresholdMs?: null | number;
  timeZone?: null | string;
  updatedBy?: null | string;
  updatedTime?: null | string;
}

export interface JobInstanceRequest {
  alertChannelIds?: null | string;
  alertEnabled?: boolean | null;
  alertFailThreshold?: null | number;
  cronExpression: string;
  displayName?: string;
  enabled?: boolean;
  remark?: string;
  taskInstance: string;
  taskName: string;
  taskParams?: string;
  timeoutThresholdMs?: null | number;
  timeZone?: string;
}

export interface CronPreviewResult {
  cronExpression: string;
  errorMessage?: null | string;
  nextExecutionTimes: string[];
  timeZone: string;
  valid: boolean;
}

export interface ExecutionLog {
  createdTime?: string;
  displayName?: null | string;
  durationMs: number;
  endTime: string;
  exceptionClass?: null | string;
  exceptionMessage?: null | string;
  exceptionStacktrace?: null | string;
  executionTime: string;
  id: number | string;
  pickedBy?: null | string;
  startTime: string;
  status: ExecutionStatus;
  taskInstance: string;
  taskName: string;
  taskParams?: null | string;
  triggerType: TriggerType;
}

export interface DailyTrendPoint {
  date: string;
  failed: number;
  success: number;
  total: number;
}

export interface DashboardSummary {
  dailyTrends: DailyTrendPoint[];
  disabledInstances: number;
  failingInstances: number;
  recentFailures: ExecutionLog[];
  runningInstances: number;
  scheduledInstances: number;
  todayAvgDurationMs: number;
  todayFailedExecutions: number;
  todaySuccessExecutions: number;
  todaySuccessRate: number;
  todayTotalExecutions: number;
  totalBlueprints: number;
  totalInstances: number;
}

export interface AlertChannel {
  atAll: boolean;
  atMobiles?: null | string;
  channelId: string;
  channelName: string;
  channelType: AlertChannelType;
  cooldownMinutes: number;
  createdTime?: string;
  defaultChannel: boolean;
  enabled: boolean;
  notifyOnDead: boolean;
  notifyOnFailure: boolean;
  notifyOnRecovery: boolean;
  notifyOnSuccess: boolean;
  readOnly: boolean;
  secret?: null | string;
  updatedTime?: string;
  webhookUrl: string;
}

export interface AlertChannelRequest {
  atAll?: boolean;
  atMobiles?: string;
  channelId?: string;
  channelName: string;
  channelType: AlertChannelType;
  cooldownMinutes?: number;
  defaultChannel?: boolean;
  enabled?: boolean;
  notifyOnDead?: boolean;
  notifyOnFailure?: boolean;
  notifyOnRecovery?: boolean;
  notifyOnSuccess?: boolean;
  secret?: string;
  webhookUrl: string;
}

// ---------- 认证与配置 ----------
export function fetchPublicConfigApi() {
  return requestClient.get<PublicConfigResp>('/public/config');
}

export function scheduleLoginApi(data: {
  accessKey: string;
  secretKey: string;
}) {
  return requestClient.post<LoginResp>('/auth/login', data);
}

export function fetchCurrentUserApi() {
  return requestClient.get<CurrentUserResp>('/auth/me');
}

// ---------- 概览与蓝图 ----------
export function fetchDashboardSummaryApi() {
  return requestClient.get<DashboardSummary>('/dashboard/summary');
}

export function fetchBlueprintsApi(includeInternal = false) {
  return requestClient.get<TaskBlueprint[]>('/blueprints', {
    params: { includeInternal },
  });
}

export function queryBlueprintsPageApi(params: {
  dynamicConfigurable?: boolean;
  group?: string;
  includeInternal?: boolean;
  keyword?: string;
  page?: number;
  size?: number;
  type?: BlueprintType;
}) {
  return requestClient.get<PageResult<TaskBlueprint>>('/blueprints/page', {
    params,
  });
}

// ---------- 任务实例 ----------
export function queryInstancesApi(params: {
  enabled?: boolean;
  includeInternal?: boolean;
  keyword?: string;
  page?: number;
  size?: number;
  status?: InstanceStatus;
  taskName?: string;
}) {
  return requestClient.get<PageResult<JobInstanceView>>('/instances', {
    params,
  });
}

export function createInstanceApi(data: JobInstanceRequest) {
  return requestClient.post<JobInstanceView>('/instances', data);
}

export function updateInstanceApi(
  taskName: string,
  taskInstance: string,
  data: JobInstanceRequest,
) {
  return requestClient.put<JobInstanceView>(
    `/instances/${encodeURIComponent(taskName)}/${encodeURIComponent(taskInstance)}`,
    data,
  );
}

export function enableInstanceApi(taskName: string, taskInstance: string) {
  return requestClient.post<JobInstanceView>(
    `/instances/${encodeURIComponent(taskName)}/${encodeURIComponent(taskInstance)}/enable`,
  );
}

export function disableInstanceApi(taskName: string, taskInstance: string) {
  return requestClient.post<JobInstanceView>(
    `/instances/${encodeURIComponent(taskName)}/${encodeURIComponent(taskInstance)}/disable`,
  );
}

export function triggerInstanceApi(taskName: string, taskInstance: string) {
  return requestClient.post<void>(
    `/instances/${encodeURIComponent(taskName)}/${encodeURIComponent(taskInstance)}/trigger`,
  );
}

export function deleteInstanceApi(taskName: string, taskInstance: string) {
  return requestClient.delete<void>(
    `/instances/${encodeURIComponent(taskName)}/${encodeURIComponent(taskInstance)}`,
  );
}

export function previewCronApi(data: {
  count?: number;
  cronExpression: string;
  timeZone?: string;
}) {
  return requestClient.post<CronPreviewResult>('/cron/preview', data);
}

// ---------- 执行日志 ----------
export function queryLogsApi(params: {
  keyword?: string;
  page?: number;
  size?: number;
  startFrom?: string;
  startTo?: string;
  status?: ExecutionStatus;
  taskInstance?: string;
  taskName?: string;
  triggerType?: TriggerType;
}) {
  return requestClient.get<PageResult<ExecutionLog>>('/logs', { params });
}

export function fetchLogDetailApi(id: number | string) {
  return requestClient.get<ExecutionLog>(`/logs/${id}`);
}

// ---------- 告警通道 ----------
export function fetchAlertChannelsApi() {
  return requestClient.get<AlertChannel[]>('/alert/channels');
}

export function createAlertChannelApi(data: AlertChannelRequest) {
  return requestClient.post<AlertChannel>('/alert/channels', data);
}

export function updateAlertChannelApi(
  channelId: string,
  data: AlertChannelRequest,
) {
  return requestClient.put<AlertChannel>(
    `/alert/channels/${encodeURIComponent(channelId)}`,
    data,
  );
}

export function deleteAlertChannelApi(channelId: string) {
  return requestClient.delete<void>(
    `/alert/channels/${encodeURIComponent(channelId)}`,
  );
}

export function testAlertChannelApi(channelId: string) {
  return requestClient.post<void>(
    `/alert/channels/${encodeURIComponent(channelId)}/test`,
  );
}
