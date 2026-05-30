export async function requestJson(url, init = {}) {
  const response = await fetch(url, init);
  const contentType = response.headers.get('content-type') || '';

  let payload = null;
  if (contentType.includes('application/json')) {
    try {
      payload = await response.json();
    } catch (_) {
      payload = null;
    }
  } else {
    const text = await response.text();
    if (text) {
      try {
        payload = JSON.parse(text);
      } catch (_) {
        payload = { raw: text };
      }
    }
  }

  if (!response.ok) {
    const message = payload?.error || payload?.message || payload?.raw || `HTTP ${response.status}`;
    const error = new Error(message);
    error.status = response.status;
    error.payload = payload;
    throw error;
  }

  return payload || {};
}
