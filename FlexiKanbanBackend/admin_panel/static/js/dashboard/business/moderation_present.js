import {
  deleteModerationTerm,
  fetchModerationStates,
  fetchModerationTerms,
  upsertModerationTerm,
} from '../api/moderation_api.js';
import { createModerationView } from '../view/moderation_view.js';

function normalizeTerms(payload) {
  const terms = Array.isArray(payload?.terms) ? payload.terms : [];
  return terms
    .slice()
    .sort((left, right) => {
      const leftSeverity = String(left?.severity || '');
      const rightSeverity = String(right?.severity || '');
      if (leftSeverity !== rightSeverity) {
        return leftSeverity.localeCompare(rightSeverity);
      }
      return String(left?.normalized || '').localeCompare(String(right?.normalized || ''));
    });
}

function normalizeStates(payload) {
  const items = Array.isArray(payload?.items) ? payload.items : [];
  return items.slice();
}

function flipSeverity(value) {
  return String(value || '').trim().toLowerCase() === 'soft' ? 'hard' : 'soft';
}

export function initModerationPresenter() {
  const view = createModerationView();
  if (!view) {
    return null;
  }

  const state = {
    terms: [],
    states: [],
    eodRecheckTime: '11:00',
  };

  function updateStatus(baseMessage, variant = 'muted') {
    const suffix = state.eodRecheckTime ? ` EOD: ${state.eodRecheckTime}.` : '';
    view.setStatus(`${baseMessage}${suffix}`, variant);
  }

  async function loadTerms() {
    const payload = await fetchModerationTerms();
    state.terms = normalizeTerms(payload);
    if (payload?.eod_recheck_time) {
      state.eodRecheckTime = String(payload.eod_recheck_time);
    }
    view.renderTerms(state.terms, {
      toggleSeverity: changeSeverity,
      removeTerm,
    });
  }

  async function loadStates() {
    const payload = await fetchModerationStates(200, true);
    state.states = normalizeStates(payload);
    if (payload?.eod_recheck_time) {
      state.eodRecheckTime = String(payload.eod_recheck_time);
    }
    view.renderStates(state.states);
  }

  async function loadAll() {
    view.setBusy(true);
    updateStatus('Загрузка списка модерации...', 'message');
    try {
      await loadTerms();
      await loadStates();
      updateStatus(`Терминов: ${state.terms.length}. Полей: ${state.states.length}.`, 'muted');
    } catch (error) {
      updateStatus(error?.message || 'Не удалось загрузить данные модерации', 'error');
    } finally {
      view.setBusy(false);
    }
  }

  async function submitTerm() {
    const payload = view.getFormPayload();
    if (!payload.term) {
      updateStatus('Введите термин для модерации', 'error');
      return;
    }
    if (!['hard', 'soft'].includes(payload.severity)) {
      updateStatus('Severity должен быть hard или soft', 'error');
      return;
    }

    view.setBusy(true);
    updateStatus('Сохранение термина...', 'message');
    try {
      const result = await upsertModerationTerm(payload);
      if (result?.eod_recheck_time) {
        state.eodRecheckTime = String(result.eod_recheck_time);
      }
      view.clearForm();
      await loadTerms();
      updateStatus('Термин сохранён. Ранее промодерированные поля попадут в EOD-перепроверку.', 'message');
    } catch (error) {
      updateStatus(error?.message || 'Не удалось сохранить термин', 'error');
    } finally {
      view.setBusy(false);
    }
  }

  async function changeSeverity(term) {
    const candidate = String(term?.term || '').trim();
    if (!candidate) {
      updateStatus('Невозможно изменить severity: пустой термин', 'error');
      return;
    }
    const nextSeverity = flipSeverity(term?.severity);
    view.setBusy(true);
    updateStatus(`Переключение severity на ${nextSeverity}...`, 'message');
    try {
      const result = await upsertModerationTerm({ term: candidate, severity: nextSeverity });
      if (result?.eod_recheck_time) {
        state.eodRecheckTime = String(result.eod_recheck_time);
      }
      await loadTerms();
      updateStatus(`Severity обновлён: ${candidate} -> ${nextSeverity}.`, 'message');
    } catch (error) {
      updateStatus(error?.message || 'Не удалось изменить severity', 'error');
    } finally {
      view.setBusy(false);
    }
  }

  async function removeTerm(term) {
    const normalized = String(term?.normalized || '').trim();
    if (!normalized) {
      updateStatus('Невозможно удалить термин: пустой normalized', 'error');
      return;
    }
    const answer = window.confirm(`Удалить термин "${normalized}" из словаря модерации?`);
    if (!answer) {
      return;
    }

    view.setBusy(true);
    updateStatus('Удаление термина...', 'message');
    try {
      const result = await deleteModerationTerm(normalized);
      if (result?.eod_recheck_time) {
        state.eodRecheckTime = String(result.eod_recheck_time);
      }
      await loadTerms();
      updateStatus(`Термин "${normalized}" удалён.`, 'warning');
    } catch (error) {
      updateStatus(error?.message || 'Не удалось удалить термин', 'error');
    } finally {
      view.setBusy(false);
    }
  }

  function toggleBlur() {
    const next = !view.isBlurEnabled();
    view.setBlur(next);
    updateStatus(next ? 'Blur включён: чувствительный текст скрыт.' : 'Blur выключен: текст показан.', 'message');
  }

  view.bindSubmit(submitTerm);
  view.bindRefreshTerms(loadAll);
  view.bindRefreshStates(loadStates);
  view.bindToggleBlur(toggleBlur);
  loadAll();

  return {
    reload: loadAll,
  };
}
