# Módulo de Transporte Cercano (Google Nearby Connections)

**Responsable:** Arnol Condori  
**Paquete:** com.resilia.app.p2p.transport  
**Contrato implementado:** docs/protocols/contrato-integracion-v1.md (Secciones 2, 5 y 9)  
**Estado:** Implementado y corregido (ARN-01, ARN-02, ARN-03)

## 1. Propósito
Proveer el transporte físico punto a punto (P2P) entre dispositivos Android sin conexión a Internet mediante la API Google Nearby Connections (Strategy.P2P_CLUSTER), cubriendo las etapas DISCOVER, CONNECT, envío y recepción de tramas JSON en Payload.BYTES codificadas en UTF-8, y DISCONNECT.

## 2. Componentes implementados
- **NearbyTransportConfig.kt**: Define el identificador de servicio (pe.edu.unmsm.resilia.mesh.v1), la versión del protocolo (1), la codificación obligatoria UTF-8 y los límites de tamaño del contrato (4 KiB por mensaje y 32 KiB por trama de inventario).
- **NearbyTransportModels.kt**: Modela los estados del par (PeerConnectionState), la estructura de tramas entrantes (IncomingRawFrame), los resultados de envío (TransportSendResult) y el validador/codificador FrameCodecValidator con validación estricta UTF-8 (CodingErrorAction.REPORT) y verificación sintáctica de objetos JSON.
- **NearbyTransportContract.kt**: Interfaz pública reactiva (StateFlow y SharedFlow) desacoplada de SQLite y de la UI para su consumo por el Motor P2P, incluyendo exposición de errores de arranque (lastStartupError) y el delegado de operaciones NearbyOperationsDelegate.
- **GoogleNearbyTransportManager.kt**: Implementación del cliente ConnectionsClient que verifica permisos previos, gestiona startAdvertising y startDiscovery, confirma isMeshActive = true únicamente cuando ambos canales inician con éxito y detiene inicios parciales ante fallos permitiendo reintentos controlados.
- **NearbyPermissionsHelper.kt**: Utilidad para verificar los permisos requeridos de Bluetooth, Wi-Fi y ubicación desde Android 8.0 hasta Android 14+, alineada con los límites maxSdkVersion del AndroidManifest.xml (ACCESS_FINE_LOCATION exclusivo en API 29–30).

## 3. Reglas de interoperabilidad y correcciones aplicadas
1. **Codificación y decodificación UTF-8 estricta (ARN-01):** Uso de CharsetDecoder y CharsetEncoder con CodingErrorAction.REPORT para rechazar cualquier secuencia de bytes UTF-8 malformada sin reemplazar caracteres, preservando intactos textos con tildes, eñes y emojis.
2. **Validación sintáctica JSON y límites del contrato (ARN-02):** FrameCodecValidator comprueba que la trama sea un JsonObject sintácticamente válido antes de enviarse o entregarse al codec del Motor P2P, respetando los topes de 4 KiB y 32 KiB.
3. **Activación confirmada de la malla y permisos por SDK (ARN-03):** isMeshActive solo pasa a 	rue tras el éxito asíncrono tanto de startAdvertising como de startDiscovery. Si faltan permisos o falla algún canal, la malla permanece inactiva, se detiene el canal parcial y se expone el motivo en lastStartupError.
4. **Separación transporte vs. persistencia:** La recepción de bytes emite el evento al Motor P2P sin asumir ACK_PEER hasta que la capa de persistencia confirme el guardado en SQLite.