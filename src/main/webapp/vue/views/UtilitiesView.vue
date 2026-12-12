<script setup>
import { inject, onMounted, ref } from 'vue';
import { api } from '../api.js';
import { notify } from '../notice.js';

const refresh = inject('refresh');

const busy = ref(false);
const error = ref(null);

// Nothing here refreshes: clear the footer's note the previous page left.
onMounted(() => {
  refresh.intervalMillis = 0;
  refresh.updatedAt = null;
});

const plural = (count, one, many) => `${count.toLocaleString()} ${count === 1 ? one : many}`;

async function clearAllMail() {
  if (!window.confirm('Delete every message in every mailbox of every user? This can\'t be undone.')) {
    return;
  }
  busy.value = true;
  error.value = null;
  try {
    const cleared = await api.clearAllMail();
    notify(`Deleted ${plural(cleared.messages, 'message', 'messages')} from ${plural(cleared.mailboxes, 'mailbox', 'mailboxes')} of ${plural(cleared.users, 'user', 'users')}.`);
  } catch (e) {
    error.value = e.message;
  } finally {
    busy.value = false;
  }
}
</script>

<template>
  <h1>Utilities</h1>
  <p class="sub">Housekeeping for the whole server.</p>
  <p v-if="error" class="warnings" role="alert">{{ error }}</p>
  <h2>Delete all mail</h2>
  <p class="note">Deletes every message in every mailbox of every user. The mailboxes themselves stay, and connected mail clients see the messages disappear. This can't be undone.</p>
  <div class="actions"><button type="button" class="danger" :disabled="busy" @click="clearAllMail">{{ busy ? 'Deleting…' : 'Delete all Mail' }}</button></div>
</template>
