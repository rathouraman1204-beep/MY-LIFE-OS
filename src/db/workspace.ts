// A V1 tab and a new V2 install may share an origin. Never seed a new
// account from the old outbox. Previously verified V2 installs keep their
// database, including any unsent changes, through sign-out and upgrades.
export function workspaceKeys(storage: Storage) {
  const marker = 'life_os_v2_workspace';
  let useSeparateStore = storage.getItem(marker) === 'separate';
  if (!useSeparateStore && !storage.getItem('life_verified_owner')) {
    storage.setItem(marker, 'separate');
    useSeparateStore = true;
  }
  return useSeparateStore
    ? { database: 'life_os_db_v2', timer: 'life_os_active_timer_v2', account: 'life_os_quick_expense_account_v2' }
    : { database: 'life_os_db', timer: 'life_os_active_timer_v1', account: 'life_os_quick_expense_account' };
}

export const workspace = workspaceKeys(localStorage);
