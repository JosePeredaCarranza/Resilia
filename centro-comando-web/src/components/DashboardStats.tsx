// src/components/DashboardStats.tsx
import type { ResiliaPacket } from '../types/resilia';

interface DashboardStatsProps {
  packets: ResiliaPacket[];
}

export function DashboardStats({ packets }: DashboardStatsProps) {
  const total = packets.length;
  const sosCount = packets.filter(
    (p) => p.message.type === 'SOS' && p.local_state?.attention_status !== 'RESOLVED'
  ).length;
  const unverifiedCount = packets.filter(
    (p) => p.local_state?.auth_status !== 'VERIFIED'
  ).length;
  const avgHops =
    total > 0
      ? (packets.reduce((acc, p) => acc + p.transit.hop_count, 0) / total).toFixed(1)
      : '0';

  const cardBase: React.CSSProperties = {
    padding: '18px 20px',
    backgroundColor: '#FFFFFF',
    borderRadius: '6px',
    flex: 1,
    boxShadow: '0 2px 6px rgba(0, 0, 0, 0.06)',
    border: '1px solid #E2E8F0',
    borderTop: '4px solid #6B0F1A',
  };

  return (
    <div style={{ display: 'flex', gap: '16px', marginBottom: '22px' }}>
      <div style={cardBase}>
        <div style={{ color: '#5A6A85', fontSize: '11px', fontWeight: 700, textTransform: 'uppercase', letterSpacing: '0.5px' }}>
          Paquetes P2P Recibidos
        </div>
        <div style={{ fontSize: '30px', fontWeight: 800, color: '#1E293B', marginTop: '6px' }}>
          {total}
        </div>
        <div style={{ fontSize: '11px', color: '#64748B', marginTop: '2px' }}>
          Consolidados en Nodo UNMSM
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
          Alertas SOS Activas (P1)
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
          Promedio Saltos (Hops)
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
          Sin Firma Verificada
        </div>
        <div style={{ fontSize: '30px', fontWeight: 800, color: '#334155', marginTop: '6px' }}>
          {unverifiedCount}
        </div>
        <div style={{ fontSize: '11px', color: '#64748B', marginTop: '2px' }}>
          Pendientes de validación Ed25519
        </div>
      </div>
    </div>
  );
}