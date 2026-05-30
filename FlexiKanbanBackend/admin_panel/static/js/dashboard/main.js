import { initDashboardPresent } from './business/dashboard_present.js';
import { initDocsModalBusiness } from './business/docs_modal_business.js';
import { initSwaggerTabsBusiness } from './business/swagger_tabs_business.js';

window.addEventListener('DOMContentLoaded', () => {
  initDashboardPresent();
  initSwaggerTabsBusiness();
  initDocsModalBusiness({
    docsPageUrl: document.body?.dataset?.docsPageUrl || '',
  });
});
