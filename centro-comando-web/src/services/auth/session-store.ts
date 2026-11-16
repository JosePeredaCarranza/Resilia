import { ApiError } from '../http/errors.ts';
import { isRecord } from '../http/validation.ts';
import { isToken, parseSession } from './models.ts';
import type { LoginSession } from './models.ts';

export interface SessionState { session: LoginSession | null; pendingRevocations: string[] }
export type SessionStorage = Pick<Storage, 'getItem' | 'setItem'>;

export class SessionStore {
  readonly key: string;
  private readonly storage: SessionStorage;

  constructor(storage: SessionStorage, baseUrl: string) {
    this.storage = storage;
    this.key = `resilia.session.v1:${encodeURIComponent(baseUrl)}`;
  }

  read(): SessionState {
    try {
      const raw = this.storage.getItem(this.key);
      if (raw === null) return { session: null, pendingRevocations: [] };
      const value: unknown = JSON.parse(raw);
      if (!isRecord(value) || value.version !== 1 || !Array.isArray(value.pendingRevocations)
        || !value.pendingRevocations.every(isToken)) throw new Error();
      return {
        session: value.session === null ? null : parseSession(value.session),
        pendingRevocations: [...new Set(value.pendingRevocations as string[])],
      };
    } catch {
      throw new ApiError('storage', 'No se pudo recuperar la sesión guardada');
    }
  }

  update(change: (state: SessionState) => SessionState): SessionState {
    const state = change(this.read());
    try {
      this.storage.setItem(this.key, JSON.stringify({ version: 1, ...state }));
      return state;
    } catch {
      throw new ApiError('storage', 'No se pudo guardar la sesión');
    }
  }
}
