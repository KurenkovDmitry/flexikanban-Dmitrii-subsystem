import { ADMINER_LOGIN_FORM_ID, ADMINER_LOGIN_SUBMIT_ID } from '../types/login_types.js';

export function getLoginElements() {
  return {
    form: document.getElementById(ADMINER_LOGIN_FORM_ID),
    submitButton: document.getElementById(ADMINER_LOGIN_SUBMIT_ID),
  };
}
