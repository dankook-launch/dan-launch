import axios from 'axios';
import { ApiErrorException } from './types';
export const api = axios.create({
  baseURL: '/api',
  withCredentials: true,
  xsrfCookieName: 'XSRF-TOKEN',
  xsrfHeaderName: 'X-XSRF-TOKEN',
  withXSRFToken: true,
});
api.interceptors.response.use(
  (r) => r,
  (err: unknown) => {
    if (!axios.isAxiosError(err)) return Promise.reject(err);
    const data = err.response?.data;
    return Promise.reject(
      new ApiErrorException(
        err.response?.status ?? 0,
        data?.code ?? 'NETWORK_ERROR',
        data?.message ?? '서버에 연결할 수 없습니다.',
        data?.details ?? {},
        data?.fieldErrors ?? {},
      ),
    );
  },
);
