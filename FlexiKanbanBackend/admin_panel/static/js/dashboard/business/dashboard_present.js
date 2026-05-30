import { initAdminerPresenter } from './adminer_present.js';
import { initKeysPresenter } from './keys_present.js';
import { initLogsPresenter } from './logs_present.js';
import { initMarketingPresenter } from './marketing_present.js';
import { initModerationPresenter } from './moderation_present.js';
import { initNotificationGridPresenter } from './notification_grid_present.js';
import { initOwnerAdminPresenter } from './owner_admin_present.js';
import { initOwnerSsoPresenter } from './owner_sso_present.js';
import { initOwnerSecurityPresenter } from './owner_security_present.js';
import { initSwaggerPresenter } from './swagger_present.js';
import { initUserAccessPresenter } from './user_access_present.js';

export function initDashboardPresent() {
  initLogsPresenter();
  initMarketingPresenter();
  initModerationPresenter();
  initNotificationGridPresenter();
  initOwnerAdminPresenter();
  initOwnerSsoPresenter();
  initOwnerSecurityPresenter();
  initUserAccessPresenter();
  initAdminerPresenter();
  const keys = initKeysPresenter();
  const swagger = initSwaggerPresenter();

  window.addEventListener('keydown', (event) => {
    if (event.key !== 'Escape') {
      return;
    }
    if (swagger?.isOpen()) {
      swagger.close();
    }
    if (keys?.isDetailOpen()) {
      keys.closeDetail();
    }
  });
}
