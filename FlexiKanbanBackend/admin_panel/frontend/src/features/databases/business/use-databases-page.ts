import { useState } from 'react';

import { HttpError } from '../../../shared/api/http';
import { fetchAdminerConnections, lockAdminer, unlockAdminer } from '../api/databases-api';
import type { DatabaseConnection } from '../types/databases.types';

/**
 * Keep Adminer/token flow isolated from the rest of the admin UI.
 */
export function useDatabasesPage(requiresToken: boolean) {
  const [token, setToken] = useState('');
  const [status, setStatus] = useState(
    requiresToken ? 'Введите токен для доступа к DB UI.' : 'Adminer доступен без дополнительного токена.',
  );
  const [unlocked, setUnlocked] = useState(!requiresToken);
  const [connections, setConnections] = useState<DatabaseConnection[]>([]);
  const [openFrames, setOpenFrames] = useState<DatabaseConnection[]>([]);

  async function loadConnections() {
    setStatus('Загрузка DB подключений...');
    try {
      const payload = await fetchAdminerConnections();
      const nextConnections = payload.connections || [];
      setConnections(nextConnections);
      setStatus(`Подключений доступно: ${nextConnections.length}.`);
    } catch (error) {
      setConnections([]);
      setOpenFrames([]);
      if (requiresToken && error instanceof HttpError && error.status === 403) {
        setUnlocked(false);
        setStatus('Доступ к Adminer заблокирован. Введите токен заново.');
        return;
      }
      setStatus(error instanceof Error ? error.message : 'Не удалось загрузить подключения.');
    }
  }

  async function unlock() {
    setStatus('Разблокировка Adminer...');
    try {
      await unlockAdminer(token.trim());
      setUnlocked(true);
      setToken('');
      await loadConnections();
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось разблокировать Adminer.');
    }
  }

  async function lock() {
    try {
      await lockAdminer();
    } catch (_) {
      // Ignore lock failures and still reset UI state.
    }
    setConnections([]);
    setUnlocked(false);
    setOpenFrames([]);
    setStatus('Adminer заблокирован.');
  }

  function openInline(connection: DatabaseConnection) {
    setOpenFrames((frames) =>
      frames.some((item) => item.slug === connection.slug) ? frames : [...frames, connection],
    );
  }

  function closeInline(connection: DatabaseConnection) {
    setOpenFrames((frames) => frames.filter((item) => item.slug !== connection.slug));
  }

  return {
    closeInline,
    connections,
    loadConnections,
    lock,
    openFrames,
    openInline,
    setToken,
    status,
    token,
    unlock,
    unlocked,
  };
}
