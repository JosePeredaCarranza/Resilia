import { invalidResponse } from '../http/errors.ts';
import { isRecord, isText, isUuid } from '../http/validation.ts';

export interface AuthUser { id: string; username: string; role: string }
export interface LoginSession {
  access_token: string;
  token_type: 'bearer';
  expires_in: number | null;
  user: AuthUser;
}

export function isToken(value: unknown): value is string {
  return typeof value === 'string' && value.length <= 4096 && /^[A-Za-z0-9._~+/-]+=*$/.test(value);
}

export function parseUser(value: unknown): AuthUser {
  if (!isRecord(value) || !isUuid(value.id) || !isText(value.username) || !isText(value.role)) invalidResponse();
  return { id: value.id, username: value.username, role: value.role };
}

export function parseSession(value: unknown): LoginSession {
  if (!isRecord(value) || !isToken(value.access_token) || typeof value.token_type !== 'string'
    || value.token_type.toLowerCase() !== 'bearer'
    || !(value.expires_in === null || (typeof value.expires_in === 'number' && Number.isSafeInteger(value.expires_in) && value.expires_in > 0))) {
    invalidResponse();
  }
  return { access_token: value.access_token, token_type: 'bearer', expires_in: value.expires_in, user: parseUser(value.user) };
}

// Es una ayuda para la interfaz; la autorización de cada petición la decide el servidor.
export function canReadReports(user: AuthUser | null): boolean {
  return user?.role === 'OPERATOR' || user?.role === 'ADMIN';
}
