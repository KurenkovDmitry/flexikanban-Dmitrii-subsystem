import type { AppTheme } from '../types/theme';

export const DEFAULT_APP_THEME: AppTheme = 'light';
const THEME_STORAGE_KEY = 'fk_admin_theme';

/**
 * Normalize a raw theme value to one of the supported presets.
 */
export function normalizeTheme(value?: string | null): AppTheme {
  return value === 'legacy' ? 'legacy' : 'light';
}

/**
 * Read the persisted admin theme from local storage.
 */
export function loadStoredTheme(): AppTheme {
  if (typeof window === 'undefined') {
    return DEFAULT_APP_THEME;
  }

  try {
    return normalizeTheme(window.localStorage.getItem(THEME_STORAGE_KEY));
  } catch {
    return DEFAULT_APP_THEME;
  }
}

/**
 * Persist the selected admin theme.
 */
export function storeTheme(theme: AppTheme): void {
  if (typeof window === 'undefined') {
    return;
  }

  try {
    window.localStorage.setItem(THEME_STORAGE_KEY, theme);
  } catch {
    // Ignore storage issues and keep the current in-memory theme.
  }
}

/**
 * Apply the theme to the root document so SCSS variables can react to it.
 */
export function applyTheme(theme: AppTheme): void {
  if (typeof document === 'undefined') {
    return;
  }

  document.documentElement.dataset.theme = theme;
  if (document.body) {
    document.body.dataset.theme = theme;
  }
}

/**
 * Append the current theme to a relative or absolute URL.
 */
export function withThemeQuery(url: string, theme: AppTheme): string {
  if (!url) {
    return url;
  }

  if (typeof window === 'undefined') {
    return url;
  }

  try {
    const resolvedUrl = new URL(url, window.location.origin);
    resolvedUrl.searchParams.set('theme', theme);

    if (resolvedUrl.origin === window.location.origin) {
      return `${resolvedUrl.pathname}${resolvedUrl.search}${resolvedUrl.hash}`;
    }
    return resolvedUrl.toString();
  } catch {
    return url;
  }
}
