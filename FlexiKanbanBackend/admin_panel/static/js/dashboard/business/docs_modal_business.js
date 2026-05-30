export function initDocsModalBusiness({ docsPageUrl = '' } = {}) {
  const docsOpenButton = document.getElementById('docs-open-page');
  if (docsOpenButton && docsPageUrl) {
    docsOpenButton.addEventListener('click', () => {
      window.open(docsPageUrl, '_blank');
    });
  }

  if (typeof window.initDocsHub === 'function') {
    window.initDocsHub();
  }
}
