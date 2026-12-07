import { createRouter, createWebHistory } from 'vue-router';
import HomeView from './views/HomeView.vue';
import { afterPageLeave } from '@beedywool/kit/lib/pageLeave';
import { pageKey } from '@beedywool/kit/lib/settingsTabs';

// meta.title: the page's title; meta.tabs: one page whatever its tab (/settings/general)
export const router = createRouter({
    history: createWebHistory(),
    routes: [
        { path: '/', name: 'home', component: HomeView },
        {
            path: '/limits',
            name: 'limits',
            component: () => import('./views/LimitsView.vue'),
            meta: { title: 'Limits' },
        },
        { path: '/stats', name: 'stats', component: () => import('./views/StatsView.vue'), meta: { title: 'Stats' } },
        {
            path: '/report',
            name: 'report',
            component: () => import('./views/ReportView.vue'),
            meta: { title: 'Report' },
        },
        {
            path: '/settings/:tab?',
            name: 'settings',
            component: () => import('./views/SettingsView.vue'),
            meta: { title: 'Settings', tabs: true },
        },
        { path: '/:rest(.*)*', redirect: '/' },
    ],
    scrollBehavior: (to, from, saved) =>
        pageKey(to) === pageKey(from) ? undefined : afterPageLeave().then(() => saved ?? { top: 0 }),
});
