// src/components/MessagesTable.tsx
import type { ResiliaPacket, AttentionStatus } from '../types/resilia';

interface MessagesTableProps {
  packets: ResiliaPacket[];
  selectedId?: string;
  onSelect: (packet: ResiliaPacket) => void;
  onStatusChange: (id: string, newStatus: AttentionStatus) => void;
}

export function MessagesTable({ packets, selectedId, onSelect, onStatusChange }: MessagesTableProps) {
  return (
    <div
      style={{
        backgroundColor: '#FFFFFF',
        borderRadius: '6px',
        boxShadow: '0 2px 6px rgba(0,0,0,0.06)',
        border: '1px solid #E2E8F0',
        overflow: 'hidden',
      }}
    >
      <div
        style={{
          backgroundColor: '#6B0F1A',
          color: '#FFFFFF',
          padding: '12px 16px',
          display: 'flex',
          justifyContent: 'space-between',
          alignItems: 'center',
          borderBottom: '3px solid #D4AF37',
        }}
      >
        <h3 style={{ margin: 0, fontSize: '15px', fontWeight: 700, letterSpacing: '0.3px' }}>
          Bandeja Oficial de Reportes — Nodo Ciudad Universitaria (Contrato v1)
        </h3>
        <span style={{ fontSize: '12px', color: '#FDE68A', fontWeight: 600 }}>
          {packets.length} registros
        </span>
      </div>

      <div style={{ overflowX: 'auto', padding: '8px 12px 16px 12px' }}>
        <table style={{ width: '100%', textAlign: 'left', borderCollapse: 'collapse', fontSize: '13px', color: '#1E293B' }}>
          <thead>
            <tr style={{ backgroundColor: '#F8FAFC', color: '#475569', borderBottom: '2px solid #CBD5E1' }}>
              <th style={{ padding: '10px 8px' }}>Prioridad / Tipo</th>
              <th style={{ padding: '10px 8px' }}>Facultad / Detalle del Reporte</th>
              <th style={{ padding: '10px 8px' }}>Saltos P2P</th>
              <th style={{ padding: '10px 8px' }}>Estado de Atención</th>
            </tr>
          </thead>
          <tbody>
            {packets.map((pkt) => {
              const { message, transit, local_state } = pkt;
              const isSelected = message.id === selectedId;
              const isP1 = message.priority === 'P1';

              return (
                <tr
                  key={message.id}
                  onClick={() => onSelect(pkt)}
                  style={{
                    borderBottom: '1px solid #E2E8F0',
                    cursor: 'pointer',
                    backgroundColor: isSelected
                      ? '#FDF2F2'
                      : isP1
                      ? '#FFF8F8'
                      : '#FFFFFF',
                    borderLeft: isSelected ? '4px solid #6B0F1A' : '4px solid transparent',
                  }}
                >
                  <td style={{ padding: '12px 8px' }}>
                    <span
                      style={{
                        backgroundColor: isP1 ? '#C62828' : message.priority === 'P2' ? '#D97706' : '#6B0F1A',
                        color: '#FFFFFF',
                        padding: '3px 7px',
                        borderRadius: '4px',
                        fontSize: '11px',
                        fontWeight: 700,
                        marginRight: '6px',
                      }}
                    >
                      {message.priority}
                    </span>
                    <strong style={{ color: '#0F172A' }}>{message.type}</strong>
                    <div style={{ fontSize: '11px', color: '#64748B', marginTop: '4px' }}>
                      {new Date(message.created_at).toLocaleTimeString()} • {message.origin_id}
                    </div>
                  </td>

                  <td style={{ padding: '12px 8px' }}>
                    <div style={{ fontWeight: 700, color: '#6B0F1A' }}>
                      {message.payload.building || 'Campus General UNMSM'}
                      {message.payload.floor ? ` — Piso ${message.payload.floor}` : ''}
                    </div>
                    <div style={{ color: '#334155', fontSize: '12px', marginTop: '3px' }}>
                      {message.payload.description || message.payload.condition || message.payload.title}
                    </div>
                  </td>

                  <td style={{ padding: '12px 8px', fontSize: '12px' }}>
                    <span style={{ color: '#6B0F1A', fontWeight: 700 }}>
                      {transit.hop_count} / {message.max_hops} hops
                    </span>
                    <div
                      style={{
                        fontSize: '11px',
                        color: message.signature ? '#15803D' : '#B45309',
                        fontWeight: 600,
                        marginTop: '2px',
                      }}
                    >
                      {message.signature ? '✔ Firma Ed25519' : '⚠ Sin firma'}
                    </div>
                  </td>

                  <td style={{ padding: '12px 8px' }} onClick={(e) => e.stopPropagation()}>
                    <select
                      value={local_state?.attention_status || 'NEW'}
                      onChange={(e) => onStatusChange(message.id, e.target.value as AttentionStatus)}
                      style={{
                        backgroundColor: '#F8FAFC',
                        color: '#1E293B',
                        border: '1px solid #CBD5E1',
                        padding: '6px 8px',
                        borderRadius: '4px',
                        fontSize: '12px',
                        fontWeight: 600,
                      }}
                    >
                      <option value="NEW">🔴 NEW (Nuevo)</option>
                      <option value="IN_REVIEW">🟡 IN_REVIEW (En revisión)</option>
                      <option value="ASSIGNED">🔵 ASSIGNED (Brigada asignada)</option>
                      <option value="RESOLVED">🟢 RESOLVED (Resuelto)</option>
                    </select>
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>
    </div>
  );
}