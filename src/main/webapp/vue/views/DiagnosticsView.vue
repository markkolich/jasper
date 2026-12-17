<script setup>
import { api, links } from '../api.js';
import { PAGE_REFRESH_MILLIS, usePoll } from '../poll.js';
import PageState from '../components/PageState.vue';

const { data: view, error } = usePoll(api.diagnostics, PAGE_REFRESH_MILLIS);

// The same records as JSON, for scripts and for a closer look.
const apis = [
  { label: 'These pages', paths: ['/admin/server', '/admin/users', '/admin/config', '/admin/diagnostics'] },
  { label: 'Status', paths: ['/status'] },
];
</script>

<template>
  <h1>Diagnostics</h1>
  <p class="sub">The running server's internals. Counts and timings are since Jasper started.</p>
  <PageState :data="view" :error="error">
    <div class="grid">
      <div>
        <h2>Server</h2>
        <table class="facts"><tr v-for="r in view.server" :key="r.label"><td class="label">{{ r.label }}</td><td><code>{{ r.value }}</code></td></tr></table>
        <h2>Mail</h2>
        <table class="facts"><tr v-for="r in view.mail" :key="r.label"><td class="label">{{ r.label }}</td><td>{{ r.value }}</td></tr></table>
        <h2>APIs</h2>
        <table class="facts">
          <tr v-for="a in apis" :key="a.label">
            <td class="label">{{ a.label }}</td>
            <td><template v-for="(path, i) in a.paths" :key="path"><template v-if="i > 0">, </template><a :href="links.api(path)">api/v1{{ path }}</a></template></td>
          </tr>
        </table>
      </div>
      <div>
        <h2>JVM</h2>
        <table class="facts"><tr v-for="r in view.jvm" :key="r.label"><td class="label">{{ r.label }}</td><td><code>{{ r.value }}</code></td></tr></table>
      </div>
    </div>
    <h2>Metrics</h2>
    <p class="note">Recorded by Apache JAMES as mail clients use the server: a timer per IMAP and SMTP command, and more.</p>
    <div v-if="view.metrics.length" class="scroll">
      <table class="wide">
        <thead><tr><th>Name</th><th>Type</th><th class="num">Count</th><th>Value</th></tr></thead>
        <tbody>
          <tr v-for="m in view.metrics" :key="m.name"><td><code>{{ m.name }}</code></td><td>{{ m.type }}</td><td class="num">{{ m.count ?? '' }}</td><td>{{ m.value }}</td></tr>
        </tbody>
      </table>
    </div>
    <p v-else class="muted">Nothing recorded yet.</p>
  </PageState>
</template>
