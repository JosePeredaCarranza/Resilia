import { ApiError, httpError, invalidResponse } from './errors.ts';

export interface RequestOptions {
  method?: 'GET' | 'POST';
  body?: unknown;
  authenticated?: boolean;
  token?: string;
  signal?: AbortSignal;
}

export function normalizeBaseUrl(value: string): string {
  try {
    const url = new URL(value);
    if (!['http:', 'https:'].includes(url.protocol) || url.username || url.password || url.search || url.hash) {
      throw new Error();
    }
    return url.href.replace(/\/+$/, '');
  } catch {
    throw new ApiError('configuration', 'La URL del nodo debe ser HTTP(S), sin credenciales, consulta ni fragmento');
  }
}

export class HttpClient {
  readonly baseUrl: string;
  private readonly getToken: () => string | null;
  private readonly fetcher: typeof fetch;
  private readonly timeoutMs: number;

  constructor(baseUrl: string, getToken: () => string | null, fetcher = fetch, timeoutMs = 10_000) {
    this.baseUrl = normalizeBaseUrl(baseUrl);
    if (!Number.isSafeInteger(timeoutMs) || timeoutMs <= 0) throw new ApiError('configuration', 'Timeout inválido');
    this.getToken = getToken;
    this.fetcher = fetcher;
    this.timeoutMs = timeoutMs;
  }

  json<T>(path: string, options: RequestOptions, parse: (value: unknown) => T): Promise<T> {
    return this.request(path, options, async response => {
      let data: unknown;
      try { data = await response.json(); } catch { return invalidResponse(); }
      return parse(data);
    });
  }

  empty(path: string, options: RequestOptions): Promise<void> {
    return this.request(path, options, async response => {
      if (response.status !== 204) invalidResponse();
    });
  }

  private async request<T>(path: string, options: RequestOptions, read: (response: Response) => Promise<T>): Promise<T> {
    const url = this.url(path);
    const headers = new Headers({ Accept: 'application/json' });
    if (options.body !== undefined) headers.set('Content-Type', 'application/json');
    if (options.authenticated !== false) {
      const token = options.token ?? this.getToken();
      if (!token) throw new ApiError('unauthenticated', 'No hay una sesión guardada');
      headers.set('Authorization', `Bearer ${token}`);
    }
    const timeout = AbortSignal.timeout(this.timeoutMs);
    const signal = options.signal ? AbortSignal.any([options.signal, timeout]) : timeout;
    const { fetcher } = this;
    try {
      signal.throwIfAborted();
      const response = await fetcher(url, {
        method: options.method ?? 'GET', headers, signal,
        body: options.body === undefined ? undefined : JSON.stringify(options.body),
        credentials: 'omit', cache: 'no-store', redirect: 'error',
      });
      if (!response.ok) throw httpError(response.status);
      return await read(response);
    } catch (error) {
      options.signal?.throwIfAborted();
      if (timeout.aborted) throw new ApiError('timeout', 'El nodo tardó demasiado en responder');
      if (error instanceof ApiError) throw error;
      throw new ApiError('network', 'No se pudo conectar con el nodo');
    }
  }

  private url(path: string): URL {
    if (!path.startsWith('/') || path.startsWith('//') || path.includes('\\')) {
      throw new ApiError('configuration', 'La solicitud debe permanecer dentro del nodo configurado');
    }
    const url = new URL(this.baseUrl + path);
    const base = new URL(this.baseUrl);
    if (url.origin !== base.origin || !url.pathname.startsWith(base.pathname.replace(/\/$/, '') + '/')) {
      throw new ApiError('configuration', 'La solicitud debe permanecer dentro del nodo configurado');
    }
    return url;
  }
}
