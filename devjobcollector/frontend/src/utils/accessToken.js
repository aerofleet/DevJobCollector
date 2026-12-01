const CHANGE_EVENT = 'member-session-change';
const API = import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080/api/v1';
let authenticated = null;
let initialized = false;
let generation = 0;

// Do not retain or migrate legacy JavaScript-readable credentials.
try { localStorage.removeItem('accessToken'); } catch { /* storage unavailable */ }

export function getAccessToken() { return authenticated; }
export function isSessionInitialized() { return initialized; }
function notify() { window.dispatchEvent(new Event(CHANGE_EVENT)); }
function broadcast() { try { localStorage.setItem('member-session-update', `${Date.now()}-${Math.random()}`); } catch { /* optional cross-tab notification */ } }
export function setAccessToken() { generation++; authenticated = `session-${generation}`; initialized = true; notify(); broadcast(); }
export function clearAccessToken() { generation++; authenticated = null; initialized = true; notify(); broadcast(); }
export async function refreshMemberSession({ invalidate = false } = {}) {
  const current = ++generation;
  try {
    const response = await fetch(`${API}/auth/session`, { credentials: 'include', cache: 'no-store' });
    if (current === generation) { authenticated = response.ok ? (authenticated && !invalidate ? authenticated : `session-${generation}`) : null; initialized = true; notify(); }
  } catch {
    if (current === generation) { initialized = true; notify(); }
  }
}
export function subscribeAccessToken(onChange) {
  const onStorage = (event) => { if (event.key === 'member-session-update') void refreshMemberSession({ invalidate: true }); };
  window.addEventListener(CHANGE_EVENT, onChange);
  window.addEventListener('storage', onStorage);
  return () => { window.removeEventListener(CHANGE_EVENT, onChange); window.removeEventListener('storage', onStorage); };
}
