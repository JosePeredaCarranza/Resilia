import { AuthService } from './auth/auth-service.ts';
import { SessionStore } from './auth/session-store.ts';
import type { SessionStorage } from './auth/session-store.ts';
import { HttpClient, normalizeBaseUrl } from './http/client.ts';
import { ReportsService } from './reports/reports-service.ts';

export interface ServiceOptions {
  baseUrl: string;
  storage: SessionStorage;
  fetcher?: typeof fetch;
  timeoutMs?: number;
}

export function createServices(options: ServiceOptions) {
  const baseUrl = normalizeBaseUrl(options.baseUrl);
  const store = new SessionStore(options.storage, baseUrl);
  const http = new HttpClient(baseUrl, () => store.read().session?.access_token ?? null, options.fetcher, options.timeoutMs);
  return { auth: new AuthService(http, store), reports: new ReportsService(http) };
}
