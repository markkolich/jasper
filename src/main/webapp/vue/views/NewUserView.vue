<script setup>
import { inject, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { api } from '../api.js';
import { notifyAfterNavigation } from '../notice.js';

const refresh = inject('refresh');
const router = useRouter();

const username = ref('');
const fullName = ref('');
const password = ref('');
const confirmPassword = ref('');
const admin = ref(false);
const busy = ref(false);
const error = ref(null);

// Nothing here to refresh: clear the footer's refresh note the previous page left.
onMounted(() => {
  refresh.intervalMillis = 0;
  refresh.updatedAt = null;
});

async function submit() {
  error.value = null;
  if (password.value !== confirmPassword.value) {
    error.value = 'The passwords do not match.';
    return;
  }
  busy.value = true;
  try {
    const created = await api.createUser({
      username: username.value.trim(),
      fullName: fullName.value.trim() || null,
      password: password.value,
      admin: admin.value,
    });
    notifyAfterNavigation('The user was created, and their default folders were set up.');
    router.push({ name: 'user', params: { username: created.username } });
  } catch (e) {
    error.value = e.message;
  } finally {
    busy.value = false;
  }
}
</script>

<template>
  <h1>New user</h1>
  <p class="sub">Creates an account that can log in over IMAP and send through SMTP. Its default folders (INBOX, Sent, Drafts, ...) are set up immediately.</p>
  <form class="form" @submit.prevent="submit">
    <p v-if="error" class="warnings" role="alert">{{ error }}</p>
    <label class="field"><span>Username</span><input v-model="username" type="text" name="username" autocomplete="off" autocapitalize="none" autofocus required><small>e.g. mark or mark@example.com</small></label>
    <label class="field"><span>Full name</span><input v-model="fullName" type="text" name="fullName" autocomplete="off"><small>Optional</small></label>
    <label class="field"><span>Password</span><input v-model="password" type="password" name="password" autocomplete="new-password" required><small>At least 8 characters</small></label>
    <label class="field"><span>Confirm password</span><input v-model="confirmPassword" type="password" name="confirmPassword" autocomplete="new-password" required></label>
    <label class="check"><input v-model="admin" type="checkbox" name="admin"> Administrator (can log in to Remote Manager)</label>
    <div class="actions">
      <button type="submit" class="primary" :disabled="busy">Create user</button>
      <router-link class="button" :to="{ name: 'users' }">Cancel</router-link>
    </div>
  </form>
</template>
