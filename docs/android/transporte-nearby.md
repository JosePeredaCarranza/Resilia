# Módulo de Transporte Cercano (Google Nearby Connections)

**Responsable:** Arnol Condori  
**Paquete:** `com.resilia.app.p2p.transport`  
**Contrato implementado:** `docs/protocols/contrato-integracion-v1.md` (Secciones 2, 5 y 9)

## 1. Propósito
Proveer el transporte físico punto a punto (P2P) entre dispositivos Android sin conexión a Internet mediante la API Google Nearby Connections (`Strategy.P2P_CLUSTER`), cubriendo las etapas `DISCOVER`, `CONNECT`, envío y recepción de tramas JSON en `Payload.BYTES` codificadas en `UTF-8`, y `DISCONNECT`.

## 2. Componentes implementados
- **`NearbyTransportConfig.kt`**: Define el identificador de servicio (`pe.edu.unmsm.resilia.mesh.v1`), la versión del protocolo (`1`), la codificación obligatoria `UTF-8` y los límites de tamaño del contrato (`4 KiB` por mensaje y `32 KiB` por trama de inventario).
- **`NearbyTransportModels.kt`**: Modela los estados del par (`PeerConnectionState`), la estructura de tramas entrantes (`IncomingRawFrame`), los resultados de envío (`TransportSendResult`) y el validador/codificador `FrameCodecValidator`.
- **`NearbyTransportContract.kt`**: Interfaz pública reactiva (`StateFlow` y `SharedFlow`) desacoplada de la base de datos SQLite y de la UI para su consumo por el Motor P2P.
- **`GoogleNearbyTransportManager.kt`**: Implementación del cliente `ConnectionsClient` que gestiona `startAdvertising`, `startDiscovery`, aceptación automática de conexiones y transferencia de `Payload.BYTES`.
- **`NearbyPermissionsHelper.kt`**: Utilidad para verificar los permisos requeridos de Bluetooth, Wi-Fi y ubicación desde Android 8.0 hasta Android 14+.

## 3. Reglas de interoperabilidad cumplidas
1. **Conservación de Unicode y formato UTF-8:** Ninguna trama altera ni normaliza el contenido JSON original.
2. **Validación de límites:** Rechazo previo al envío con `PAYLOAD_TOO_LARGE` o `INVALID_FORMAT` si el paquete incumple el contrato.
3. **Separación transporte vs. persistencia:** La recepción de bytes emite el evento al Motor P2P sin asumir `ACK_PEER` hasta que la capa de persistencia confirme el guardado en SQLite.
