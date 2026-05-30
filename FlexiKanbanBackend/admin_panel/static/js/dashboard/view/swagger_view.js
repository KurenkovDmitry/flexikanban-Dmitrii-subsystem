export function createSwaggerView() {
  const overlay = document.getElementById('swagger-overlay');
  const frame = document.getElementById('swagger-overlay-frame');
  const title = document.getElementById('swagger-overlay-title');
  const closeButton = document.getElementById('swagger-overlay-close');
  const expandButtons = Array.from(document.querySelectorAll('.swagger-expand'));

  if (!overlay || !frame || !title || !closeButton || expandButtons.length === 0) {
    return null;
  }

  function open(url, label) {
    frame.src = url;
    title.textContent = label;
    overlay.hidden = false;
    overlay.classList.add('swagger-overlay--open');
  }

  function close() {
    overlay.classList.remove('swagger-overlay--open');
    frame.src = 'about:blank';
    overlay.hidden = true;
  }

  return {
    bindExpand(handler) {
      expandButtons.forEach((button) => {
        button.addEventListener('click', () => handler(button.dataset.src, button.dataset.label));
      });
    },
    bindClose(handler) {
      closeButton.addEventListener('click', handler);
      overlay.addEventListener('click', (event) => {
        if (event.target.dataset.overlayClose !== undefined) {
          handler();
        }
      });
    },
    open,
    close,
    isOpen() {
      return !overlay.hidden;
    },
  };
}
