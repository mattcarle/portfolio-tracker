export type Role = 'ADMIN' | 'USER';

export interface UserInfo {
  username: string;
  role: Role;
}

export interface SessionStatus {
  setupRequired: boolean;
  user: UserInfo | null;
}

export interface AdminUser {
  id: number;
  username: string;
  email: string | null;
  role: Role;
  active: boolean;
  createdAt: string;
}

export interface SecurityResult {
  name: string;
  identifiers: {
    symbol: string;
    isin: string | null;
    sedol: string | null;
    cusip: string | null;
  };
  type: string | null;
  exchange: string | null;
  currency: string | null;
}

export class ApiError extends Error {
  constructor(
    public status: number,
    message: string,
    public fieldErrors: Record<string, string> = {},
  ) {
    super(message);
  }
}

/** Spring sets the XSRF-TOKEN cookie; state-changing requests must echo it in a header. */
function csrfToken(): string | undefined {
  const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
  return match ? decodeURIComponent(match[1]) : undefined;
}

interface RequestOptions {
  json?: unknown;
  form?: Record<string, string>;
}

async function request<T>(method: 'GET' | 'POST', url: string, options: RequestOptions = {}): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json' };
  let body: BodyInit | undefined;

  if (options.json !== undefined) {
    headers['Content-Type'] = 'application/json';
    body = JSON.stringify(options.json);
  } else if (options.form) {
    body = new URLSearchParams(options.form); // browser sets the form content type
  }
  if (method !== 'GET') {
    const token = csrfToken();
    if (token) headers['X-XSRF-TOKEN'] = token;
  }

  let response: Response;
  try {
    response = await fetch(url, { method, headers, body, credentials: 'same-origin' });
  } catch {
    throw new ApiError(0, 'Cannot reach the server. Please try again.');
  }

  if (!response.ok) {
    let message = `Request failed (${response.status})`;
    let fieldErrors: Record<string, string> = {};
    try {
      const data = await response.json();
      if (typeof data.message === 'string' && data.message) message = data.message;
      if (data.fieldErrors) fieldErrors = data.fieldErrors;
    } catch {
      /* non-JSON error body */
    }
    throw new ApiError(response.status, message, fieldErrors);
  }

  if (response.status === 204) return undefined as T;
  const text = await response.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

export const api = {
  status: () => request<SessionStatus>('GET', '/api/auth/status'),
  login: (username: string, password: string) =>
    request<UserInfo>('POST', '/api/auth/login', { form: { username, password } }),
  logout: () => request<void>('POST', '/api/auth/logout'),
  setup: (password: string) => request<{ message: string }>('POST', '/api/auth/setup', { json: { password } }),
  register: (email: string, password: string) =>
    request<{ message: string }>('POST', '/api/auth/register', { json: { email, password } }),
  verify: (token: string) => request<{ message: string }>('POST', '/api/auth/verify', { json: { token } }),
  forgotPassword: (email: string) =>
    request<{ message: string }>('POST', '/api/auth/forgot-password', { json: { email } }),
  validateResetToken: (token: string) =>
    request<{ valid: boolean }>('GET', `/api/auth/reset-password/validate?token=${encodeURIComponent(token)}`),
  resetPassword: (token: string, password: string) =>
    request<{ message: string }>('POST', '/api/auth/reset-password', { json: { token, password } }),
  listUsers: () => request<AdminUser[]>('GET', '/api/users'),
  searchSecurities: (q: string) =>
    request<SecurityResult[]>('GET', `/api/securities/search?q=${encodeURIComponent(q)}`),
};
