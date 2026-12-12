<script setup>
import { computed, ref } from 'vue';
import { api } from '../api.js';
import { notify } from '../notice.js';
import { PAGE_REFRESH_MILLIS, usePoll } from '../poll.js';
import PageState from '../components/PageState.vue';

const { data: view, error, set } = usePoll(api.users, PAGE_REFRESH_MILLIS);

// Users and Jasper's mail agents in one list, by name. A user's name links to their page; their
// address is shown under it, unless it is exactly what the link already says. Agents aren't accounts: no mail, quota or
// sessions of their own, and no page.
const rows = computed(() => {
  if (!view.value) {
    return [];
  }
  const users = view.value.users.map((u) => ({ ...u, key: `user:${u.username}`, shown: u.fullName || u.address }));
  const agents = (view.value.agents || []).map((a) => ({
    ...a, key: `agent:${a.name}`, agent: true, shown: a.name.charAt(0).toUpperCase() + a.name.slice(1),
  }));
  // In the order they're shown: by the name on the first line.
  return [...users, ...agents].sort((a, b) => a.shown.localeCompare(b.shown));
});

// The user a test message is being sent to, while it is.
const sending = ref(null);
const sendError = ref(null);

async function sendTest(username) {
  sending.value = username;
  sendError.value = null;
  try {
    await api.sendTestMessage(username);
    notify(`Jasper sent ${username} a test message.`);
    // Its message count, at once.
    set(await api.users());
  } catch (e) {
    sendError.value = e.message;
  } finally {
    sending.value = null;
  }
}
</script>

<template>
  <h1>Users</h1>
  <p class="sub">Every account that can log in to this server, and the mail agents built into it. Changes last until the server restarts, when users are loaded from configuration again.</p>
  <p class="toolbar"><router-link class="button" :to="{ name: 'new-user' }">New user</router-link></p>
  <PageState :data="view" :error="error">
    <p v-if="sendError" class="warnings" role="alert">{{ sendError }}</p>
    <div v-if="rows.length" class="scroll">
      <table class="users">
        <thead>
          <tr><th>User</th><th>Status</th><th class="num">Messages</th><th class="num">Storage</th><th>Quota</th><th class="num">Sessions</th><th>Last login</th><th></th></tr>
        </thead>
        <tbody>
          <template v-for="u in rows" :key="u.key">
            <tr v-if="u.agent" class="agent">
              <td :title="`${u.name}@ at every local domain`"><span class="dot"></span><strong>{{ u.shown }}</strong><span class="muted address">&lt;{{ u.address }}&gt;</span></td>
              <td><span class="pill agent">Agent</span></td>
              <td class="num muted">–</td>
              <td class="num muted">–</td>
              <td class="muted">–</td>
              <td class="num muted">–</td>
              <td class="muted">–</td>
              <td></td>
            </tr>
            <tr v-else :class="{ disabled: !u.enabled }">
              <td><span :class="['dot', { on: u.sessions > 0 }]"></span><router-link :to="{ name: 'user', params: { username: u.username } }"><strong>{{ u.fullName || u.username }}</strong></router-link><span v-if="u.address !== (u.fullName || u.username)" class="muted address">&lt;{{ u.address }}&gt;</span></td>
              <td><span v-if="!u.enabled" class="pill disabled">Disabled</span><template v-else>Enabled</template> <span v-if="u.admin" class="pill admin">Administrator</span></td>
              <td class="num">{{ u.messages }}</td>
              <td class="num">{{ u.storageUsed }}</td>
              <td>{{ u.storageLimit }}</td>
              <td class="num">{{ u.sessions }}</td>
              <td>{{ u.lastLogin }}</td>
              <td><button type="button" class="small" :disabled="sending !== null" :title="`Jasper puts a test message in ${u.username}'s INBOX`" @click="sendTest(u.username)">{{ sending === u.username ? 'Sending…' : 'Send test' }}</button></td>
            </tr>
          </template>
        </tbody>
      </table>
    </div>
    <p v-else class="muted">No users. Create one, or add users to <code>jasper.users</code>.</p>
  </PageState>
</template>
