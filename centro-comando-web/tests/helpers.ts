import type { LoginSession } from '../src/services/auth/models.ts';
import type { ReportItem, ReportSummary } from '../src/services/reports/models.ts';

export class MemoryStorage {
  readonly entries = new Map<string, string>();
  failRead = false;
  failWrite = false;
  getItem(key: string): string | null {
    if (this.failRead) throw new Error('Lectura bloqueada');
    return this.entries.get(key) ?? null;
  }
  setItem(key: string, value: string): void {
    if (this.failWrite) throw new Error('Escritura bloqueada');
    this.entries.set(key, value);
  }
}

export function session(token = 'token-de-prueba', role = 'OPERATOR'): LoginSession {
  return {
    access_token: token, token_type: 'bearer', expires_in: null,
    user: { id: '00000000-0000-4000-8000-000000000001', username: 'operador-prueba', role },
  };
}

export function json(value: unknown, status = 200): Response {
  return new Response(JSON.stringify(value), { status, headers: { 'Content-Type': 'application/json' } });
}

export function report(): ReportItem {
  return {
    message: {
      protocol_version: 1, id: '00000000-0000-4000-8000-000000000002', origin_id: 'android-prueba',
      type: 'SOS', priority: 'P1', created_at: '2026-11-16T10:00:00Z', expires_at: '2026-11-17T10:00:00Z',
      max_hops: 8, payload: { description: 'SOS ficticio para pruebas' }, signature: null,
    },
    authenticity: 'UNVERIFIED', ack_node: true, reception_count: 1,
    first_received_at: '2026-11-16T10:01:00Z', last_received_at: '2026-11-16T10:01:00Z', min_hop_count: 0,
  };
}

export function summary(): ReportSummary {
  return {
    total_reports: 1, total_receptions: 2,
    by_type: { SOS: 1, INCIDENT: 0, NOTICE: 0, CHECK_IN: 0, REPORT_CONFIRMATION: 0, DELIVERY_RECEIPT: 0 },
    by_priority: { P1: 1, P2: 0, P3: 0, P4: 0, P5: 0 }, by_authenticity: { UNVERIFIED: 1 },
  };
}

export function deferred<T>() {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>(done => { resolve = done; });
  return { promise, resolve };
}
