import type { RouteRecordRaw } from 'vue-router';

const routes: RouteRecordRaw[] = [
  {
    component: () => import('#/views/schedule/dashboard/index.vue'),
    meta: {
      affixTab: true,
      icon: 'lucide:layout-dashboard',
      order: 1,
      title: '调度概览',
    },
    name: 'ScheduleDashboard',
    path: '/dashboard',
  },
  {
    component: () => import('#/views/schedule/blueprints/index.vue'),
    meta: {
      icon: 'lucide:boxes',
      order: 2,
      title: '任务管理',
    },
    name: 'ScheduleBlueprints',
    path: '/tasks',
  },
  {
    component: () => import('#/views/schedule/instances/index.vue'),
    meta: {
      fullPathKey: false,
      icon: 'lucide:clock-4',
      order: 3,
      title: '实例管理',
    },
    name: 'ScheduleInstances',
    path: '/instances',
  },
  {
    component: () => import('#/views/schedule/logs/index.vue'),
    meta: {
      fullPathKey: false,
      icon: 'lucide:scroll-text',
      order: 4,
      title: '调度日志',
    },
    name: 'ScheduleLogs',
    path: '/logs',
  },
  {
    component: () => import('#/views/schedule/alerts/index.vue'),
    meta: {
      icon: 'lucide:bell-ring',
      order: 5,
      title: '告警通道',
    },
    name: 'ScheduleAlerts',
    path: '/alerts',
  },
];

export default routes;
