// src/components/MapPanel.tsx
import { describeAuthenticity, extractReportLocation } from '../services/reports/merge-reports.ts';
import type { ReportItem } from '../services/reports/models.ts';

interface MapPanelProps {
  selectedReport?: ReportItem;
}

const CAMPUS_CENTER = { lat: -12.0553, lon: -77.0805 };

export function MapPanel({ selectedReport }: MapPanelProps) {
  const loc = selectedReport ? extractReportLocation(selectedReport.message.payload) : null;
  const mapLat = loc ? loc.lat : CAMPUS_CENTER.lat;
  const mapLon = loc ? loc.lon : CAMPUS_CENTER.lon;
  const authView = selectedReport
    ? describeAuthenticity(selectedReport.authenticity, selectedReport.message.signature !== null)
    : null;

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
            gap: '8px',
            borderBottom: '3px solid #D4AF37',
          }}
        >
          <h3 style={{ margin: 0, fontSize: '15px', fontWeight: 700 }}>
            Mapa de Monitoreo — Ciudad Universitaria UNMSM
          </h3>
          {loc ? (
            <span style={{ color: '#FDE68A', fontSize: '12px', fontWeight: 600 }}>
              📍 {loc.lat.toFixed(5)}, {loc.lon.toFixed(5)}{' '}
              {loc.accuracy_m !== null ? `(±${loc.accuracy_m}m)` : '(precisión no informada)'}
            </span>
          ) : (
            <span style={{ color: '#FCA5A5', fontSize: '12px' }}>
              Vista general del campus (reporte sin coordenadas GPS)
            </span>
          )}
        </div>
        <div style={{ flex: 1 }}>
          <iframe
            title="Mapa de Ciudad Universitaria UNMSM"
            width="100%"
            height="100%"
            style={{ border: 0 }}
            loading="lazy"
            src={`https://maps.google.com/maps?q=${mapLat},${mapLon}&z=17&output=embed`}
          />
        </div>
      </div>

      {selectedReport && authView && (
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
            Ficha Técnica del Reporte — UUID: {selectedReport.message.id}
          </h4>
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '8px' }}>
            <div><strong>Emisor (origin_id):</strong> {selectedReport.message.origin_id}</div>
            <div><strong>Versión Protocolo:</strong> v{selectedReport.message.protocol_version}</div>
            <div><strong>Creado (UTC):</strong> {selectedReport.message.created_at}</div>
            <div><strong>Expira (UTC):</strong> {selectedReport.message.expires_at}</div>
            <div><strong>Confirmación Nodo:</strong> {selectedReport.ack_node ? 'ACK_NODE confirmado' : 'Pendiente'}</div>
            <div><strong>Recepciones / Saltos mín.:</strong> {selectedReport.reception_count} / {selectedReport.min_hop_count ?? '—'}</div>
            <div><strong>Autenticidad:</strong> {authView.label}</div>
            <div><strong>Última recepción:</strong> {selectedReport.last_received_at ?? 'Sin registro'}</div>
          </div>
        </div>
      )}
    </div>
  );
}