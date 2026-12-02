import { ref } from 'vue';
import { authApi } from '../api';

const ALL = '*:*:*';
const perms = ref<string[] | null>(null);
let inflight: Promise<string[]> | null = null;

function fetchPermissions(): Promise<string[]> {
  if (perms.value) return Promise.resolve(perms.value);
  if (!inflight) {
    const username = localStorage.getItem('anyvcentrallink-userName') || 'admin';
    inflight = authApi
      .permissions(username)
      .then((list) => {
        perms.value = Array.isArray(list) ? list : [];
        return perms.value;
      })
      .catch(() => {
        // 接口异常时不锁死界面，按拥有全部权限处理
        perms.value = [ALL];
        return perms.value;
      });
  }
  return inflight;
}

export function clearPermissionCache() {
  perms.value = null;
  inflight = null;
}

/** 预热权限码（页面 setup 时调用一次）。 */
export function primePermissions() {
  return fetchPermissions();
}

/** 返回 can(code)：admin 或拥有该权限码时为 true；未加载完成时不禁用。 */
export function useCan() {
  primePermissions();
  return (code?: string) => {
    if (!code || !perms.value) return true;
    return perms.value.includes(ALL) || perms.value.includes(code);
  };
}
