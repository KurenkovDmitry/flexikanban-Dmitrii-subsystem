interface SwaggerRequest {
  url: string;
  headers?: Record<string, string>;
}

interface SwaggerUiConfig {
  url: string;
  domNode: Element;
  layout: string;
  docExpansion: string;
  deepLinking: boolean;
  persistAuthorization: boolean;
  requestInterceptor?: (request: SwaggerRequest) => SwaggerRequest;
}

interface SwaggerUiInstance {
  destroy?: () => void;
}

type SwaggerUiBundle = (config: SwaggerUiConfig) => SwaggerUiInstance;

declare global {
  interface Window {
    SwaggerUIBundle?: SwaggerUiBundle;
  }
}

const SWAGGER_SCRIPT_ID = 'fk-swagger-ui-script';
const SWAGGER_STYLE_ID = 'fk-swagger-ui-style';
let swaggerAssetsPromise: Promise<SwaggerUiBundle> | null = null;

function ensureSwaggerStylesheet(): void {
  if (document.getElementById(SWAGGER_STYLE_ID)) {
    return;
  }

  const link = document.createElement('link');
  link.id = SWAGGER_STYLE_ID;
  link.rel = 'stylesheet';
  link.href = 'https://unpkg.com/swagger-ui-dist@5/swagger-ui.css';
  document.head.appendChild(link);
}

/**
 * Load Swagger UI assets on demand so monitoring can render native docs without legacy iframe pages.
 */
export function loadSwaggerUiBundle(): Promise<SwaggerUiBundle> {
  if (typeof window === 'undefined') {
    return Promise.reject(new Error('Swagger UI недоступен вне браузера.'));
  }

  if (typeof window.SwaggerUIBundle === 'function') {
    ensureSwaggerStylesheet();
    return Promise.resolve(window.SwaggerUIBundle);
  }

  if (swaggerAssetsPromise) {
    return swaggerAssetsPromise;
  }

  swaggerAssetsPromise = new Promise<SwaggerUiBundle>((resolve, reject) => {
    ensureSwaggerStylesheet();

    const existingScript = document.getElementById(SWAGGER_SCRIPT_ID) as HTMLScriptElement | null;
    if (existingScript) {
      existingScript.addEventListener('load', () => {
        if (typeof window.SwaggerUIBundle === 'function') {
          resolve(window.SwaggerUIBundle);
          return;
        }
        reject(new Error('Swagger UI bundle загружен без глобального SwaggerUIBundle.'));
      });
      existingScript.addEventListener('error', () => reject(new Error('Не удалось загрузить Swagger UI bundle.')));
      return;
    }

    const script = document.createElement('script');
    script.id = SWAGGER_SCRIPT_ID;
    script.async = true;
    script.src = 'https://unpkg.com/swagger-ui-dist@5/swagger-ui-bundle.js';
    script.onload = () => {
      if (typeof window.SwaggerUIBundle === 'function') {
        resolve(window.SwaggerUIBundle);
        return;
      }
      reject(new Error('Swagger UI bundle загружен без глобального SwaggerUIBundle.'));
    };
    script.onerror = () => reject(new Error('Не удалось загрузить Swagger UI bundle.'));
    document.head.appendChild(script);
  });

  return swaggerAssetsPromise;
}
