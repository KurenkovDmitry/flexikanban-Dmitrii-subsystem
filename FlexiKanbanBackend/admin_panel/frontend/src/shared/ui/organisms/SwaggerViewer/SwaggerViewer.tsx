import { useEffect, useRef, useState } from 'react';

import { loadSwaggerUiBundle } from '../../../lib/load-swagger-ui';
import type { SwaggerSourceConfig } from '../../../types/app';

import './SwaggerViewer.scss';

interface SwaggerViewerProps {
  source: SwaggerSourceConfig;
}

function normalizeToken(value: string): string {
  const trimmed = value.trim();
  if (!trimmed) {
    return '';
  }
  return trimmed.toLowerCase().startsWith('bearer ') ? trimmed : `Bearer ${trimmed}`;
}

function storageKey(slug: string): string {
  return `swagger.auth.${slug}`;
}

export function SwaggerViewer({ source }: SwaggerViewerProps) {
  const viewerRef = useRef<HTMLDivElement | null>(null);
  const [draftToken, setDraftToken] = useState('');
  const [token, setToken] = useState('');
  const [error, setError] = useState('');

  useEffect(() => {
    if (typeof window === 'undefined') {
      return;
    }

    const persisted = window.localStorage.getItem(storageKey(source.slug)) || '';
    const normalized = normalizeToken(persisted);
    setDraftToken(normalized);
    setToken(normalized);
  }, [source.slug]);

  useEffect(() => {
    let disposed = false;
    let instance: { destroy?: () => void } | undefined;

    async function mountSwagger() {
      if (!viewerRef.current) {
        return;
      }

      setError('');
      viewerRef.current.innerHTML = '';

      try {
        const SwaggerUIBundle = await loadSwaggerUiBundle();
        if (disposed || !viewerRef.current) {
          return;
        }

        instance = SwaggerUIBundle({
          url: source.specUrl,
          domNode: viewerRef.current,
          layout: 'BaseLayout',
          docExpansion: 'list',
          deepLinking: true,
          persistAuthorization: true,
          requestInterceptor: (request) => {
            if (token) {
              request.headers = request.headers || {};
              request.headers.Authorization = token;
            }
            return request;
          },
        });
      } catch (nextError) {
        setError(nextError instanceof Error ? nextError.message : 'Не удалось загрузить Swagger UI.');
      }
    }

    void mountSwagger();

    return () => {
      disposed = true;
      instance?.destroy?.();
      if (viewerRef.current) {
        viewerRef.current.innerHTML = '';
      }
    };
  }, [source.slug, source.specUrl, token]);

  function applyToken() {
    const normalized = normalizeToken(draftToken);
    setDraftToken(normalized);
    setToken(normalized);
    if (typeof window !== 'undefined') {
      if (normalized) {
        window.localStorage.setItem(storageKey(source.slug), normalized);
      } else {
        window.localStorage.removeItem(storageKey(source.slug));
      }
    }
  }

  function clearToken() {
    setDraftToken('');
    setToken('');
    if (typeof window !== 'undefined') {
      window.localStorage.removeItem(storageKey(source.slug));
    }
  }

  return (
    <div className="swagger-viewer">
      <div className="swagger-viewer__toolbar">
        <label className="swagger-viewer__label" htmlFor={`swagger-token-${source.slug}`}>
          Bearer токен
        </label>
        <input
          id={`swagger-token-${source.slug}`}
          className="swagger-viewer__input"
          type="text"
          value={draftToken}
          onChange={(event) => setDraftToken(event.target.value)}
          onKeyDown={(event) => {
            if (event.key === 'Enter') {
              event.preventDefault();
              applyToken();
            }
          }}
          placeholder="Bearer ..."
          autoComplete="off"
        />
        <button type="button" className="swagger-viewer__button" onClick={applyToken}>
          Применить
        </button>
        <button type="button" className="swagger-viewer__button swagger-viewer__button--secondary" onClick={clearToken}>
          Очистить
        </button>
      </div>

      {error ? <div className="swagger-viewer__error">{error}</div> : null}
      <div ref={viewerRef} className="swagger-viewer__root" />
    </div>
  );
}
