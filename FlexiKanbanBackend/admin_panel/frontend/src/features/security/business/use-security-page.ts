import { useEffect, useState } from 'react';

import { formatJson, isValidEmail } from '../../../shared/lib/format';
import {
  createSsoClient,
  deleteSsoClient,
  fetchDatabaseAccessPolicy,
  fetchAdminRoles,
  fetchSsoState,
  grantAdminRole,
  revokeAdminRole,
  rotateSsoClientSecret,
  updateAdminDatabaseAccessLevel,
  updateSsoClient,
} from '../api/security-api';
import type {
  AdminAccount,
  DatabaseAccessChoice,
  DatabaseAccessPolicy,
  SsoClient,
  SsoMetadata,
} from '../types/security.types';

function buildSsoOutput(metadata: SsoMetadata, client: SsoClient): string {
  return [
    'Передать интегратору:',
    `base_url: ${metadata.base_url || metadata.issuer || ''}`,
    `issuer: ${metadata.issuer || ''}`,
    `audience: ${metadata.audience || ''}`,
    `jwks_url: ${metadata.jwks_url || ''}`,
    `introspection_url: ${metadata.introspection_url || ''}`,
    `client_id: ${client.clientId || ''}`,
    `client_secret: ${client.clientSecret || ''}`,
  ].join('\n');
}

function normalizeDatabaseAccessPolicy(policy?: DatabaseAccessPolicy): DatabaseAccessPolicy {
  const levels = policy || { owner: 'write', admin: 'none' };
  return {
    owner: levels.owner === 'none' ? 'none' : 'write',
    admin: levels.admin === 'write' ? 'write' : 'none',
  };
}

/**
 * Drive owner-only security operations from isolated page state.
 */
export function useSecurityPage() {
  const [adminEmail, setAdminEmail] = useState('');
  const [admins, setAdmins] = useState<AdminAccount[]>([]);
  const [dbAccessPolicy, setDbAccessPolicy] = useState<DatabaseAccessPolicy>({
    owner: 'write',
    admin: 'none',
  });
  const [ssoMetadata, setSsoMetadata] = useState<SsoMetadata>({});
  const [ssoClients, setSsoClients] = useState<SsoClient[]>([]);
  const [ssoForm, setSsoForm] = useState({
    displayName: '',
    description: '',
    allowIntrospection: true,
  });
  const [status, setStatus] = useState('Owner-раздел готов к загрузке.');
  const [output, setOutput] = useState('Результаты security-операций будут показаны здесь.');

  async function loadAdmins() {
    const payload = await fetchAdminRoles();
    setAdmins((payload.admins || []).slice().sort((left, right) => left.email.localeCompare(right.email)));
  }

  async function loadDbAccessPolicy() {
    const payload = await fetchDatabaseAccessPolicy();
    setDbAccessPolicy(normalizeDatabaseAccessPolicy(payload.levels));
  }

  async function loadSso() {
    const payload = await fetchSsoState();
    setSsoMetadata(payload.metadata || {});
    setSsoClients(
      (payload.clients || []).slice().sort((left, right) =>
        String(left.displayName || left.clientId).localeCompare(String(right.displayName || right.clientId)),
      ),
    );
  }

  async function reloadAll() {
    setStatus('Загрузка owner security...');
    try {
      await Promise.all([loadAdmins(), loadSso(), loadDbAccessPolicy()]);
      setStatus('Owner security раздел обновлён.');
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось загрузить owner security.');
    }
  }

  useEffect(() => {
    void reloadAll();
  }, []);

  async function submitAdminGrant() {
    if (!isValidEmail(adminEmail)) {
      setStatus('Введите корректный email.');
      return;
    }

    setStatus('Выдача роли admin...');
    try {
      const payload = await grantAdminRole(adminEmail);
      setOutput(formatJson(payload));
      setAdminEmail('');
      await loadAdmins();
      setStatus('Роль admin обработана.');
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось выдать роль admin.');
    }
  }

  async function submitAdminRevoke(email: string) {
    if (!window.confirm(`Забрать роль admin у ${email}?`)) {
      return;
    }

    setStatus('Отзыв роли admin...');
    try {
      const payload = await revokeAdminRole(email);
      setOutput(formatJson(payload));
      await loadAdmins();
      setStatus(`Права ${email} обновлены.`);
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось отозвать роль admin.');
    }
  }

  async function submitSsoCreate() {
    if (!ssoForm.displayName.trim()) {
      setStatus('Укажите display name для trusted client.');
      return;
    }

    setStatus('Создание trusted client...');
    try {
      const payload = await createSsoClient({
        displayName: ssoForm.displayName.trim(),
        description: ssoForm.description.trim(),
        allowIntrospection: ssoForm.allowIntrospection,
      });
      setOutput(buildSsoOutput(ssoMetadata, payload));
      setSsoForm({ displayName: '', description: '', allowIntrospection: true });
      await loadSso();
      setStatus('SSO client создан. Секрет показан один раз.');
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось создать SSO client.');
    }
  }

  async function toggleClient(client: SsoClient) {
    setStatus(`Обновление ${client.clientId}...`);
    try {
      const payload = await updateSsoClient(client.clientId, { active: !client.active });
      setOutput(formatJson(payload));
      await loadSso();
      setStatus(`Клиент ${client.clientId} обновлён.`);
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось обновить trusted client.');
    }
  }

  async function rotateClient(client: SsoClient) {
    if (!window.confirm(`Ротировать секрет для ${client.clientId}?`)) {
      return;
    }

    setStatus(`Ротация секрета ${client.clientId}...`);
    try {
      const payload = await rotateSsoClientSecret(client.clientId);
      setOutput(buildSsoOutput(ssoMetadata, payload));
      await loadSso();
      setStatus(`Секрет ${client.clientId} обновлён.`);
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось ротировать секрет.');
    }
  }

  async function removeClient(client: SsoClient) {
    if (!window.confirm(`Удалить trusted client ${client.clientId}?`)) {
      return;
    }

    setStatus(`Удаление ${client.clientId}...`);
    try {
      const payload = await deleteSsoClient(client.clientId);
      setOutput(formatJson(payload));
      await loadSso();
      setStatus(`Клиент ${client.clientId} удалён.`);
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось удалить client.');
    }
  }

  async function updateDbAccess(accessLevel: DatabaseAccessChoice) {
    setStatus(`Обновление доступа к БД: ${accessLevel}...`);
    try {
      const payload = await updateAdminDatabaseAccessLevel(accessLevel);
      setDbAccessPolicy(normalizeDatabaseAccessPolicy(payload.levels || { owner: 'write', admin: accessLevel }));
      setOutput(formatJson(payload));
      setStatus(`Доступ admin к БД обновлён: ${accessLevel}.`);
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось обновить доступ к БД.');
    }
  }

  return {
    adminEmail,
    admins,
    dbAccessPolicy,
    output,
    setAdminEmail,
    setSsoForm,
    ssoClients,
    ssoForm,
    ssoMetadata,
    status,
    submitAdminGrant,
    submitAdminRevoke,
    submitSsoCreate,
    updateDbAccess,
    toggleClient,
    rotateClient,
    removeClient,
  };
}
