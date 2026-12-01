// src/api/jobApi.js
import axios from 'axios';
import authenticatedApi from './authenticatedApi';
import { isDeveloperJob } from '../utils/developerJob';

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080/api/v1';
const RETRYABLE_METHODS = new Set(['get', 'head', 'options']);
const RETRYABLE_STATUSES = new Set([408, 429, 500, 502, 503, 504]);

const apiClient = axios.create({
  baseURL: API_BASE_URL,
  timeout: 30000,
  // Public reads need neither cookies nor a JSON Content-Type preflight.
  withCredentials: false,
});

// 관리자 숨김·마감 직후에도 공개 목록과 상세가 브라우저/CDN의 이전 응답을 재사용하지 않도록 한다.
const freshQuery = () => ({ _fresh: `${Date.now()}-${Math.random().toString(36).slice(2)}` });

export const recordJobEngagement = (id, kind, eventId = crypto.randomUUID()) =>
  apiClient.post(`/jobs/${id}/engagement`, { kind, eventId });

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

const shouldRetry = (error) => {
  const method = error.config?.method?.toLowerCase();
  if (!RETRYABLE_METHODS.has(method)) return false;

  if (error.code === 'ECONNABORTED') return true;
  if (error.message?.includes('Network Error')) return true;

  const status = error.response?.status;
  return status ? RETRYABLE_STATUSES.has(status) : false;
};

// 요청 인터셉터
apiClient.interceptors.request.use(
  (config) => {
    // Same-origin XHR sends cookies even with withCredentials=false. Supply the
    // cookie CSRF header for public writes in that deployment configuration.
    if (typeof window !== 'undefined' && !['get', 'head', 'options'].includes((config.method || 'get').toLowerCase())
        && new URL(config.baseURL || '', window.location.origin).origin === window.location.origin) {
      config.headers['X-DJC-Request'] = '1';
    }
    config.metadata = {
      retryCount: config.metadata?.retryCount ?? 0,
    };
    return config;
  },
  (error) => Promise.reject(error)
);

// 응답 인터셉터 (에러 처리)
apiClient.interceptors.response.use(
  (response) => response,
  async (error) => {
    const config = error.config;
    const retryCount = config?.metadata?.retryCount ?? 0;

    if (config && retryCount < (config.maxRetries ?? 2) && shouldRetry(error)) {
      config.metadata.retryCount = retryCount + 1;
      const backoff = 600 * (retryCount + 1);
      await sleep(backoff);
      return apiClient.request(config);
    }

    if (error.response) {
      console.error('API Error:', error.response.status, error.response.data);
    } else if (error.request) {
      console.error('Network Error:', error.message);
    }
    return Promise.reject(error);
  }
);

// 채용공고 목록 조회 (페이징)
export const fetchJobs = async (page = 0, size = 10) => {
  const response = await apiClient.get('/jobs', {
    params: { page, size, ...freshQuery() },
  });
  return response.data;
};

// 랜딩 페이지용 무작위 공고 조회
// '개발' 키워드로 큰 풀을 한 번 조회하고 개발 직무를 골라 섞는다.
// API 1회 고정 — 후보가 부족하면 있는 만큼만 표시한다.
export const fetchRandomDeveloperJobs = async (count = 8) => {
  const data = await searchJobs('개발', 0, 120, { timeout: 8000, maxRetries: 0 });
  const candidates = (data.content ?? []).filter(isDeveloperJob);
  const uniqueJobs = new Map();
  candidates.forEach((job) => uniqueJobs.set(job.id, job));

  const shuffled = [...uniqueJobs.values()];

  for (let index = shuffled.length - 1; index > 0; index -= 1) {
    const swapIndex = Math.floor(Math.random() * (index + 1));
    [shuffled[index], shuffled[swapIndex]] = [shuffled[swapIndex], shuffled[index]];
  }

  return {
    content: shuffled.slice(0, count),
    candidateCount: shuffled.length,
  };
};

// 채용공고 검색
export const searchJobs = async (filters = {}, page = 0, size = 10, requestOptions = {}) => {
  const normalizedFilters = typeof filters === 'string' ? { keyword: filters } : filters;
  const response = await apiClient.get('/jobs/search', {
    ...requestOptions,
    params: {
      keyword: normalizedFilters.keyword?.trim() || '',
      location: (Array.isArray(normalizedFilters.location) ? normalizedFilters.location.join(',') : normalizedFilters.location) || undefined,
      experience: normalizedFilters.experience || undefined,
      jobCategory: (Array.isArray(normalizedFilters.jobCategory) ? normalizedFilters.jobCategory.join(',') : normalizedFilters.jobCategory) || undefined,
      techStack: (Array.isArray(normalizedFilters.techStack) ? normalizedFilters.techStack.join(',') : normalizedFilters.techStack) || undefined,
      company: normalizedFilters.company?.length ? normalizedFilters.company : undefined,
      sortBy: normalizedFilters.sortBy || 'createdAt',
      direction: normalizedFilters.direction || 'DESC',
      page,
      size,
      ...freshQuery(),
    },
    paramsSerializer: { indexes: null },
  });
  return response.data;
};

export const searchCompanyNames = async (query = '') => {
  const response = await apiClient.get('/jobs/companies', { params: { query: query.trim(), ...freshQuery() } });
  return response.data;
};

// 채용공고 상세 조회
export const fetchJobDetail = async (jobId) => {
  const response = await apiClient.get(`/jobs/${jobId}`, { params: freshQuery() });
  return response.data;
};

export const previewJobFile = async (fileId, signal) => {
  const response = await authenticatedApi.get(`/job-files/${encodeURIComponent(fileId)}/preview`, {
    signal, responseType: 'arraybuffer', timeout: 30000, maxRetries: 0,
  });
  return new Uint8Array(response.data);
};

export const recordPreviewEvent = (event) => apiClient.post('/job-files/preview-events', null, { params: { event } }).catch(() => {});

export default apiClient;
