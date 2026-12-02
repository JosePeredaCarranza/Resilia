// src/services/reports/merge-reports.ts
import type { ReportItem } from './models.ts';

export interface ReportConflict {
  id: string;
  reason: 'IMMUTABLE_CONTENT_CONFLICT';
}

export interface MergeReportsResult {
  items: ReportItem[];
  conflicts: ReportConflict[];
}

export interface AuthenticityView {
  label: string;
  isVerified: boolean;
  tone: 'verified' | 'warning' | 'neutral';
}

export interface ReportLocation {
  lat: number;
  lon: number;
  accuracy_m: number | null;
}

function canonicalJson(value: unknown): string {
  if (value === null || typeof value === 'boolean' || typeof value === 'string') {
    return JSON.stringify(value);
  }
  if (typeof value === 'number') {
    if (!Number.isFinite(value)) return 'null';
    return Object.is(value, -0) ? '0' : JSON.stringify(value);
  }
  if (Array.isArray(value)) {
    return `[${value.map((item) => canonicalJson(item)).join(',')}]`;
  }
  if (typeof value === 'object') {
    const entries = Object.entries(value as Record<string, unknown>)
      .filter(([, v]) => v !== undefined)
      .sort(([a], [b]) => a.localeCompare(b));
    return `{${entries.map(([k, v]) => `${JSON.stringify(k)}:${canonicalJson(v)}`).join(',')}}`;
  }
  return 'null';
}

const fingerprints = new WeakMap<ReportItem['message'], string>();

function messageFingerprint(message: ReportItem['message']): string {
  const cached = fingerprints.get(message);
  if (cached !== undefined) return cached;
  const fingerprint = canonicalJson(message);
  fingerprints.set(message, fingerprint);
  return fingerprint;
}

/**
 * Combina reportes por UUID (ROM-01 y ROM-02):
 * - Deduplica dentro del mismo lote recibido y contra la lista existente.
 * - Conserva `message` inmutable y actualiza metadatos devueltos por el nodo.
 * - Si llega el mismo UUID con contenido inmutable distinto, registra conflicto sin sobrescribir.
 */
export function mergeReportPages(
  existing: readonly ReportItem[],
  incoming: readonly ReportItem[],
): MergeReportsResult {
  const byId = new Map<string, { item: ReportItem; fingerprint: string }>();
  const order: string[] = [];
  const conflicts: ReportConflict[] = [];
  const conflictIds = new Set<string>();

  for (const item of existing) {
    const id = item.message.id;
    if (!byId.has(id)) {
      byId.set(id, { item, fingerprint: messageFingerprint(item.message) });
      order.push(id);
    }
  }

  for (const next of incoming) {
    const id = next.message.id;
    const nextFingerprint = messageFingerprint(next.message);
    const current = byId.get(id);

    if (!current) {
      byId.set(id, { item: next, fingerprint: nextFingerprint });
      order.push(id);
      continue;
    }

    if (current.fingerprint !== nextFingerprint) {
      if (!conflictIds.has(id)) {
        conflictIds.add(id);
        conflicts.push({ id, reason: 'IMMUTABLE_CONTENT_CONFLICT' });
      }
      continue;
    }

    byId.set(id, {
      fingerprint: current.fingerprint,
      item: {
        message: current.item.message,
        authenticity: next.authenticity,
        ack_node: next.ack_node,
        reception_count: next.reception_count,
        first_received_at: next.first_received_at,
        last_received_at: next.last_received_at,
        min_hop_count: next.min_hop_count,
      },
    });
  }

  const items: ReportItem[] = [];
  for (const id of order) {
    const entry = byId.get(id);
    if (entry) items.push(entry.item);
  }

  return { items, conflicts };
}

/**
 * Devuelve siempre la versión actualizada del reporte seleccionado (ROM-01).
 */
export function resolveSelectedReport(
  items: readonly ReportItem[],
  selectedId: string | null,
): ReportItem | undefined {
  if (!selectedId) return items[0];
  return items.find((item) => item.message.id === selectedId) ?? items[0];
}

/**
 * Interpreta la autenticidad calculada por el backend sin confiar en la mera presencia de `signature` (ROM-03).
 */
export function describeAuthenticity(authenticity: string, hasSignature: boolean): AuthenticityView {
  if (authenticity === 'VERIFIED') {
    return { label: 'Verificado (Ed25519)', isVerified: true, tone: 'verified' };
  }
  if (authenticity === 'UNVERIFIED_KEY') {
    return { label: 'Clave no verificada (UNVERIFIED_KEY)', isVerified: false, tone: 'warning' };
  }
  if (authenticity === 'UNVERIFIED') {
    return {
      label: hasSignature ? 'Firma sin verificar (UNVERIFIED)' : 'Sin firma verificada',
      isVerified: false,
      tone: 'warning',
    };
  }
  return { label: `Estado: ${authenticity}`, isVerified: false, tone: 'neutral' };
}

/**
 * Extrae ubicación real del payload sin inventar `accuracy_m` ni coordenadas (ROM-06).
 */
export function extractReportLocation(payload: Record<string, unknown>): ReportLocation | null {
  const raw = payload.location;
  if (typeof raw !== 'object' || raw === null || Array.isArray(raw)) return null;
  const loc = raw as Record<string, unknown>;
  if (typeof loc.lat !== 'number' || !Number.isFinite(loc.lat)) return null;
  if (typeof loc.lon !== 'number' || !Number.isFinite(loc.lon)) return null;

  const accuracy =
    typeof loc.accuracy_m === 'number' && Number.isFinite(loc.accuracy_m)
      ? loc.accuracy_m
      : null;

  return { lat: loc.lat, lon: loc.lon, accuracy_m: accuracy };
}

/**
 * Formatea fechas UTC en segundos exactos (`YYYY-MM-DDTHH:MM:SSZ`) conforme al esquema v1 (ROM-05).
 */
export function formatUtcSeconds(date: Date): string {
  return date.toISOString().replace(/\.\d{3}Z$/, 'Z');
}
