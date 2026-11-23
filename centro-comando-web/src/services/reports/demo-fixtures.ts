// src/services/reports/demo-fixtures.ts
import type { MessageType } from '../../types/resilia.ts';
import { formatUtcSeconds } from './merge-reports.ts';
import type { ReportItem, ReportSummary } from './models.ts';

export function createInitialDemoReports(): ReportItem[] {
  const now = Date.now();
  return [
    {
      message: {
        protocol_version: 1,
        id: '550e8400-e29b-41d4-a716-446655440000',
        origin_id: 'android-fisi-8f42',
        type: 'SOS',
        priority: 'P1',
        created_at: formatUtcSeconds(new Date(now)),
        expires_at: formatUtcSeconds(new Date(now + 86_400_000)),
        max_hops: 8,
        payload: {
          description: '[DEMO] Persona atrapada en escalera por sismo, requiere brigada',
          building: 'Facultad de Ingeniería de Sistemas e Informática (FISI)',
          floor: 3,
          location: { lat: -12.0553, lon: -77.0805, accuracy_m: 8 },
        },
        signature: {
          algorithm: 'Ed25519',
          key_id: 'key-brigada-01',
          value: 'firma-demo-no-productiva',
        },
      },
      authenticity: 'UNVERIFIED_KEY',
      ack_node: true,
      reception_count: 2,
      first_received_at: formatUtcSeconds(new Date(now)),
      last_received_at: formatUtcSeconds(new Date(now)),
      min_hop_count: 2,
    },
    {
      message: {
        protocol_version: 1,
        id: '7c9e6679-7425-40de-944b-e07fc1f90ae7',
        origin_id: 'android-med-2a10',
        type: 'INCIDENT',
        priority: 'P2',
        created_at: formatUtcSeconds(new Date(now - 300_000)),
        expires_at: formatUtcSeconds(new Date(now + 43_200_000)),
        max_hops: 10,
        payload: {
          description: '[DEMO] Puerta vehicular N° 3 bloqueada por escombros',
          building: 'Puerta 3 - Av. Amézaga',
          floor: null,
          location: { lat: -12.0571, lon: -77.0822, accuracy_m: null },
        },
        signature: null,
      },
      authenticity: 'UNVERIFIED',
      ack_node: true,
      reception_count: 1,
      first_received_at: formatUtcSeconds(new Date(now - 240_000)),
      last_received_at: formatUtcSeconds(new Date(now - 240_000)),
      min_hop_count: 4,
    },
  ];
}

export function createSimulatedDemoReport(): ReportItem {
  const pabellones = ['FISI', 'Facultad de Letras', 'Comedor Universitario', 'Biblioteca Central', 'FIEE'];
  const tipos: MessageType[] = ['SOS', 'INCIDENT', 'NOTICE', 'CHECK_IN'];
  const tipo = tipos[Math.floor(Math.random() * tipos.length)] ?? 'SOS';
  const now = Date.now();
  const hasGps = Math.random() > 0.25;

  return {
    message: {
      protocol_version: 1,
      id: crypto.randomUUID(),
      origin_id: `android-demo-${Math.floor(1000 + Math.random() * 9000)}`,
      type: tipo,
      priority: tipo === 'SOS' ? 'P1' : tipo === 'INCIDENT' ? 'P2' : 'P3',
      created_at: formatUtcSeconds(new Date(now)),
      expires_at: formatUtcSeconds(new Date(now + 86_400_000)),
      max_hops: 8,
      payload: {
        title: tipo === 'NOTICE' ? '[DEMO] Comunicado preventivo de brigada' : undefined,
        condition: tipo === 'CHECK_IN' ? '[DEMO] Estudiante ileso en punto de reunión' : undefined,
        description: '[DEMO] Reporte simulado en modo de prueba',
        building: pabellones[Math.floor(Math.random() * pabellones.length)] ?? 'FISI',
        floor: Math.floor(1 + Math.random() * 4),
        location: hasGps
          ? {
              lat: -12.0553 + (Math.random() - 0.5) * 0.006,
              lon: -77.0805 + (Math.random() - 0.5) * 0.006,
              accuracy_m: Math.random() > 0.4 ? Math.floor(5 + Math.random() * 15) : null,
            }
          : null,
      },
      signature: Math.random() > 0.5 ? { algorithm: 'Ed25519', key_id: 'key-demo', value: 'sig-demo' } : null,
    },
    authenticity: 'UNVERIFIED',
    ack_node: true,
    reception_count: 1,
    first_received_at: formatUtcSeconds(new Date(now)),
    last_received_at: formatUtcSeconds(new Date(now)),
    min_hop_count: Math.floor(Math.random() * 6),
  };
}

export function buildDemoSummary(items: readonly ReportItem[]): ReportSummary {
  const byType: ReportSummary['by_type'] = {
    SOS: 0, INCIDENT: 0, NOTICE: 0, REPORT_CONFIRMATION: 0, DELIVERY_RECEIPT: 0, CHECK_IN: 0,
  };
  const byPriority: ReportSummary['by_priority'] = { P1: 0, P2: 0, P3: 0, P4: 0, P5: 0 };
  const byAuthenticity: Record<string, number> = {};
  let totalReceptions = 0;

  for (const item of items) {
    byType[item.message.type] += 1;
    byPriority[item.message.priority] += 1;
    byAuthenticity[item.authenticity] = (byAuthenticity[item.authenticity] ?? 0) + 1;
    totalReceptions += item.reception_count;
  }

  return {
    total_reports: items.length,
    total_receptions: totalReceptions,
    by_type: byType,
    by_priority: byPriority,
    by_authenticity: byAuthenticity,
  };
}