(function docsPageBusiness() {
  const dashboardUrl = document.body?.dataset?.dashboardUrl || '';
  const dashboardButton = document.getElementById('open-dashboard');

  if (dashboardButton && dashboardUrl) {
    dashboardButton.addEventListener('click', () => {
      window.location.href = dashboardUrl;
    });
  }

  if (typeof window.initDocsHub === 'function') {
    window.initDocsHub({ standalone: true });
  }
})();
