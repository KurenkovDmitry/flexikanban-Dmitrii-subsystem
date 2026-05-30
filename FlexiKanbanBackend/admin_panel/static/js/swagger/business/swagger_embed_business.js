import { loadSpec } from '../api/swagger_embed_api.js';
import { PROXIED_HOSTS } from '../types/swagger_embed_types.js';
import { getSwaggerElements, renderLoadError } from '../view/swagger_embed_view.js';

const body = document.body;
const specUrl = body?.dataset?.specUrl || '';
const slug = body?.dataset?.slug || '';

if (specUrl && slug) {
  const storageKey = `swagger.auth.${slug}`;
  const { root, tokenInput, applyButton, clearButton } = getSwaggerElements();
  const params = new URLSearchParams(window.location.search);

  const normalizeToken = (value) => {
    const trimmed = (value || '').trim();
    if (!trimmed) {
      return '';
    }
    return trimmed.toLowerCase().startsWith('bearer ') ? trimmed : `Bearer ${trimmed}`;
  };

  const persistedToken = params.get('token') || localStorage.getItem(storageKey) || '';
  let authToken = normalizeToken(persistedToken);
  if (tokenInput && authToken) {
    tokenInput.value = authToken;
  }

  function setToken(value) {
    authToken = normalizeToken(value);
    if (tokenInput) {
      tokenInput.value = authToken;
    }
    if (authToken) {
      localStorage.setItem(storageKey, authToken);
    } else {
      localStorage.removeItem(storageKey);
    }
  }

  if (applyButton && tokenInput) {
    applyButton.addEventListener('click', () => setToken(tokenInput.value));
  }
  if (clearButton) {
    clearButton.addEventListener('click', () => setToken(''));
  }
  if (tokenInput) {
    tokenInput.addEventListener('keydown', (event) => {
      if (event.key === 'Enter') {
        event.preventDefault();
        setToken(tokenInput.value);
      }
    });
  }

  function rewriteUrl(rawUrl) {
    try {
      const target = new URL(rawUrl, window.location.href);
      const sameHost = target.hostname === window.location.hostname;
      if (!sameHost || PROXIED_HOSTS.includes(target.hostname)) {
        target.protocol = window.location.protocol;
        target.hostname = window.location.hostname;
        target.port = '';
      }
      return target.toString();
    } catch (_error) {
      return rawUrl;
    }
  }

  window.addEventListener('load', async () => {
    let spec = null;
    try {
      spec = await loadSpec(specUrl, rewriteUrl);
    } catch (error) {
      console.error('Failed to load spec', error);
      renderLoadError(root, error?.message || error);
      return;
    }

    if (typeof SwaggerUIBundle !== 'function') {
      renderLoadError(root, 'SwaggerUIBundle is not loaded');
      return;
    }

    SwaggerUIBundle({
      spec: spec || undefined,
      url: spec ? undefined : specUrl,
      dom_id: '#swagger-ui',
      layout: 'BaseLayout',
      docExpansion: 'list',
      deepLinking: true,
      persistAuthorization: true,
      requestInterceptor: (request) => {
        request.url = rewriteUrl(request.url);
        if (authToken) {
          request.headers = request.headers || {};
          request.headers.Authorization = authToken;
        }
        return request;
      },
    });
  });
}
