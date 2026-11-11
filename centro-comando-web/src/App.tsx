// src/App.tsx
import { useState, useEffect } from 'react';
import type { ResiliaPacket, AttentionStatus, MessageType } from './types/resilia';
import { DashboardStats } from './components/DashboardStats';
import { MessagesTable } from './components/MessagesTable';
import { MapPanel } from './components/MapPanel';
import { fetchNodePackages } from './services/api';

const INITIAL_PACKETS: ResiliaPacket[] = [
  {
    message: {
      protocol_version: 1,
      id: "550e8400-e29b-41d4-a716-446655440000",
      origin_id: "android-fisi-8f42",
      type: "SOS",
      priority: "P1",
      created_at: new Date().toISOString(),
      expires_at: new Date(Date.now() + 86400000).toISOString(),
      max_hops: 8,
      payload: {
        description: "Persona atrapada en escalera por sismo, requiere brigada",
        building: "Facultad de Ingeniería de Sistemas e Informática (FISI)",
        floor: 3,
        location: { lat: -12.0553, lon: -77.0805, accuracy_m: 8 }
      },
      signature: {
        algorithm: "Ed25519",
        key_id: "key-brigada-01",
        value: "eyJhbGciOiJFZDI1NTE5In0"
      }
    },
    transit: { hop_count: 2 },
    local_state: {
      attention_status: "NEW",
      auth_status: "VERIFIED",
      received_at: new Date().toISOString(),
      ack_node: true,
      ack_central: false
    }
  },
  {
    message: {
      protocol_version: 1,
      id: "7c9e6679-7425-40de-944b-e07fc1f90ae7",
      origin_id: "android-med-2a10",
      type: "INCIDENT",
      priority: "P2",
      created_at: new Date(Date.now() - 300000).toISOString(),
      expires_at: new Date(Date.now() + 43200000).toISOString(),
      max_hops: 10,
      payload: {
        description: "Puerta vehicular N° 3 bloqueada por escombros",
        building: "Puerta 3 - Av. Amézaga",
        floor: null,
        location: { lat: -12.0571, lon: -77.0822, accuracy_m: 12 }
      },
      signature: null
    },
    transit: { hop_count: 4 },
    local_state: {
      attention_status: "IN_REVIEW",
      auth_status: "UNVERIFIED",
      received_at: new Date().toISOString(),
      ack_node: true,
      ack_central: true
    }
  }
];

