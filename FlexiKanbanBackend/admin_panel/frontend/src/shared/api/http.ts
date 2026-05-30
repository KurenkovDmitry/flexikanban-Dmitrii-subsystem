export class HttpError extends Error {
  status: number;
  payload: unknown;

  constructor(message: string, status: number, payload: unknown) {
    super(message);
    this.name = 'HttpError';
    this.status = status;
    this.payload = payload;
  }
}

function decodeHtmlError(text: string, status: number): string {
  const titleMatch = text.match(/<title[^>]*>(.*?)<\/title>/i);
  const headingMatch = text.match(/<h1[^>]*>(.*?)<\/h1>/i);
  const rawMessage = headingMatch?.[1] || titleMatch?.[1] || '';
  const message = rawMessage.replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ').trim();

  if (status === 401) {
    return 'Сессия админки истекла. Выполните вход повторно.';
  }
  if (status === 403) {
    return 'Доступ запрещён. Проверьте права или повторно разблокируйте доступ.';
  }
  if (status === 404) {
    return 'Запрошенный ресурс не найден.';
  }
  if (message) {
    return `${message} (HTTP ${status})`;
  }
  return `HTTP ${status}`;
}

/**
 * Load JSON from the admin backend and normalize common auth/session failures.
 */
export async function requestJson<T>(url: string, init: RequestInit = {}): Promise<T> {
  const response = await fetch(url, {
    credentials: 'same-origin',
    ...init,
  });

  if (response.redirected && response.url.includes('/admin/login')) {
    throw new HttpError('Сессия админки истекла. Выполните вход повторно.', 401, null);
  }

  const contentType = response.headers.get('content-type') || '';
  let payload: unknown = null;

  if (contentType.includes('application/json')) {
    payload = await response.json().catch(() => null);
  } else {
    const text = await response.text();
    if (text.includes('<html') && text.includes('/admin/login')) {
      throw new HttpError('Сессия админки истекла. Выполните вход повторно.', 401, text);
    }
    if (text) {
      payload = text.includes('<html') ? decodeHtmlError(text, response.status) : text;
    }
  }

  if (!response.ok) {
    const message =
      typeof payload === 'object' && payload && 'error' in payload
        ? String((payload as { error?: string }).error || `HTTP ${response.status}`)
        : typeof payload === 'string' && payload
          ? payload
          : `HTTP ${response.status}`;
    throw new HttpError(message, response.status, payload);
  }

  return (payload ?? {}) as T;
}

/**
 * Send a JSON body to the backend and parse the JSON response.
 */
export function sendJson<T>(url: string, method: string, body?: unknown): Promise<T> {
  return requestJson<T>(url, {
    method,
    headers: {
      'Content-Type': 'application/json',
    },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
}

/**
 * Send multipart form-data to the backend and parse the JSON response.
 */
export function sendFormData<T>(url: string, method: string, body: FormData): Promise<T> {
  return requestJson<T>(url, {
    method,
    body,
  });
}
