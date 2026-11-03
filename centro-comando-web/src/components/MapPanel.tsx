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
      <div style={{ backgroundColor: '#1e1e1e', borderRadius: '8px', padding: '16px', height: '360px', display: 'flex', flexDirection: 'column', border: '1px solid #333' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '10px' }}>
          <h3 style={{ margin: 0, color: '#fff', fontSize: '16px' }}>Geolocalización Campus UNMSM</h3>
          {loc ? (
            <span style={{ color: '#4caf50', fontSize: '12px' }}>
              📍 GPS: {lat.toFixed(5)}, {lon.toFixed(5)} (±{loc.accuracy_m ?? 5}m)
            </span>
          ) : (
            <span style={{ color: '#ffa726', fontSize: '12px' }}>⚠️ Reporte sin coordenadas GPS (Solo referencia de pabellón)</span>
          )}
        </div>
        <div style={{ flex: 1, borderRadius: '6px', overflow: 'hidden', border: '1px solid #333' }}>
          <iframe 
            width="100%" 
            height="100%" 
            style={{ border: 0, filter: 'invert(90%) hue-rotate(180deg)' }}
            loading="lazy" 
            src={`https://maps.google.com/maps?q=${lat},${lon}&z=17&output=embed`}
          ></iframe>
        </div>
      </div>

      
      {selectedPacket && (
        <div style={{ backgroundColor: '#1e1e1e', borderRadius: '8px', padding: '16px', color: '#ccc', fontSize: '12px', border: '1px solid #333' }}>
          <h4 style={{ margin: '0 0 10px 0', color: '#fff', fontSize: '14px' }}>Inspector de Paquete (UUID: {selectedPacket.message.id})</h4>
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '8px' }}>
            <div><strong>Emisor (origin_id):</strong> {selectedPacket.message.origin_id}</div>
            <div><strong>Versión Protocolo:</strong> v{selectedPacket.message.protocol_version}</div>
            <div><strong>Creado (UTC):</strong> {selectedPacket.message.created_at}</div>
            <div><strong>Expira (UTC):</strong> {selectedPacket.message.expires_at}</div>
            <div><strong>Comprobante Local:</strong> {selectedPacket.local_state?.ack_node ? '✅ ACK_NODE' : '⏳ Pendiente'}</div>
            <div><strong>Sincronización Externa:</strong> {selectedPacket.local_state?.ack_central ? '✅ ACK_CENTRAL' : '❌ Sin conexión'}</div>
          </div>
        </div>
      )}
    </div>
  );
}