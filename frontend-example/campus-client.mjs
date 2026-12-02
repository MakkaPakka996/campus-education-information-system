/** Fetch client for Xia Ruichao. Use with a same-origin /api proxy in production. */
export class CampusError extends Error {
  constructor(status, data) {
    super(data.message || `HTTP ${status}`);
    this.name = 'CampusError';
    this.status = status;
    this.code = data.code || `HTTP_${status}`;
    this.fields = data.fields || [];
    this.requestId = data.requestId;
  }
}

export function createCampusClient(baseUrl = 'http://localhost:8085') {
  const base = baseUrl.replace(/\/$/, '');
  let csrf;
  let pendingCsrf;

  async function decode(response) {
    const text = await response.text();
    let data;
    try { data = text ? JSON.parse(text) : null; }
    catch { data = { message: 'The server returned an unexpected response.' }; }
    if (!response.ok) throw new CampusError(response.status, data || {});
    return data;
  }

  async function refreshCsrf() {
    if (!pendingCsrf) {
      pendingCsrf = fetch(`${base}/api/v1/auth/csrf`, { credentials: 'include' })
        .then(decode).then(data => { csrf = data; return data; })
        .finally(() => { pendingCsrf = undefined; });
    }
    return pendingCsrf;
  }

  async function request(method, path, body, form = false) {
    const headers = {};
    if (!['GET', 'HEAD', 'OPTIONS'].includes(method)) {
      const token = csrf || await refreshCsrf();
      headers[token.headerName] = token.token;
    }
    if (body !== undefined) {
      headers['Content-Type'] = form ? 'application/x-www-form-urlencoded' : 'application/json';
    }
    const response = await fetch(`${base}/api/v1${path}`, {
      method, headers, credentials: 'include',
      body: body === undefined ? undefined : form ? new URLSearchParams(body) : JSON.stringify(body),
    });
    try { return await decode(response); }
    catch (error) {
      if (error.status === 401 || error.code === 'CSRF_INVALID') csrf = undefined;
      // Never blindly retry writes: the UI must resolve conflicts and show validation errors.
      throw error;
    }
  }

  return {
    request,
    refreshCsrf,
    async login(loginName, password) {
      csrf = undefined;
      await refreshCsrf();
      const me = await request('POST', '/auth/login', { loginName, password }, true);
      csrf = undefined;
      await refreshCsrf();
      return me; // Redirect to password-change screen if mustChangePassword === true.
    },
    async changePassword(currentPassword, newPassword) {
      await request('POST', '/auth/password', { currentPassword, newPassword });
      csrf = undefined; // All sessions are revoked; return to sign-in screen.
    },
    async logout() {
      try { await request('POST', '/auth/logout'); }
      finally { csrf = undefined; }
    },
    me: () => request('GET', '/me'),
    offerings: (query = {}) => request('GET', `/offerings?${new URLSearchParams(query)}`),
    enroll: id => request('POST', `/offerings/${id}/enrollments`),
    drop: id => request('DELETE', `/me/enrollments/${id}`),
    myGrades: () => request('GET', '/me/grades'),
  };
}
