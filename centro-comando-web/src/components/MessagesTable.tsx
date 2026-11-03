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
    <div style={{ backgroundColor: '#1e1e1e', borderRadius: '8px', padding: '16px', color: '#fff', border: '1px solid #333' }}>
      <h3 style={{ marginTop: 0, borderBottom: '1px solid #333', paddingBottom: '10px', fontSize: '16px' }}>
        Bandeja de Entrada del Nodo (Contrato v1)
      </h3>
      <div style={{ overflowX: 'auto' }}>
        <table style={{ width: '100%', textAlign: 'left', borderCollapse: 'collapse', fontSize: '13px' }}>
          <thead>
            <tr style={{ color: '#888', borderBottom: '1px solid #333' }}>
              <th style={{ padding: '10px 6px' }}>Prioridad / Tipo</th>
              <th style={{ padding: '10px 6px' }}>Ubicación / Detalle</th>
              <th style={{ padding: '10px 6px' }}>Saltos P2P</th>
              <th style={{ padding: '10px 6px' }}>Estado Atención</th>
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
                    borderBottom: '1px solid #2a2a2a', 
                    cursor: 'pointer',
                    backgroundColor: isSelected ? '#2c3e50' : isP1 ? 'rgba(211, 47, 47, 0.08)' : 'transparent'
                  }}
                >
                  <td style={{ padding: '12px 6px' }}>
                    <span style={{ 
                      backgroundColor: isP1 ? '#d32f2f' : message.priority === 'P2' ? '#f57c00' : '#0288d1', 
                      padding: '2px 6px', borderRadius: '4px', fontSize: '11px', fontWeight: 'bold', marginRight: '6px'
                    }}>
                      {message.priority}
                    </span>
                    <strong>{message.type}</strong>
                    <div style={{ fontSize: '11px', color: '#888', marginTop: '4px' }}>
                      {new Date(message.created_at).toLocaleTimeString()} • {message.origin_id}
                    </div>
                  </td>

                  <td style={{ padding: '12px 6px' }}>
                    <div style={{ fontWeight: 'bold', color: '#e0e0e0' }}>
                      {message.payload.building || 'Ubicación general'} 
                      {message.payload.floor ? ` (Piso ${message.payload.floor})` : ''}
                    </div>
                    <div style={{ color: '#aaa', fontSize: '12px', marginTop: '2px' }}>
                      {message.payload.description || message.payload.condition || message.payload.title}
                    </div>
                  </td>

                  <td style={{ padding: '12px 6px', fontSize: '12px' }}>
                    <span style={{ color: '#03a9f4', fontWeight: 'bold' }}>
                      {transit.hop_count} / {message.max_hops}
                    </span>
                    <div style={{ fontSize: '10px', color: message.signature ? '#4caf50' : '#ffa726' }}>
                      {message.signature ? '🔒 Ed25519' : '⚠️ Sin firma'}
                    </div>
                  </td>

                  <td style={{ padding: '12px 6px' }} onClick={(e) => e.stopPropagation()}>
                    <select 
                      value={local_state?.attention_status || 'NEW'}
                      onChange={(e) => onStatusChange(message.id, e.target.value as AttentionStatus)}
                      style={{
                        backgroundColor: '#121212', color: '#fff', border: '1px solid #444',
                        padding: '4px 8px', borderRadius: '4px', fontSize: '12px'
                      }}
                    >
                      <option value="NEW">🔴 NEW</option>
                      <option value="IN_REVIEW">🟡 IN_REVIEW</option>
                      <option value="ASSIGNED">🔵 ASSIGNED</option>
                      <option value="RESOLVED">🟢 RESOLVED</option>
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