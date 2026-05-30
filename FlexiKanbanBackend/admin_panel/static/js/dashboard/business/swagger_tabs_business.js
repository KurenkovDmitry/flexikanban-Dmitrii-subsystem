export function initSwaggerTabsBusiness() {
  const tabs = Array.from(document.querySelectorAll('.swagger-tab'));
  if (!tabs.length) {
    return;
  }

  const frame = document.getElementById('swagger-active-frame');
  const placeholder = document.getElementById('swagger-tabs-placeholder');
  const openLink = document.getElementById('swagger-open-tab');
  const fsBtn = document.getElementById('swagger-fullscreen-btn');
  const label = document.getElementById('swagger-active-label');

  function activate(tab) {
    tabs.forEach((item) => item.classList.remove('swagger-tab--active'));
    tab.classList.add('swagger-tab--active');

    const embedUrl = tab.dataset.embed;
    const openUrl = tab.dataset.open;
    const tabLabel = tab.dataset.label || '';

    if (label) {
      label.textContent = tabLabel;
    }

    if (embedUrl) {
      if (frame) {
        frame.src = embedUrl;
        frame.hidden = false;
      }
      if (placeholder) {
        placeholder.hidden = true;
      }
      if (fsBtn) {
        fsBtn.dataset.src = embedUrl;
        fsBtn.dataset.label = tabLabel;
        fsBtn.hidden = false;
      }
    } else {
      if (frame) {
        frame.src = 'about:blank';
        frame.hidden = true;
      }
      if (placeholder) {
        placeholder.hidden = false;
      }
      if (fsBtn) {
        fsBtn.hidden = true;
      }
    }

    if (openLink) {
      if (openUrl) {
        openLink.href = openUrl;
        openLink.hidden = false;
      } else {
        openLink.hidden = true;
      }
    }
  }

  tabs.forEach((tab) => {
    tab.addEventListener('click', () => activate(tab));
  });

  activate(tabs[0]);
}
