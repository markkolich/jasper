<script setup>
import { api } from '../api.js';
import { PAGE_REFRESH_MILLIS, usePoll } from '../poll.js';
import PageState from '../components/PageState.vue';

const { data: server, error } = usePoll(api.server, PAGE_REFRESH_MILLIS);

const list = (addresses, none) => (addresses.length ? addresses.join(', ') : none);
</script>

<template>
  <h1>Server</h1>
  <p class="sub">What this mail server is listening on, how it is secured, and how many accounts it serves.</p>
  <PageState :data="server" :error="error">
    <div class="grid">
      <div>
        <h3>General</h3>
        <table>
          <tr><td class="label">Server name</td><td><code>{{ server.serverName }}</code></td></tr>
          <tr><td class="label">Version</td><td>{{ server.version }} (build {{ server.buildNumber }})</td></tr>
          <tr><td class="label">Built</td><td>{{ server.buildTimestamp }}</td></tr>
          <tr><td class="label">Started</td><td>{{ server.started }}</td></tr>
          <tr><td class="label">Up time</td><td>{{ server.uptime }}</td></tr>
        </table>
      </div>
      <div>
        <h3>Accounts and storage</h3>
        <table>
          <tr><td class="label">Users</td><td><router-link :to="{ name: 'users' }">{{ server.users }}</router-link></td></tr>
          <tr><td class="label">Administrators</td><td>{{ server.admins }}</td></tr>
          <tr><td class="label">Mailbox storage</td><td>{{ server.mailboxBackend }}</td></tr>
        </table>
      </div>
      <div>
        <h3>IMAP</h3>
        <table>
          <tr><td class="label">Listeners</td><td><code>{{ list(server.imapListeners, 'None') }}</code><template v-if="server.startTls"> <span class="pill">STARTTLS</span></template></td></tr>
          <tr><td class="label">Implicit TLS listeners</td><td><code v-if="server.imapsListeners.length">{{ list(server.imapsListeners) }}</code><span v-else class="muted">None</span></td></tr>
          <tr><td class="label">Encryption required to log in</td><td>{{ server.requireSsl ? 'Yes' : 'No' }}</td></tr>
          <tr><td class="label">Open connections</td><td>{{ server.connections }}</td></tr>
        </table>
      </div>
      <div>
        <h3>SMTP</h3>
        <table>
          <tr><td class="label">Submission listeners</td><td><code v-if="server.smtpListeners.length">{{ list(server.smtpListeners) }}</code><span v-else class="muted">None</span><template v-if="server.smtpStartTls"> <span class="pill">STARTTLS</span></template></td></tr>
          <tr><td class="label">Implicit TLS listeners</td><td><code v-if="server.smtpsListeners.length">{{ list(server.smtpsListeners) }}</code><span v-else class="muted">None</span></td></tr>
          <tr><td class="label">Outgoing mail</td><td>Delivered to this server's users only; mail for anyone else is discarded</td></tr>
        </table>
      </div>
      <div>
        <h3>Java runtime</h3>
        <table>
          <tr><td class="label">Java version</td><td>{{ server.javaVersion }}</td></tr>
          <tr><td class="label">Operating system</td><td>{{ server.operatingSystem }}</td></tr>
          <tr><td class="label">Heap memory</td><td>{{ server.heapUsed }} used of {{ server.heapMax }}</td></tr>
        </table>
      </div>
    </div>
  </PageState>
</template>
