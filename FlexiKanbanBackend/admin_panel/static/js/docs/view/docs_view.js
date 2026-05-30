import { DOCS_PLACEHOLDER_TEXT } from '../types/docs_types.js';

export function renderDocsPlaceholder(container) {
  if (!container) {
    return;
  }
  container.innerHTML = `<p class="docs-placeholder">${DOCS_PLACEHOLDER_TEXT}</p>`;
}
