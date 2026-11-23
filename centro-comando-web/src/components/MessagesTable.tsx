// src/components/MessagesTable.tsx
import { describeAuthenticity } from '../services/reports/merge-reports.ts';
import type { ReportItem } from '../services/reports/models.ts';

interface MessagesTableProps {
  items: readonly ReportItem[];
  selectedId?: string;
  onSelect: (item: ReportItem) => void;
  hasMore: boolean;
  loadingMore: boolean;
  onLoadMore: () => void;
}

function readText(payload: Record<string, unknown>, key: string): string | null {
  const value = payload[key];
  return typeof value === 'string' && value.trim().length > 0 ? value : null;
}

function readFloor(payload: Record<string, unknown>): string {
  const floor = payload.floor;
  return typeof floor === 'number' && Number.isFinite(floor) ? ` — Piso ${floor}` : '';
}

export function MessagesTable({
  items,
  selectedId,
  onSelect,
  hasMore,
  loadingMore,
  onLoadMore,
}: MessagesTableProps) {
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
          Bandeja Oficial de Reportes — Nodo Ciudad Universitaria (API J2)
        </h3>
        <span style={{ fontSize: '12px', color: '#FDE68A', fontWeight: 600 }}>
          {items.length} cargados
        </span>
      </div>

      <div style={{ overflowX: 'auto', padding: '8px 12px 16px 12px' }}>
        {items.length === 0 ? (
          <div style={{ padding: '28px 12px', textAlign: 'center', color: '#64748B', fontSize: '13px' }}>
            No hay reportes registrados para el filtro actual.
          </div>
        ) : (
          <table style={{ width: '100%', textAlign: 'left', borderCollapse: 'collapse', fontSize: '13px', color: '#1E293B' }}>
            <thead>
              <tr style={{ backgroundColor: '#F8FAFC', color: '#475569', borderBottom: '2px solid #CBD5E1' }}>
                <th style={{ padding: '10px 8px' }}>Prioridad / Tipo</th>
                <th style={{ padding: '10px 8px' }}>Facultad / Detalle del Reporte</th>
                <th style={{ padding: '10px 8px' }}>Saltos / Autenticidad</th>
                <th style={{ padding: '10px 8px' }}>Recepción en Nodo</th>
              </tr>
            </thead>
            <tbody>
              {items.map((item) => {
                const { message } = item;
                const isSelected = message.id === selectedId;
                const isP1 = message.priority === 'P1';
                const authView = describeAuthenticity(item.authenticity, message.signature !== null);
                const building = readText(message.payload, 'building') ?? 'Campus General UNMSM';
                const detail =
                  readText(message.payload, 'description') ??
                  readText(message.payload, 'condition') ??
                  readText(message.payload, 'title') ??
                  'Sin descripción adicional';

                return (
                  <tr
                    key={message.id}
                    onClick={() => onSelect(item)}
                    style={{
                      borderBottom: '1px solid #E2E8F0',
                      cursor: 'pointer',
                      backgroundColor: isSelected ? '#FDF2F2' : isP1 ? '#FFF8F8' : '#FFFFFF',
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
                        {building}
                        {readFloor(message.payload)}
                      </div>
                      <div style={{ color: '#334155', fontSize: '12px', marginTop: '3px' }}>
                        {detail}
                      </div>
                    </td>

                    <td style={{ padding: '12px 8px', fontSize: '12px' }}>
                      <span style={{ color: '#6B0F1A', fontWeight: 700 }}>
                        {item.min_hop_count !== null ? `${item.min_hop_count} / ${message.max_hops} hops` : 'Sin saltos'}
                      </span>
                      <div
                        style={{
                          fontSize: '11px',
                          color: authView.tone === 'verified' ? '#15803D' : '#B45309',
                          fontWeight: 600,
                          marginTop: '2px',
                        }}
                      >
                        {authView.isVerified ? '✔ ' : '⚠ '}
                        {authView.label}
                      </div>
                    </td>

                    <td style={{ padding: '12px 8px', fontSize: '12px' }}>
                      <div style={{ fontWeight: 700, color: item.ack_node ? '#15803D' : '#64748B' }}>
                        {item.ack_node ? 'ACK_NODE confirmado' : 'Sin ACK_NODE'}
                      </div>
                      <div style={{ fontSize: '11px', color: '#64748B', marginTop: '2px' }}>
                        {item.reception_count} {item.reception_count === 1 ? 'recepción' : 'recepciones'}
                      </div>
                      <div style={{ fontSize: '10px', color: '#94A3B8', marginTop: '2px' }}>
                        Atención operativa: pendiente de API R3
                      </div>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        )}

        {hasMore && (
          <div style={{ marginTop: '14px', textAlign: 'center' }}>
            <button
              type="button"
              onClick={onLoadMore}
              disabled={loadingMore}
              style={{
                backgroundColor: '#6B0F1A',
                color: '#FFFFFF',
                border: 'none',
                padding: '8px 18px',
                borderRadius: '4px',
                cursor: loadingMore ? 'wait' : 'pointer',
                fontWeight: 700,
                fontSize: '12px',
              }}
            >
              {loadingMore ? 'Cargando más reportes...' : 'Cargar siguiente página'}
            </button>
          </div>
        )}
      </div>
    </div>
  );
}