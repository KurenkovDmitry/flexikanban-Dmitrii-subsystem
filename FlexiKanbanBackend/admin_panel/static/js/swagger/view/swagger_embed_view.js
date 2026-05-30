export function getSwaggerElements() {
  return {
    root: document.getElementById('swagger-ui'),
    tokenInput: document.getElementById('auth-token'),
    applyButton: document.getElementById('auth-apply'),
    clearButton: document.getElementById('auth-clear'),
  };
}

export function renderLoadError(root, message) {
  if (!root) {
    return;
  }
  root.innerHTML = '';
  const block = document.createElement('div');
  block.className = 'swagger-load-error';
  block.textContent = `Failed to load spec:\n${String(message || 'Unknown error')}`;
  root.appendChild(block);
}
