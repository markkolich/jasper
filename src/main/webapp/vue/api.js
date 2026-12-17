// A small client for Jasper's JSON API under /api/v1. Each Remote Manager page has a route under
// /api/v1/admin that serves exactly the record the page draws (jasper.components.views.View),
// already formatted, and the changes a page makes go to the routes beside it. All of them need
// an administrator's username and password (HTTP Basic). There is no login page: the browser
// asks for the two itself the first time the server answers 401, then sends them with every
// request until it is closed.

let base = '/api/v1';

export function configure(path) {
  base = `${path}/api/v1`;
}

export class ApiError extends Error {
  constructor(status, message) {
    super(message);
    this.status = status;
  }
}

// Changes send JSON, which no form on another site can, and which a script elsewhere can't send
// without the browser first asking Jasper (which doesn't agree).
async function request(method, path, body) {
  const init = { method, cache: 'no-store' };
  if (body !== undefined) {
    init.headers = { 'Content-Type': 'application/json' };
    init.body = JSON.stringify(body);
  }
  const response = await fetch(base + path, init);
  const text = await response.text();
  let json = null;
  try {
    json = text ? JSON.parse(text) : null;
  } catch (e) {
    // Not JSON: a proxy's error page, say. The status below says what went wrong.
  }
  if (!response.ok) {
    // A 401 gets this far only once the browser's own prompt was cancelled.
    if (response.status === 401) {
      throw new ApiError(401, 'Not logged in; reload the page to log in as an administrator');
    }
    throw new ApiError(response.status, (json && json.message) || `Request failed (HTTP ${response.status}).`);
  }
  return json;
}

const get = (path) => request('GET', path);

const user = (username) => `/admin/users/${encodeURIComponent(username)}`;

export const api = {
  server: () => get('/admin/server'),
  users: () => get('/admin/users'),
  user: (username) => get(user(username)),
  createUser: (account) => request('POST', '/admin/users', account),
  updateUser: (username, properties) => request('PUT', user(username), properties),
  // A null limit is unlimited.
  setQuota: (username, storageMegabytes, messages) => request('PUT', `${user(username)}/quota`, { storageMegabytes, messages }),
  // Closes the user's open IMAP connections; their mail clients connect again by themselves.
  disconnect: (username) => request('DELETE', `${user(username)}/sessions`),
  deleteUser: (username) => request('DELETE', user(username)),
  // Jasper's own agent puts a test message in the user's INBOX.
  sendTestMessage: (username) => request('POST', `${user(username)}/test-message`, {}),
  config: () => get('/admin/config'),
  diagnostics: () => get('/admin/diagnostics'),
  // Every message of every user; the mailboxes stay.
  clearAllMail: () => request('DELETE', '/admin/messages'),
};

// Links that leave the app: profiles to download, and raw JSON. A plain link, so the browser saves the file;
// it sends the administrator's username and password by itself.
export const links = {
  mobileconfig: (username) => `${base}${user(username)}/mobileconfig`,
  // Raw JSON, e.g. api('/admin/diagnostics').
  api: (path) => `${base}${path}`,
};
