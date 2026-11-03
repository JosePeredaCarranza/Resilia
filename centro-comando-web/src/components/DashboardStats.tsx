// src/components/DashboardStats.tsx
import type { ResiliaPacket } from '../types/resilia';

interface DashboardStatsProps {
  packets: ResiliaPacket[];
}

export function DashboardStats({ packets }: DashboardStatsProps) {
  const total = packets.length;
  const sosCount = packets.filter(p => p.message.type === 'SOS' && p.local_state?.attention_status !== 'RESOLVED').length;
  const unverifiedCount = packets.filter(p => p.local_state?.auth_status !== 'VERIFIED').length;
  const avgHops = total > 0 
    ? (packets.reduce((acc, p) => acc + p.transit.hop_count, 0) / total).toFixed(1) 
    : '0';

  const cardStyle = {
    padding: '16px',
    backgroundColor: '#1e1e1e',
    borderRadius: '8px',
    flex: 1,
    border: '1px solid #333'
  };

  return (
    <div style={{ display: 'flex', gap: '16px', marginBottom: '20px' }}>
      <div style={cardStyle}>
        <div style={{ color: '#888', fontSize: '12px', textTransform: 'uppercase' }}>Paquetes P2P Recibidos</div>
        <div style={{ fontSize: '28px', fontWeight: 'bold', color: '#fff', marginTop: '4px' }}>{total}</div>
      </div>

      <div style={{ ...cardStyle, borderColor: sosCount > 0 ? '#d32f2f' : '#333', backgroundColor: sosCount > 0 ? 'rgba(211, 47, 47, 0.1)' : '#1e1e1e' }}>
        <div style={{ color: '#ef5350', fontSize: '12px', textTransform: 'uppercase', fontWeight: 'bold' }}>SOS Activos (P1)</div>
        <div style={{ fontSize: '28px', fontWeight: 'bold', color: '#ef5350', marginTop: '4px' }}>{sosCount}</div>
      </div>

      <div style={cardStyle}>
        <div style={{ color: '#03a9f4', fontSize: '12px', textTransform: 'uppercase' }}>Promedio Saltos (Hops)</div>
        <div style={{ fontSize: '28px', fontWeight: 'bold', color: '#03a9f4', marginTop: '4px' }}>{avgHops}</div>
      </div>

      <div style={cardStyle}>
        <div style={{ color: '#ffa726', fontSize: '12px', textTransform: 'uppercase' }}>Sin Firma Verificada</div>
        <div style={{ fontSize: '28px', fontWeight: 'bold', color: '#ffa726', marginTop: '4px' }}>{unverifiedCount}</div>
      </div>
    </div>
  );
}