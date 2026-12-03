/**
 * spec110/S462：运行时身份（?UserName=）换取平台签名 JWT。
 *
 * 外部系统（智能体 / 外部嵌入）用 `?UserName=xxx` 直连平台时，
 * 旧做法是把用户名明文当登录态，后端再按用户名认证——等于「知道用户名就能登录」。
 * 这里改成拿 ApiKey 换一份签名 JWT：
 * - ApiKey 与 token 依旧是两条并行线路，ApiKey 只负责换令牌，不替代令牌；
 * - 换取到的令牌有效期比正常登录态短（后端按 2 小时 / 兼容模式 30 分钟签发）；
 * - 没有 ApiKey 且管理员未开启兼容开关时，不建立登录态，按未登录走登录页。
 */

const TOKEN_KEY = 'anyvcentrallink-token';
const USER_KEY = 'anyvcentrallink-userName';

let pending: Promise<string> | null = null;

/** URL 上带的运行时用户名（没有则空串）。 */
export function runtimeUserName(): string {
  return new URLSearchParams(window.location.search).get('UserName') || '';
}

/** 换取运行时令牌；没有 UserName 或换取失败时返回空串。 */
export function ensureRuntimeToken(): Promise<string> {
  if (!pending) pending = exchange();
  return pending;
}

async function exchange(): Promise<string> {
  const params = new URLSearchParams(window.location.search);
  const userName = params.get('UserName');
  if (!userName) return '';
  const apiKey = params.get('ApiKey') || params.get('apiKey') || '';
  const query = new URLSearchParams({
    UserName: userName,
    Name: params.get('Name') || '',
    Department: params.get('Department') || '',
    Role: params.get('Role') || '',
  });
  try {
    const response = await fetch(`/api/auth/runtime-token?${query.toString()}`, {
      method: 'POST',
      headers: apiKey ? { ApiKey: apiKey } : undefined,
    });
    if (!response.ok) return '';
    const data = await response.json();
    const token = data?.token;
    if (!token) return '';
    localStorage.setItem(TOKEN_KEY, token);
    localStorage.setItem('ZR-Token', token);
    localStorage.setItem(USER_KEY, data?.user?.username || userName);
    // 若依请求层读 Cookie，这里同步一份
    document.cookie = `Admin-Token=${token}; path=/`;
    return token;
  } catch {
    return '';
  }
}
