import { submitAdminerForm } from '../api/login_api.js';
import { getLoginElements } from '../view/login_view.js';

const { form, submitButton } = getLoginElements();

function submitForm() {
  submitAdminerForm(form);
}

document.addEventListener('DOMContentLoaded', submitForm);
if (submitButton) {
  submitButton.addEventListener('click', submitForm);
}
