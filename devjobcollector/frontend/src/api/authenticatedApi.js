import axios from 'axios';
import { clearAccessToken } from '../utils/accessToken';
const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080/api/v1';
const authenticatedApi = axios.create({ baseURL: API_BASE_URL, timeout: 10000, withCredentials: true,
  headers: { 'Content-Type': 'application/json', 'X-DJC-Request': '1' } });
authenticatedApi.interceptors.response.use(response => response, error => {
  if (error.response?.status === 401) {
    const nextPath = `${window.location.pathname}${window.location.search}`;
    sessionStorage.setItem('authFailureReason', error.response?.data?.error || 'ACCESS_TOKEN_INVALID');
    clearAccessToken();
    if (!window.location.pathname.startsWith('/login')) {
      sessionStorage.setItem('postLoginNextPath', nextPath);
      window.location.replace(`/login?next=${encodeURIComponent(nextPath)}`);
    }
  }
  return Promise.reject(error);
});
export default authenticatedApi;
export const startAccountLink = async provider => (await authenticatedApi.post(`/auth/account-links/${provider}/start`)).data;
