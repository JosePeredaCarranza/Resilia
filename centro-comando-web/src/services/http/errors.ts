export type ApiErrorCode =
  | 'credentials' | 'unauthenticated' | 'forbidden' | 'rate_limit'
  | 'not_found' | 'validation' | 'server' | 'http'
  | 'network' | 'timeout' | 'invalid_response' | 'storage' | 'configuration' | 'busy';

export class ApiError extends Error {
  readonly code: ApiErrorCode;
  readonly status?: number;

  constructor(code: ApiErrorCode, message: string, status?: number) {
    super(message);
    this.name = 'ApiError';
    this.code = code;
    this.status = status;
  }
}

export function httpError(status: number): ApiError {
  const errors: Record<number, [ApiErrorCode, string]> = {
    400: ['validation', 'La solicitud contiene datos inválidos'],
    401: ['unauthenticated', 'La sesión no es válida para esta solicitud'],
    403: ['forbidden', 'La cuenta no tiene permiso para esta operación'],
    404: ['not_found', 'El recurso solicitado no existe'],
    422: ['validation', 'La solicitud contiene datos inválidos'],
    429: ['rate_limit', 'Demasiados intentos. Intenta más tarde'],
  };
  const error = errors[status];
  return error ? new ApiError(error[0], error[1], status)
    : new ApiError(status >= 500 ? 'server' : 'http', 'El nodo no pudo completar la solicitud', status);
}

export function invalidResponse(): never {
  throw new ApiError('invalid_response', 'El nodo devolvió una respuesta inválida');
}
