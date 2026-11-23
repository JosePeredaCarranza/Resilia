// src/components/DashboardStats.tsx
import type { CSSProperties } from 'react';
import type { ReportItem, ReportSummary } from '../services/reports/models.ts';

interface DashboardStatsProps {
  items: readonly ReportItem[];
  summary: ReportSummary | null;
}

export function DashboardStats({ items, summary }: DashboardStatsProps) {
  let loadedSos = 0;
  let loadedVerified = 0;
  let reportsWithHops = 0;
  let totalHops = 0;

  for (const item of items) {
    if (item.message.type === 'SOS') loadedSos += 1;
    if (item.authenticity === 'VERIFIED') loadedVerified += 1;
    if (item.min_hop_count !== null) {
      reportsWithHops += 1;
      totalHops += item.min_hop_count;
    }
  }

  const totalReports = summary ? summary.total_reports : items.length;
  const sosCount = summary ? summary.by_type.SOS : loadedSos;
  const verifiedCount = summary ? (summary.by_authenticity.VERIFIED ?? 0) : loadedVerified;
  const unverifiedCount = Math.max(0, totalReports - verifiedCount);
  const avgHops = reportsWithHops > 0 ? (totalHops / reportsWithHops).toFixed(1) : '—';

  const cardBase: CSSProperties = {
    padding: '18px 20px',
    backgroundColor: '#FFFFFF',
    borderRadius: '6px',
    flex: 1,
    boxShadow: '0 2px 6px rgba(0, 0, 0, 0.06)',
    border: '1px solid #E2E8F0',
    borderTop: '4px solid #6B0F1A',
  };

  return (
    <div style={{ display: 'flex', gap: '16px', marginBottom: '22px', flexWrap: 'wrap' }}>
      <div style={cardBase}>
        <div style={{ color: '#5A6A85', fontSize: '11px', fontWeight: 700, textTransform: 'uppercase', letterSpacing: '0.5px' }}>
          Reportes en Nodo UNMSM
        </div>
        <div style={{ fontSize: '30px', fontWeight: 800, color: '#1E293B', marginTop: '6px' }}>
          {totalReports}
        </div>
        <div style={{ fontSize: '11px', color: '#64748B', marginTop: '2px' }}>
          {summary ? `${summary.total_receptions} recepciones registradas` : 'Sin resumen del servidor'}
        </div>
      </div>

      <div
        style={{
          ...cardBase,
          borderTop: '4px solid #C62828',
          backgroundColor: sosCount > 0 ? '#FFF5F5' : '#FFFFFF',
        }}
      >
        <div style={{ color: '#C62828', fontSize: '11px', fontWeight: 700, textTransform: 'uppercase', letterSpacing: '0.5px' }}>
          Reportes SOS (P1)
        </div>
        <div style={{ fontSize: '30px', fontWeight: 800, color: '#C62828', marginTop: '6px' }}>
          {sosCount}
        </div>
        <div style={{ fontSize: '11px', color: '#991B1B', marginTop: '2px' }}>
          Atención prioritaria en campus
        </div>
      </div>

      <div style={{ ...cardBase, borderTop: '4px solid #B8860B' }}>
        <div style={{ color: '#5A6A85', fontSize: '11px', fontWeight: 700, textTransform: 'uppercase', letterSpacing: '0.5px' }}>
          Promedio Saltos Mínimos
        </div>
        <div style={{ fontSize: '30px', fontWeight: 800, color: '#8B6508', marginTop: '6px' }}>
          {avgHops}
        </div>
        <div style={{ fontSize: '11px', color: '#64748B', marginTop: '2px' }}>
          Retransmisión Store-and-Forward
        </div>
      </div>

      <div style={{ ...cardBase, borderTop: '4px solid #475569' }}>
        <div style={{ color: '#5A6A85', fontSize: '11px', fontWeight: 700, textTransform: 'uppercase', letterSpacing: '0.5px' }}>
          Sin Autenticidad Verificada
        </div>
        <div style={{ fontSize: '30px', fontWeight: 800, color: '#334155', marginTop: '6px' }}>
          {unverifiedCount}
        </div>
        <div style={{ fontSize: '11px', color: '#64748B', marginTop: '2px' }}>
          Verificados por backend: {verifiedCount}
        </div>
      </div>
    </div>
  );
}