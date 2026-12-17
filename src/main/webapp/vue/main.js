import { createApp } from 'vue';
import { createRouter, createWebHistory } from 'vue-router';

import App from './App.vue';
import ServerView from './views/ServerView.vue';
import UsersView from './views/UsersView.vue';
import NewUserView from './views/NewUserView.vue';
import UserView from './views/UserView.vue';
import ConfigView from './views/ConfigView.vue';
import DiagnosticsView from './views/DiagnosticsView.vue';
import UtilitiesView from './views/UtilitiesView.vue';
import NotFoundView from './views/NotFoundView.vue';
import { configure } from './api.js';
import { advance } from './notice.js';
import './style.css';

// The FreeMarker index page puts the server's settings on #app as data attributes.
const mount = document.getElementById('app');
const settings = {
  contextPath: mount.dataset.contextPath || '',
  version: mount.dataset.version,
  buildNumber: mount.dataset.buildNumber,
  serverName: mount.dataset.serverName,
};

// meta.section is the navigation entry each page sits under; meta.title its window title.
// "/new-user" is not "/users/new": a user may be named "new".
const router = createRouter({
  history: createWebHistory(`${settings.contextPath}/`),
  routes: [
    { path: '/', name: 'server', component: ServerView, meta: { section: 'server' } },
    { path: '/server', redirect: { name: 'server' } },
    { path: '/users', name: 'users', component: UsersView, meta: { section: 'users', title: 'Users' } },
    { path: '/new-user', name: 'new-user', component: NewUserView, meta: { section: 'users', title: 'New user' } },
    {
      path: '/users/:username',
      name: 'user',
      component: UserView,
      meta: { section: 'users', title: (route) => route.params.username },
    },
    { path: '/utilities', name: 'utilities', component: UtilitiesView, meta: { section: 'utilities', title: 'Utilities' } },
    { path: '/config', name: 'config', component: ConfigView, meta: { section: 'config', title: 'Configuration' } },
    {
      path: '/diagnostics',
      name: 'diagnostics',
      component: DiagnosticsView,
      meta: { section: 'diagnostics', title: 'Diagnostics' },
    },
    { path: '/:pathMatch(.*)*', name: 'not-found', component: NotFoundView, meta: { title: 'Not found' } },
  ],
  scrollBehavior: (to, from, saved) => saved || { top: 0 },
});

router.afterEach((to) => {
  const title = typeof to.meta.title === 'function' ? to.meta.title(to) : to.meta.title;
  document.title = title ? `${title} · Jasper Mail` : 'Jasper Mail';
  advance();
});

configure(settings.contextPath);

createApp(App, { settings }).use(router).mount(mount);
