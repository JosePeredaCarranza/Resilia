# Motor Lógico P2P — Intercambio y Retransmisión de Mensajes

**Responsable:** Renzo Ccente  
**Paquete:** `com.resilia.app.core.p2p`  
**Contrato de referencia:** `docs/protocols/contrato-integracion-v1.md`

## 1. Propósito

Implementar la lógica del protocolo P2P de RESILIA para el intercambio y retransmisión de mensajes entre dispositivos, manteniendo el motor desacoplado del transporte físico y de la persistencia.

El motor implementa las reglas de comparación de inventarios, priorización, expiración, control de saltos, validación, deduplicación, confirmaciones `ACK_PEER` y Store-and-Forward.

La comunicación real mediante Google Nearby Connections y la persistencia mediante Room/SQLite se conectan al motor mediante las interfaces `P2pTransport` y `MessageStore`.

## 2. Componentes implementados

- **`PropagationPolicy.kt`** determina si un mensaje puede retransmitirse según su vigencia, estado y límite de saltos.

- **`PropagationDecision.kt`**: Representa el resultado de evaluar la propagación de un mensaje: permitido, expirado o límite de saltos alcanzado.

- **`MessagePrioritizer.kt`**: Ordena los mensajes pendientes de transferencia según la prioridad definida por el protocolo: `P1 → P2 → P3 → P4 → P5`.

- **`InventoryPlanner.kt`**: Compara el inventario local con el inventario recibido de otro dispositivo e identifica mensajes faltantes y posibles conflictos de contenido.

- **`InventoryItem.kt`**: Representa una entrada del inventario mediante el identificador del mensaje, su `content_hash` y prioridad.

- **`PacketValidator.kt`** valida versión, UUID, fechas, payload, saltos y representación de firma antes de almacenar. Ed25519 requiere Base64URL canónico sin relleno y exactamente 64 bytes decodificados.

- **`ContentHasher.kt`**: Genera la representación canónica JCS del mensaje original, excluyendo `signature`, y calcula su huella SHA-256. La canonicalización utiliza RFC 8785 mediante `java-json-canonicalization`.

- **`ReceiveMessageUseCase.kt`** coordina la validación, consulta el verificador de firmas, calcula la huella y espera la aceptación del almacenamiento. Una firma mal representada o criptográficamente inválida devuelve `INVALID_SIGNATURE`. El caso de uso entrega `UNVERIFIED_KEY` al almacén cuando la clave de un mensaje comunitario es desconocida. Los comprobantes requieren un emisor verificado y autorizado.

- **`MessageStore.kt`**: Define el contrato que debe implementar la capa de persistencia para almacenar mensajes, consultar inventarios, recuperar paquetes y gestionar mensajes pendientes de confirmación.

- **`P2pTransport.kt`**: Define el contrato utilizado por el motor para enviar tramas a otros dispositivos sin depender directamente de Google Nearby Connections.

- **`P2pFrame.kt`**: Define las tramas utilizadas por el motor durante el intercambio, incluyendo `HELLO`, `INVENTORY`, `DIFF`, `TRANSFER` y `ACK`.

- **`P2pEngine.kt`** negocia HELLO, administra las sesiones y serializa sus eventos con un mutex de corrutinas.
- **`PeerInventoryExchange.kt`** pagina inventarios, calcula solicitudes DIFF y anuncia comprobantes.
- **`PeerMessageDelivery.kt`** envía por prioridad, confirma recepciones y reintenta los mensajes pendientes.

## 3. Flujo de intercambio implementado

El motor utiliza el siguiente flujo lógico:

```text
HELLO
  ↓
INVENTORY
  ↓
DIFF
  ↓
TRANSFER
  ↓
VALIDACIÓN
  ↓
ALMACENAMIENTO
  ↓
ACK_PEER
```

Durante el intercambio:

1. Los dispositivos verifican la compatibilidad de la versión del protocolo.
2. Se intercambian inventarios de mensajes.
3. Se identifican los mensajes faltantes o que requieren verificación.
4. Los mensajes solicitados se ordenan según prioridad.
5. `PropagationPolicy` determina si pueden retransmitirse.
6. `TRANSFER` lleva el `hop_count` que el emisor tiene almacenado.
7. El receptor valida que quede un salto disponible y suma uno al persistir. En A → B → C se almacenan `0 → 1 → 2`.
8. Solo después de confirmar el almacenamiento se genera `ACK_PEER`.
9. Si el ACK no llega, el mensaje permanece pendiente para un reintento posterior.

