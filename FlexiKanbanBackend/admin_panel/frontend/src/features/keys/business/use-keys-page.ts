import { useEffect, useState } from 'react';

import { formatDateTime, formatJson, parseJsonObject } from '../../../shared/lib/format';
import {
  disableKey,
  enableKey,
  fetchKeyDetails,
  fetchKeys,
  lockKeys,
  saveKeys,
  unlockKeys,
} from '../api/keys-api';
import type { KeyProvider, KeysPayload } from '../types/keys.types';

interface KeyRow {
  provider: string;
  value: string;
  status: string;
  failures: number;
  calls: number;
}

function buildRows(
  providers: KeyProvider[],
  filterProvider: string,
  filterStatus: string,
  search: string,
): KeyRow[] {
  const normalizedSearch = search.trim().toLowerCase();
  const rows: KeyRow[] = [];

  providers.forEach((provider) => {
    provider.keys.forEach((key) => {
      if (filterProvider !== 'all' && provider.name !== filterProvider) {
        return;
      }
      if (filterStatus !== 'all' && key.status !== filterStatus) {
        return;
      }
      if (normalizedSearch && !key.value.toLowerCase().includes(normalizedSearch)) {
        return;
      }
      rows.push({
        provider: provider.name,
        value: key.value,
        status: key.status,
        failures: Number(key.failures || 0),
        calls: Number(key.calls || 0),
      });
    });
  });

  return rows.sort((left, right) => {
    if (left.provider !== right.provider) {
      return left.provider.localeCompare(right.provider);
    }
    return left.value.localeCompare(right.value);
  });
}

function buildSummary(providers: KeyProvider[], payload: KeysPayload): string {
  if (!providers.length) {
    return 'Ключи не найдены.';
  }

  const parts = providers.map((provider) => {
    const stats = provider.stats || {};
    const active = Number(stats.active || 0);
    const total = Number(stats.total || provider.keys.length);
    return `${provider.name}: активных ${active}/${total}`;
  });

  if (payload.store?.revision !== undefined || payload.store?.updated_at) {
    parts.push(
      `Store: revision ${payload.store?.revision ?? '—'}, updated ${formatDateTime(payload.store?.updated_at)}`,
    );
  }

  return parts.join(' • ');
}

/**
 * Encapsulate protected key management so it no longer competes with unrelated admin workflows.
 */
export function useKeysPage() {
  const [locked, setLocked] = useState(true);
  const [providers, setProviders] = useState<KeyProvider[]>([]);
  const [payload, setPayload] = useState<KeysPayload>({});
  const [status, setStatus] = useState('Загрузка key manager...');
  const [unlockToken, setUnlockToken] = useState('');
  const [rawEditor, setRawEditor] = useState('{}');
  const [filterProvider, setFilterProvider] = useState('all');
  const [filterStatus, setFilterStatus] = useState('all');
  const [search, setSearch] = useState('');
  const [detail, setDetail] = useState('Детали ключа будут показаны здесь.');

  function applyPayload(nextPayload: KeysPayload) {
    if (nextPayload.locked) {
      setLocked(true);
      setProviders([]);
      setPayload({});
      setRawEditor('{}');
      return;
    }

    const nextProviders = nextPayload.providers || [];
    setLocked(!nextPayload.unlocked);
    setProviders(nextProviders);
    setPayload(nextPayload);
    setRawEditor(formatJson(nextPayload.raw || {}));
  }

  async function loadKeysState() {
    setStatus('Загрузка key manager...');
    try {
      const nextPayload = await fetchKeys();
      applyPayload(nextPayload);
      setStatus(nextPayload.locked ? 'Просмотр ключей заблокирован.' : buildSummary(nextPayload.providers || [], nextPayload));
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось загрузить key manager.');
    }
  }

  useEffect(() => {
    void loadKeysState();
  }, []);

  async function submitUnlock() {
    if (!unlockToken.trim()) {
      setStatus('Введите токен для просмотра ключей.');
      return;
    }

    setStatus('Разблокировка key manager...');
    try {
      await unlockKeys(unlockToken.trim());
      setUnlockToken('');
      await loadKeysState();
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось разблокировать key manager.');
    }
  }

  async function submitLock() {
    await lockKeys().catch(() => null);
    setLocked(true);
    setProviders([]);
    setPayload({});
    setRawEditor('{}');
    setStatus('Просмотр ключей закрыт.');
  }

  async function submitSave() {
    setStatus('Сохранение raw JSON...');
    try {
      const nextPayload = await saveKeys(parseJsonObject(rawEditor));
      applyPayload(nextPayload);
      setStatus('Ключи сохранены.');
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось сохранить ключи.');
    }
  }

  async function submitToggle(provider: string, key: string, shouldEnable: boolean) {
    setStatus(`${shouldEnable ? 'Включение' : 'Выключение'} ключа...`);
    try {
      const nextPayload = shouldEnable ? await enableKey(provider, key) : await disableKey(provider, key);
      applyPayload(nextPayload);
      setStatus(buildSummary(nextPayload.providers || [], nextPayload));
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось обновить ключ.');
    }
  }

  async function showDetails(provider: string, key: string) {
    setStatus('Загрузка деталей ключа...');
    try {
      const nextPayload = await fetchKeyDetails(provider, key);
      setDetail(formatJson(nextPayload));
      setStatus('Детали ключа загружены.');
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось получить детали ключа.');
    }
  }

  return {
    detail,
    filterProvider,
    filterStatus,
    locked,
    payload,
    providers,
    rawEditor,
    rows: buildRows(providers, filterProvider, filterStatus, search),
    search,
    setFilterProvider,
    setFilterStatus,
    setRawEditor,
    setSearch,
    setUnlockToken,
    showDetails,
    status,
    submitLock,
    submitSave,
    submitToggle,
    submitUnlock,
    unlockToken,
  };
}
