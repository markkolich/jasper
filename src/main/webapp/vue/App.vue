<script setup>
import { computed, provide, reactive } from 'vue';
import { useRoute } from 'vue-router';
import { notice } from './notice.js';

const props = defineProps({ settings: { type: Object, required: true } });
provide('settings', props.settings);

// Each page's poller (poll.js) says when it last loaded, and how often it reloads.
const refresh = reactive({ updatedAt: null, intervalMillis: 0 });
provide('refresh', refresh);

const route = useRoute();

const sections = [
  { section: 'server', label: 'Server', to: { name: 'server' } },
  { section: 'users', label: 'Users', to: { name: 'users' } },
  { section: 'utilities', label: 'Utilities', to: { name: 'utilities' } },
  { section: 'config', label: 'Configuration', to: { name: 'config' } },
  { section: 'diagnostics', label: 'Diagnostics', to: { name: 'diagnostics' } },
];

const updated = computed(() => refresh.updatedAt && refresh.updatedAt.toLocaleTimeString([], { hour12: false }));
</script>

<template>
  <header>
    <div class="bar">
      <div class="top">
        <router-link class="brand" :to="{ name: 'server' }">📬 Jasper Mail</router-link>
      </div>
      <nav>
        <router-link v-for="s in sections" :key="s.section" :to="s.to" :class="{ active: route.meta.section === s.section }">{{ s.label }}</router-link>
      </nav>
    </div>
  </header>
  <main>
    <p v-if="notice.message" class="notice" role="status">{{ notice.message }}</p>
    <!-- Keyed by path, not the whole URL: a user's tabs (?tab=) are one page. -->
    <router-view :key="route.path" />
  </main>
  <footer>
    <p>Jasper {{ settings.version }} ({{ settings.buildNumber }}) on {{ settings.serverName }}<template v-if="updated"> &middot; {{ updated }}</template><template v-if="refresh.intervalMillis > 0">, refreshes every {{ refresh.intervalMillis / 1000 }}s</template></p>
    <p>Crafted with ❤️ by <a href="https://mark.koli.ch/" target="_blank" rel="noopener noreferrer">Mark S. Kolich</a>. Powered by <a href="https://james.apache.org/" target="_blank" rel="noopener noreferrer">Apache JAMES</a>.</p>
    <p>Jasper is free &amp; open-source on <a href="https://github.com/markkolich/jasper" target="_blank" rel="noopener noreferrer">GitHub</a>.</p>
  </footer>
</template>