## 4. Reglas de interoperabilidad cumplidas

1. **Priorización:** Los mensajes solicitados se procesan siguiendo el orden `P1 → P2 → P3 → P4 → P5`.

2. **Expiración:** Un mensaje expirado no puede continuar propagándose.

3. **Control de saltos:** La retransmisión respeta `hopCount` y `maxHops`. Un mensaje que alcanza el máximo puede conservarse localmente, pero no retransmitirse a otro teléfono.

4. Cada transferencia conserva el UUID y el contenido de `ResiliaMessage`. El receptor actualiza los metadatos de tránsito y conserva la ruta con menos saltos. Una copia en el límite de saltos sigue disponible para la entrega HTTP.

5. **Deduplicación:** Un mensaje con el mismo UUID y el mismo contenido se considera `ALREADY_PRESENT` y no genera una segunda copia.

6. **Conflicto de identidad:** El mismo UUID asociado a contenido diferente se considera `ID_CONFLICT`.

7. **Canonicalización:** `content_hash` se calcula mediante SHA-256 sobre la representación canónica JCS del mensaje original sin `signature`. `transit.hopCount` no forma parte de la huella.

8. **Confirmación de almacenamiento:** `ACK_PEER` únicamente confirma que otro dispositivo almacenó el mensaje. Un fallo de almacenamiento nunca genera un ACK exitoso.

9. **Store-and-Forward:** Si el emisor no recibe `ACK_PEER`, conserva el mensaje pendiente y puede retransmitirlo en un encuentro posterior.

10. **Inventarios paginados:** El motor limita las páginas de inventario a 50 entradas durante el intercambio.

## 5. Integración con persistencia — `MessageStore`

El motor no depende directamente de Room o SQLite.

La persistencia debe implementar:

```kotlin
MessageStore
```

La implementación debe permitir:

- Aceptar mensajes recibidos de forma atómica.
- Detectar mensajes duplicados.
- Detectar conflictos de UUID.
- Obtener el inventario local.
- Recuperar mensajes mediante sus identificadores.
- Registrar mensajes pendientes de `ACK_PEER`.
- Consultar mensajes pendientes para un dispositivo.
- Registrar confirmaciones recibidas.

Los métodos son suspendidos. `acceptIncoming` recibe el contador del emisor, añade un salto en persistencia y devuelve éxito después del commit. Recibe también el resultado de autenticidad del mensaje. El inventario para comparar identidades incluye los mensajes almacenados que ya alcanzaron el límite de saltos. El motor aplica la política de propagación al anunciarlos o enviarlos.

Los intentos y confirmaciones se identifican por UUID y por el `sender_id` negociado en HELLO para permitir reintentos cuando cambia el endpoint de Nearby. La autenticación del par pertenece a la capa de conexión. El adaptador persistente registra el pendiente antes del envío y, al confirmar, registra el acuse y elimina el pendiente de forma atómica e idempotente.

Para las pruebas unitarias se utiliza:

```text
InMemoryMessageStore
```

Este almacenamiento es únicamente una simulación en memoria y no proporciona persistencia real entre reinicios de la aplicación.

## 6. Integración con transporte — `P2pTransport`

El motor tampoco depende directamente de Google Nearby Connections.

El transporte debe implementar:

```kotlin
P2pTransport
```

El motor solicita el envío mediante:

```kotlin
transport.send(
    peerId = peerId,
    payload = bytes
)
```

Cuando el transporte recibe una trama desde otro dispositivo debe entregarla al motor mediante:

```kotlin
p2pEngine.onBytes(
    peerId = peerId,
    bytes = bytes
)
```

Cuando se establece una conexión:

```kotlin
p2pEngine.onConnected(peerId)
```

Por lo tanto, la integración esperada es:

```text
Google Nearby Connections
          ↓
     P2pTransport
          ↓
       P2pEngine
          ↓
      MessageStore
          ↓
       Room/SQLite
```

