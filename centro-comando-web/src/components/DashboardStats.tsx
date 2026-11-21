// src/components/DashboardStats.tsx
import type { CSSProperties } from 'react';
import type { ReportItem, ReportSummary } from '../services/reports/models.ts';

interface DashboardStatsProps {
  items: readonly ReportItem[];
  summary: ReportSummary | null;
}

export function DashboardStats({ items, summary }: DashboardStatsProps) {
  const totalReports = summary ? summary.total_reports : items.length;
  const sosCount = summary
    ? summary.by_type.SOS
    : items.filter((item) => item.message.type === 'SOS').length;
  const verifiedCount = summary
    ? (summary.by_authenticity.VERIFIED ?? 0)
    : items.filter((item) => item.authenticity === 'VERIFIED').length;
  const unverifiedCount = Math.max(0, totalReports - verifiedCount);

  const hopsValues = items
    .map((item) => item.min_hop_count)
    .filter((hops): hops is number => hops !== null);
  const avgHops =
    hopsValues.length > 0
      ? (hopsValues.reduce((acc, value) => acc + value, 0) / hopsValues.length).toFixed(1)
      : '—';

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