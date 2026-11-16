import { HttpClient } from '../http/client.ts';
import { ApiError } from '../http/errors.ts';
import { parseSession, parseUser } from './models.ts';
import type { LoginSession } from './models.ts';
import { SessionStore } from './session-store.ts';

export class AuthService {
  private readonly http: HttpClient;
  private readonly store: SessionStore;
  private generation = 0;
  private loginPending = false;
  private flushing: Promise<boolean> | null = null;

  constructor(http: HttpClient, store: SessionStore) { this.http = http; this.store = store; }

  restore(): LoginSession | null { return this.store.read().session; }

  async login(username: string, password: string, signal?: AbortSignal): Promise<LoginSession> {
    if (this.loginPending) throw new ApiError('busy', 'Ya hay un inicio de sesión en curso');
    if (!username.trim() || !password) throw new ApiError('validation', 'Ingresa tu usuario y contraseña');
    this.loginPending = true;
    const generation = this.generation;
    try {
      const session = await this.http.json('/v1/auth/login', {
        method: 'POST', authenticated: false, body: { username: username.trim(), password }, signal,
      }, parseSession);
      if (generation !== this.generation) {
        this.queueRevocation(session.access_token);
        this.retryRevocations();
        throw new DOMException('Inicio de sesión cancelado por cierre local', 'AbortError');
      }
      try {
        this.store.update(state => ({
          session,
          pendingRevocations: state.session && state.session.access_token !== session.access_token
            ? [...new Set([...state.pendingRevocations, state.session.access_token])] : state.pendingRevocations,
        }));
      } catch (error) {
        // Si no pudo guardarse, se intenta retirar el token nuevo sin sustituir la sesión anterior.
        void this.http.empty('/v1/auth/logout', { method: 'POST', token: session.access_token }).catch(() => {});
        throw error;
      }
      this.retryRevocations();
      return session;
    } catch (error) {
      if (error instanceof ApiError && error.code === 'unauthenticated') {
        throw new ApiError('credentials', 'Usuario o contraseña incorrectos', 401);
      }
      throw error;
    } finally { this.loginPending = false; }
  }

  async refreshAccount(signal?: AbortSignal): Promise<LoginSession> {
    const session = this.restore();
    if (!session) throw new ApiError('unauthenticated', 'No hay una sesión guardada');
    const user = await this.http.json('/v1/auth/me', { token: session.access_token, signal }, parseUser);
    const updated = { ...session, user };
    const state = this.store.update(current => current.session?.access_token === session.access_token
      ? { ...current, session: updated } : current);
    if (state.session?.access_token !== session.access_token) throw new DOMException('La sesión cambió', 'AbortError');
    return updated;
  }

  logout(): void {
    this.generation++;
    this.store.update(state => ({
      session: null,
      pendingRevocations: state.session
        ? [...new Set([...state.pendingRevocations, state.session.access_token])] : state.pendingRevocations,
    }));
    this.retryRevocations();
  }

  flushPendingRevocations(): Promise<boolean> {
    if (!this.flushing) this.flushing = this.flush().finally(() => { this.flushing = null; });
    return this.flushing;
  }

  private async flush(): Promise<boolean> {
    for (const token of this.store.read().pendingRevocations) {
      try { await this.http.empty('/v1/auth/logout', { method: 'POST', token }); }
      catch (error) {
        if (error instanceof ApiError && error.code !== 'storage' && error.code !== 'configuration') return false;
        throw error;
      }
      this.store.update(state => ({ ...state, pendingRevocations: state.pendingRevocations.filter(item => item !== token) }));
    }
    return this.store.read().pendingRevocations.length === 0;
  }

  private queueRevocation(token: string): void {
    this.store.update(state => ({ ...state, pendingRevocations: [...new Set([...state.pendingRevocations, token])] }));
  }

  private retryRevocations(): void {
    void this.flushPendingRevocations().catch(() => { /* La cola queda guardada para el siguiente intento. */ });
  }
}