function App() {
  const [packets, setPackets] = useState<ResiliaPacket[]>(INITIAL_PACKETS);
  const [selectedPacket, setSelectedPacket] = useState<ResiliaPacket | undefined>(INITIAL_PACKETS[0]);
  const [filterType, setFilterType] = useState<MessageType | 'ALL'>('ALL');
  const [backendOnline, setBackendOnline] = useState<boolean>(false);
  const [syncCursor, setSyncCursor] = useState<string | undefined>(undefined);

  const sincronizarConBackend = async () => {
    const res = await fetchNodePackages(syncCursor);
    setBackendOnline(res.isOnline);
    if (res.packets && res.packets.length > 0) {
      // Deduplicación por UUID según Sección 6.1 del contrato
      setPackets(prev => {
        const existingIds = new Set(prev.map(p => p.message.id));
        const nuevos = res.packets!.filter(p => !existingIds.has(p.message.id));
        return [...nuevos, ...prev];
      });
    }
    if (res.nextCursor) setSyncCursor(res.nextCursor);
  };

  useEffect(() => {
    sincronizarConBackend();
  }, []);

  const simularBatchIngesta = () => {
    const pabellones = ["FISI", "Facultad de Letras", "Comedor Universitario", "Biblioteca Central", "FIEE"];
    const tipos: MessageType[] = ['SOS', 'INCIDENT', 'NOTICE', 'CHECK_IN'];
    const tipoElegido = tipos[Math.floor(Math.random() * tipos.length)];
    const esSos = tipoElegido === 'SOS';
    
    const nuevoPaquete: ResiliaPacket = {
      message: {
        protocol_version: 1,
        id: crypto.randomUUID(),
        origin_id: `android-node-${Math.floor(1000 + Math.random() * 9000)}`,
        type: tipoElegido,
        priority: esSos ? 'P1' : tipoElegido === 'INCIDENT' ? 'P2' : 'P3',
        created_at: new Date().toISOString(),
        expires_at: new Date(Date.now() + 86400000).toISOString(),
        max_hops: 8,
        payload: {
          title: tipoElegido === 'NOTICE' ? "Aviso de evacuación preventiva" : undefined,
          condition: tipoElegido === 'CHECK_IN' ? "Usuario reporta estar a salvo en zona segura" : undefined,
          description: "Reporte recibido por malla Nearby Connections",
          building: pabellones[Math.floor(Math.random() * pabellones.length)],
          floor: Math.floor(1 + Math.random() * 4),
          location: {
            lat: -12.0553 + (Math.random() - 0.5) * 0.006,
            lon: -77.0805 + (Math.random() - 0.5) * 0.006,
            accuracy_m: Math.floor(5 + Math.random() * 15)
          }
        },
        signature: Math.random() > 0.5 ? { algorithm: "Ed25519", key_id: "key-unmsm", value: "sig_ed25519_valid" } : null
      },
      transit: { hop_count: Math.floor(Math.random() * 6) },
      local_state: {
        attention_status: "NEW",
        auth_status: "UNVERIFIED",
        received_at: new Date().toISOString(),
        ack_node: true,
        ack_central: false
      }
    };

    setPackets(prev => [nuevoPaquete, ...prev]);
    setSelectedPacket(nuevoPaquete);
  };

  const handleStatusChange = (id: string, newStatus: AttentionStatus) => {
    setPackets(prev => prev.map(pkt => 
      pkt.message.id === id && pkt.local_state
        ? { ...pkt, local_state: { ...pkt.local_state, attention_status: newStatus } }
        : pkt
    ));
  };

  const filteredPackets = filterType === 'ALL' 
    ? packets 
    : packets.filter(p => p.message.type === filterType);

  return (
    <div style={{ backgroundColor: '#121212', minHeight: '100vh', padding: '20px', fontFamily: 'system-ui, sans-serif' }}>
      <header style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '20px', backgroundColor: '#1e1e1e', padding: '16px 20px', borderRadius: '8px', border: '1px solid #333' }}>
        <div>
          <h1 style={{ margin: 0, color: '#fff', fontSize: '20px', letterSpacing: '0.5px' }}>
            RESILIA <span style={{ color: '#03a9f4' }}>CENTRO DE COMANDO UNMSM</span>
          </h1>
          <div style={{ color: backendOnline ? '#4caf50' : '#ffa726', fontSize: '12px', marginTop: '4px' }}>
            {backendOnline 
              ? '● Conectado a FastAPI Nodo UNMSM (GET /v1/sync/updates)' 
              : '● Modo Simulación Local (Esperando conexión con FastAPI en localhost:8000)'}
          </div>
        </div>

        <div style={{ display: 'flex', gap: '10px', alignItems: 'center' }}>
          <select 
            value={filterType} 
            onChange={(e) => setFilterType(e.target.value as MessageType | 'ALL')}
            style={{ backgroundColor: '#121212', color: '#fff', border: '1px solid #444', padding: '10px', borderRadius: '4px', fontSize: '12px' }}
          >
            <option value="ALL">Todos los tipos</option>
            <option value="SOS">SOS (P1)</option>
            <option value="INCIDENT">INCIDENT (P2)</option>
            <option value="NOTICE">NOTICE (P3)</option>
            <option value="CHECK_IN">CHECK_IN (P4)</option>
          </select>

          <button onClick={sincronizarConBackend} style={{ backgroundColor: '#2e7d32', color: '#fff', border: 'none', padding: '10px 14px', borderRadius: '4px', cursor: 'pointer', fontWeight: 'bold', fontSize: '12px' }}>
            ↻ Sincronizar Nodo
          </button>

          <button onClick={simularBatchIngesta} style={{ backgroundColor: '#0288d1', color: '#fff', border: 'none', padding: '10px 14px', borderRadius: '4px', cursor: 'pointer', fontWeight: 'bold', fontSize: '12px' }}>
            + Simular Paquete P2P
          </button>
        </div>
      </header>

      <DashboardStats packets={packets} />

      <div style={{ display: 'grid', gridTemplateColumns: '1.3fr 1.7fr', gap: '20px' }}>
        <MapPanel selectedPacket={selectedPacket} />
        <MessagesTable 
          packets={filteredPackets} 
          selectedId={selectedPacket?.message.id}
          onSelect={setSelectedPacket}
          onStatusChange={handleStatusChange}
        />
      </div>
    </div>
  );
}

export default App;