`send` espera el resultado local de Nearby. El adaptador entrega los eventos de conexión y recepción al motor por separado. El receptor envía `ACK_PEER` de éxito después de confirmar el almacenamiento.

## 7. Pruebas

Las pruebas unitarias del motor se encuentran en:

```text
android/app/src/test/java/com/resilia/app/core/p2p/
```

Se incluyen pruebas para:

- Comparación de inventarios.
- Priorización P1–P5.
- Expiración de mensajes.
- Límite de saltos.
- Validación de paquetes.
- Canonicalización y cálculo de `content_hash`.
- Deduplicación.
- Conflictos de UUID.
- Fallos de almacenamiento.
- Confirmaciones `ACK_PEER`.
- Pérdida de ACK y reintento.
- Propagación A → B → C.
- Conservación del UUID y contenido durante la retransmisión.

### Ejecución

Desde la carpeta:

```text
android/
```

En Windows:

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests "com.resilia.app.core.p2p.*"
```

La ejecución correcta de las pruebas debe finalizar con:

```text
BUILD SUCCESSFUL
```

`P2pRoomHopTest` comprueba que las tramas que produce el motor son compatibles con el repositorio Room existente. Cubre los contadores `0/1/2`, el máximo `1`, la ruta más corta y la consulta para envío al nodo cuando se alcanza el límite. Se ejecuta con un dispositivo conectado desde `android/`.

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.resilia.app.core.p2p.domain.P2pRoomHopTest
```

Android y el nodo leen los mismos [vectores de firma y JCS](../protocols/test-vectors/p2p-interop-v1.json). Desde `nodo-unmsm/` se ejecutan con `python -m pytest tests/test_p2p_interop.py`.

## 8. Simulación utilizada en las pruebas

Para probar el motor sin depender todavía de las implementaciones reales se utilizan:

- **`InMemoryMessageStore`**: Simula el almacenamiento.
- **`FakeP2pTransport`**: Simula la comunicación entre dispositivos.

Esto permite probar escenarios como:

```text
Teléfono A             Teléfono B             Teléfono C

hopCount = 0
     │
     └── TRANSFER ────────►
                            hopCount = 1
                                  │
                                  └── TRANSFER ────────►
                                                        hopCount = 2
```

También permite simular la pérdida de un `ACK_PEER` y comprobar que el mensaje permanezca pendiente y pueda retransmitirse sin generar duplicados.

### Verificación con tres teléfonos

Con los adaptadores de producción conectados, usar tres instalaciones A, B y C con Internet desactivado y limitar los enlaces a A–B y B–C. Enviar un mensaje desde A y registrar UUID, contenido, contador y acuse en cada transferencia. Repetir suprimiendo el primer `ACK_PEER` en el entorno de prueba tras el guardado de B. Reconectar A y B y verificar `ALREADY_PRESENT`, un solo mensaje persistido y el cierre del pendiente. Repetir con `max_hops = 1` y verificar que B conserve el paquete para HTTP.

## 9. Alcance actual

Este entregable implementa y prueba el **motor lógico P2P**.

Actualmente continúan simulados o pendientes de integración:

- Transporte real mediante Google Nearby Connections.
- Persistencia real mediante Room/SQLite.
- Persistencia de mensajes pendientes después de reiniciar la aplicación.
- Comunicación con el nodo universitario.
- Comunicación con el servidor central.
- `ACK_NODE`.
- `ACK_CENTRAL`.
- Generación y verificación criptográfica completa de firmas.
- Distribución y gestión de claves.

Estas funcionalidades no forman parte de la simulación actual del motor y deben integrarse posteriormente mediante los contratos correspondientes.

## 10. Resultado del primer entregable

El primer entregable permite demostrar la lógica de intercambio y retransmisión de mensajes de RESILIA de forma independiente del transporte y almacenamiento reales.

Las pruebas verifican el flujo de propagación entre dispositivos, deduplicación, prioridades, expiración, control de saltos, confirmaciones y reintentos.

La siguiente etapa consiste en integrar el motor con las implementaciones reales de `P2pTransport` y `MessageStore`.
