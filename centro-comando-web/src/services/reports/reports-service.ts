import { HttpClient } from '../http/client.ts';
import { ApiError } from '../http/errors.ts';
import { isUuid } from '../http/validation.ts';
import type { PageQuery, ReportFilters } from './models.ts';
import { parsePage, parseReception, parseReport, parseSummary } from './parsers.ts';

function queryString(params: ReportFilters & PageQuery): string {
  const query = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined) query.set(key, String(value));
  }
  return query.size ? `?${query}` : '';
}

function reportPath(id: string): string {
  if (!isUuid(id)) throw new ApiError('validation', 'El identificador debe ser un UUID v4');
  return `/v1/reports/${id}`;
}

export class ReportsService {
  private readonly http: HttpClient;
  constructor(http: HttpClient) { this.http = http; }

  async list(query: ReportFilters & PageQuery = {}, signal?: AbortSignal) {
    return this.http.json('/v1/reports' + queryString(query), { signal }, value => parsePage(value, parseReport));
  }

  async summary(filters: ReportFilters = {}, signal?: AbortSignal) {
    return this.http.json('/v1/reports/summary' + queryString(filters), { signal }, parseSummary);
  }

  async detail(id: string, signal?: AbortSignal) {
    return this.http.json(reportPath(id), { signal }, parseReport);
  }

  async receptions(id: string, query: PageQuery = {}, signal?: AbortSignal) {
    return this.http.json(reportPath(id) + '/receptions' + queryString(query), { signal }, value => parsePage(value, parseReception));
  }
}
