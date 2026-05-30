import { addOwnerIp, deleteOwnerIp, fetchOwnerIps } from '../api/owner_security_api.js';
import { createOwnerSecurityView } from '../view/owner_security_view.js';

function isValidIp(ip) {
  const ipv4 = /^(25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)(\.(25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)){3}$/;
  const ipv6 = /^[0-9a-fA-F:]+$/;
  return ipv4.test(ip) || ipv6.test(ip);
}

export function initOwnerSecurityPresenter() {
  const view = createOwnerSecurityView();
  if (!view) {
    return null;
  }

  async function load() {
    view.setStatus('Загрузка access-list...', 'message');
    try {
      const payload = await fetchOwnerIps();
      const ips = Array.isArray(payload?.ips) ? payload.ips.slice().sort() : [];
      view.renderIps(ips, { remove: removeIp });
      view.setStatus(`IP в списке: ${ips.length}`, 'muted');
    } catch (error) {
      view.renderIps([], { remove: removeIp });
      view.setStatus(error?.message || 'Не удалось загрузить список IP', 'error');
    }
  }

  async function addIp() {
    const ip = view.getIp();
    if (!ip) {
      view.setStatus('Введите IP адрес', 'error');
      return;
    }
    if (!isValidIp(ip)) {
      view.setStatus('Некорректный формат IP', 'error');
      return;
    }

    view.setStatus('Добавление IP...', 'message');
    try {
      await addOwnerIp(ip);
      view.clearInput();
      await load();
      view.setStatus('IP добавлен', 'message');
    } catch (error) {
      view.setStatus(error?.message || 'Не удалось добавить IP', 'error');
    }
  }

  async function removeIp(ip) {
    const answer = window.confirm(`Удалить ${ip} из access-list владельца?`);
    if (!answer) {
      return;
    }

    view.setStatus('Удаление IP...', 'message');
    try {
      await deleteOwnerIp(ip);
      await load();
      view.setStatus(`IP ${ip} удалён`, 'warning');
    } catch (error) {
      view.setStatus(error?.message || 'Не удалось удалить IP', 'error');
    }
  }

  view.bindSubmit(addIp);
  view.bindRefresh(load);
  load();

  return {
    reload: load,
  };
}
