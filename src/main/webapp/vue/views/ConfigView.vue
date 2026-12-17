<script setup>
import { api } from '../api.js';
import { usePoll } from '../poll.js';
import PageState from '../components/PageState.vue';

// The configuration only changes with a restart, so this loads it once.
const { data: view, error } = usePoll(api.config);
</script>

<template>
  <h1>Configuration</h1>
  <p class="sub">The settings Jasper started with. Those set outside its defaults show where. Changes take a restart, except a renewed TLS certificate; users changed in Remote Manager aren't written back to the file.</p>
  <PageState :data="view" :error="error">
    <div class="grid">
      <div v-for="section in view.sections" :key="section.name">
        <h2>{{ section.name }}</h2>
        <table class="facts config">
          <tr v-for="setting in section.settings" :key="setting.key" :class="{ set: setting.source !== 'default' }">
            <td class="label">{{ setting.label }}<br><code class="key">{{ setting.key }}</code></td>
            <td><code>{{ setting.value }}</code><template v-if="setting.source !== 'default'"> <span class="pill src">{{ setting.source }}</span></template></td>
          </tr>
        </table>
      </div>
    </div>
  </PageState>
</template>
