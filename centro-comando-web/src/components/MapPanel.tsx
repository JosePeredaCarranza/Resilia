// src/components/MapPanel.tsx
import type { ResiliaPacket } from '../types/resilia';

interface MapPanelProps {
  selectedPacket?: ResiliaPacket;
}

export function MapPanel({ selectedPacket }: MapPanelProps) {
  const defaultLat = -12.0553;
  const defaultLon = -77.0805;

  const loc = selectedPacket?.message.payload.location;
  const lat = loc?.lat ?? defaultLat;
  const lon = loc?.lon ?? defaultLon;

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '16px' }}>
      <div
        style={{
          backgroundColor: '#FFFFFF',
          borderRadius: '6px',
          height: '360px',
          display: 'flex',
          flexDirection: 'column',
          border: '1px solid #E2E8F0',
          boxShadow: '0 2px 6px rgba(0,0,0,0.06)',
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
          <h3 style={{ margin: 0, fontSize: '15px', fontWeight: 700 }}>
            Mapa de Monitoreo — Ciudad Universitaria UNMSM
          </h3>
          {loc ? (
            <span style={{ color: '#FDE68A', fontSize: '12px', fontWeight: 600 }}>
              📍 {lat.toFixed(5)}, {lon.toFixed(5)} (±{loc.accuracy_m ?? 5}m)
            </span>
          ) : (
            <span style={{ color: '#FCA5A5', fontSize: '12px' }}>
              ⚠ Sin GPS (Referencia de pabellón)
            </span>
          )}
        </div>
        <div style={{ flex: 1 }}>
          <iframe
            width="100%"
            height="100%"
            style={{ border: 0 }}
            loading="lazy"
            src={`https://maps.google.com/maps?q=${lat},${lon}&z=17&output=embed`}
          ></iframe>
        </div>
      </div>

      {selectedPacket && (
        <div
          style={{
            backgroundColor: '#FFFFFF',
            borderRadius: '6px',
            padding: '16px',
            color: '#334155',
            fontSize: '12px',
            border: '1px solid #E2E8F0',
            borderLeft: '4px solid #6B0F1A',
            boxShadow: '0 2px 6px rgba(0,0,0,0.06)',
          }}
        >
          <h4 style={{ margin: '0 0 10px 0', color: '#6B0F1A', fontSize: '14px', borderBottom: '1px solid #E2E8F0', paddingBottom: '6px' }}>
            Ficha Técnica del Paquete — UUID: {selectedPacket.message.id}
          </h4>
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '8px' }}>
            <div><strong>Emisor (origin_id):</strong> {selectedPacket.message.origin_id}</div>
            <div><strong>Versión Protocolo:</strong> v{selectedPacket.message.protocol_version}</div>
            <div><strong>Creado (UTC):</strong> {selectedPacket.message.created_at}</div>
            <div><strong>Expira (UTC):</strong> {selectedPacket.message.expires_at}</div>
            <div><strong>Estado Nodo UNMSM:</strong> {selectedPacket.local_state?.ack_node ? '✅ ACK_NODE' : '⏳ Pendiente'}</div>
            <div><strong>Servidor Externo:</strong> {selectedPacket.local_state?.ack_central ? '✅ ACK_CENTRAL' : '⏳ Diferido'}</div>
          </div>
        </div>
      )}
    </div>
  );
}