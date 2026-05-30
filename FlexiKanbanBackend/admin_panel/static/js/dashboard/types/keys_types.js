export const KEY_STATUS_LABELS = {
  active: 'Активен',
  disabled: 'Выключен',
  missing: 'Нет в пуле',
  unknown: 'Неизвестно',
};

export const KEY_STATUS_ORDER = {
  active: 0,
  disabled: 1,
  missing: 2,
  unknown: 3,
};

export const KEY_TABLE_LABELS = {
  provider: 'Провайдер',
  value: 'Ключ',
  status: 'Статус',
  calls: 'Вызовы',
  failures: 'Ошибки',
  actions: 'Действия',
};

export function createKeyState() {
  return {
    providers: [],
    raw: {},
    store: null,
    unlocked: false,
    filterProvider: 'all',
    filterStatus: 'all',
    search: '',
    sortField: 'provider',
    sortDirection: 'asc',
  };
}

export function normaliseProviders(providers) {
  if (!Array.isArray(providers)) {
    return [];
  }

  return providers.map((provider) => {
    const totalRequestsRaw = provider.total_requests ?? provider.totalRequests;
    const totalRequests = Number(totalRequestsRaw);
    return {
      name: provider.name,
      keys: Array.isArray(provider.keys) ? provider.keys : [],
      stats: provider.stats || { total: 0, active: 0, disabled: 0, missing: 0, unknown: 0 },
      totalRequests: Number.isFinite(totalRequests) ? totalRequests : 0,
      error: provider.error || null,
    };
  });
}
