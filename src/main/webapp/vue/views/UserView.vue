<script setup>
import { computed, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { api, links } from '../api.js';
import { notify, notifyAfterNavigation } from '../notice.js';
import { PAGE_REFRESH_MILLIS, usePoll } from '../poll.js';
import PageState from '../components/PageState.vue';
import UsageMeter from '../components/UsageMeter.vue';

// The router remounts this view for each user (App.vue keys it by path), so the name is fixed.
const route = useRoute();
const router = useRouter();
const username = route.params.username;

const { data: user, error, set } = usePoll(() => api.user(username), PAGE_REFRESH_MILLIS);
const missing = computed(() => error.value && error.value.status === 404);

const tabs = [
  { id: 'general', label: 'General' },
  { id: 'quota', label: 'Quota' },
  { id: 'mailboxes', label: 'Mailboxes' },
  { id: 'sessions', label: 'Sessions' },
];
const tab = computed(() => (tabs.some((t) => t.id === route.query.tab) ? route.query.tab : 'general'));

// The forms hold their own copy of what they edit, taken from the first load, so the page's
// refreshes (usage, sessions) never overwrite what is being typed. A save refills only the form
// that was saved: an edit left unsaved on another tab stays.
const fullName = ref('');
const enabled = ref(true);
const admin = ref(false);
const storageMegabytes = ref('');
const messages = ref('');

function fillGeneral(u) {
  fullName.value = u.fullName || '';
  enabled.value = u.enabled;
  admin.value = u.admin;
}
function fillQuota(u) {
  storageMegabytes.value = u.quota.storageLimitMegabytes ?? '';
  messages.value = u.quota.messagesLimitValue ?? '';
}
const stop = watch(user, (u) => {
  if (u) {
    fillGeneral(u);
    fillQuota(u);
    stop();
  }
});

const busy = ref(false);
const saveError = ref(null);

// Runs one change: its error shows above the form, and its confirmation under the header once
// the page shows what changed. The user is loaded again here and handed to the poller (see
// poll.js: a refresh already under way may have read the state from before the change).
async function save(change, confirmation, refill = () => {}) {
  busy.value = true;
  saveError.value = null;
  try {
    await change();
    const changed = await api.user(username);
    set(changed);
    refill(changed);
    notify(confirmation);
  } catch (e) {
    saveError.value = e.message;
  } finally {
    busy.value = false;
  }
}

const saveGeneral = () => save(
  () => api.updateUser(username, { fullName: fullName.value.trim() || null, enabled: enabled.value, admin: admin.value }),
  'Your changes were saved.',
  fillGeneral,
);

// An empty field is no limit.
const limit = (value) => (value === '' || value === null ? null : Number(value));

const saveQuota = () => save(
  () => api.setQuota(username, limit(storageMegabytes.value), limit(messages.value)),
  'The quota was updated.',
  fillQuota,
);

function disconnect() {
  if (window.confirm(`Disconnect all of ${username}'s IMAP sessions?`)) {
    save(() => api.disconnect(username), 'All IMAP sessions for this user were disconnected.');
  }
}

async function remove() {
  const mail = `${user.value.quota.messagesUsed} message(s), ${user.value.quota.storageUsed}`;
  if (!window.confirm(`Delete ${username}? This disconnects their mail clients and permanently removes all of their folders and mail: ${mail}. This can't be undone.`)) {
    return;
  }
  busy.value = true;
  saveError.value = null;
  try {
    await api.deleteUser(username);
    notifyAfterNavigation('The user and all of their mail were deleted.');
    router.push({ name: 'users' });
  } catch (e) {
    saveError.value = e.message;
  } finally {
    busy.value = false;
  }
}
</script>

<template>
  <template v-if="missing">
    <h1>Not found</h1>
    <p class="sub">No user <code>{{ username }}</code>. <router-link :to="{ name: 'users' }">All users</router-link></p>
  </template>
  <template v-else>
    <h1><span :class="['dot', { on: user && user.sessions.length > 0 }]"></span>{{ username }} <span v-if="user && user.admin" class="pill admin">Administrator</span> <span v-if="user && !user.enabled" class="pill disabled">Disabled</span></h1>
    <PageState :data="user" :error="error">
      <p class="sub">Created {{ user.created }} &middot; last login {{ user.lastLogin }} &middot; <a :href="links.mobileconfig(username)">{{ username }}.mobileconfig</a></p>
      <nav class="tabs">
        <!-- The tabs differ only by query, which the router doesn't count: it would mark all five as the current page. -->
        <router-link v-for="t in tabs" :key="t.id" :to="{ query: t.id === 'general' ? {} : { tab: t.id } }" :class="{ active: tab === t.id }" :aria-current="tab === t.id ? 'page' : null">{{ t.label }}</router-link>
      </nav>
      <p v-if="saveError" class="warnings" role="alert">{{ saveError }}</p>

      <form v-if="tab === 'general'" class="form" @submit.prevent="saveGeneral">
        <label class="field"><span>Full name</span><input v-model="fullName" type="text" name="fullName" autocomplete="off"></label>
        <label class="check"><input v-model="enabled" type="checkbox" name="enabled" :disabled="user.self"> Account enabled (can log in over IMAP, SMTP and to Remote Manager)</label>
        <label class="check"><input v-model="admin" type="checkbox" name="admin" :disabled="user.self"> Administrator (can log in to Remote Manager)</label>
        <p v-if="user.self" class="note">This is your own account, so you can't disable it or remove its administrator rights.</p>
        <p class="note">Disabling an account disconnects its mail clients.</p>
        <div class="actions"><button type="submit" class="primary" :disabled="busy">Save</button></div>
        <h2>Mail client setup</h2>
        <p class="note"><a :href="links.mobileconfig(username)">{{ username }}.mobileconfig</a> sets this account up in Apple Mail on iOS and macOS: servers, ports and username, plus the server's certificate when it is self-signed. The device asks for the password when the profile is installed.</p>
        <template v-if="!user.self">
          <h2>Delete</h2>
          <p class="note">Disconnects the user's mail clients and permanently removes all of their folders and mail.</p>
          <div class="actions"><button type="button" class="danger" :disabled="busy" @click="remove">Delete user…</button></div>
        </template>
      </form>

      <form v-else-if="tab === 'quota'" class="form" @submit.prevent="saveQuota">
        <table class="usage">
          <tr><td class="label">Storage</td><td><UsageMeter :percent="user.quota.storagePercent" /></td><td>{{ user.quota.storageUsed }} of {{ user.quota.storageLimit }}</td></tr>
          <tr><td class="label">Messages</td><td><UsageMeter :percent="user.quota.messagesPercent" /></td><td>{{ user.quota.messagesUsed }} of {{ user.quota.messagesLimit }}</td></tr>
        </table>
        <label class="field"><span>Storage limit (MB)</span><input v-model="storageMegabytes" type="number" name="storageMegabytes" min="0" step="1" inputmode="numeric"><small>Leave empty for unlimited</small></label>
        <label class="field"><span>Message limit</span><input v-model="messages" type="number" name="messages" min="0" step="1" inputmode="numeric"><small>Leave empty for unlimited</small></label>
        <p class="note">When a limit is reached, new mail is refused (IMAP APPEND fails with OVERQUOTA) until messages are deleted.</p>
        <div class="actions"><button type="submit" class="primary" :disabled="busy">Save</button></div>
      </form>

      <template v-else-if="tab === 'mailboxes'">
        <p class="note">This user's folders. Mail clients create, rename and delete folders; the special-use folders are labelled so clients know where to put sent mail, drafts, and so on.</p>
        <table v-if="user.mailboxes.length">
          <thead><tr><th>Folder</th><th>Special use</th><th class="num">Messages</th><th class="num">Unread</th></tr></thead>
          <tbody>
            <tr v-for="m in user.mailboxes" :key="m.name">
              <td><strong>{{ m.name }}</strong></td>
              <td><code v-if="m.specialUse">{{ m.specialUse }}</code></td>
              <td class="num">{{ m.messages }}</td>
              <td class="num">{{ m.unseen }}</td>
            </tr>
          </tbody>
        </table>
        <p v-else class="muted">No folders.</p>
      </template>

      <template v-else>
        <p class="note">Mail clients currently connected as this user. Most clients keep more than one connection open.</p>
        <table v-if="user.sessions.length">
          <thead><tr><th>Remote address</th><th>Listener</th><th>Connected</th><th>Encrypted</th></tr></thead>
          <tbody>
            <tr v-for="(s, i) in user.sessions" :key="i">
              <td><code>{{ s.remoteAddress }}</code></td>
              <td>{{ s.listener }}</td>
              <td>{{ s.connectedAt }}</td>
              <td>{{ s.encrypted ? 'Yes' : 'No' }}</td>
            </tr>
          </tbody>
        </table>
        <p v-else class="muted">No open IMAP sessions.</p>
        <div v-if="user.sessions.length" class="actions"><button type="button" :disabled="busy" @click="disconnect">Disconnect all</button></div>
      </template>
    </PageState>
  </template>
</template>
