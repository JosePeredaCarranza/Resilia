# Motor Lógico P2P — Intercambio y Retransmisión de Mensajes

**Responsable:** Renzo Ccente  
**Paquete:** `com.resilia.app.core.p2p`  
**Contrato de referencia:** `docs/protocols/contrato-integracion-v1.md`

## 1. Propósito

Implementar la lógica del protocolo P2P de RESILIA para el intercambio y retransmisión de mensajes entre dispositivos, manteniendo el motor desacoplado del transporte físico y de la persistencia.

El motor implementa las reglas de comparación de inventarios, priorización, expiración, control de saltos, validación, deduplicación, confirmaciones `ACK_PEER` y Store-and-Forward.

La comunicación real mediante Google Nearby Connections y la persistencia mediante Room/SQLite se conectan al motor mediante las interfaces `P2pTransport` y `MessageStore`.

## 2. Componentes implementados

- **`PropagationPolicy.kt`**: Determina si un mensaje puede retransmitirse según su fecha de expiración, `hopCount` y `maxHops`. También prepara una copia para retransmisión incrementando el número de saltos sin modificar el mensaje almacenado en el emisor.

- **`PropagationDecision.kt`**: Representa el resultado de evaluar la propagación de un mensaje: permitido, expirado o límite de saltos alcanzado.

- **`MessagePrioritizer.kt`**: Ordena los mensajes pendientes de transferencia según la prioridad definida por el protocolo: `P1 → P2 → P3 → P4 → P5`.

- **`InventoryPlanner.kt`**: Compara el inventario local con el inventario recibido de otro dispositivo e identifica mensajes faltantes y posibles conflictos de contenido.

- **`InventoryItem.kt`**: Representa una entrada del inventario mediante el identificador del mensaje, su `content_hash` y prioridad.

- **`PacketValidator.kt`**: Valida los paquetes antes de su almacenamiento, comprobando versión del protocolo, UUID, fechas, expiración y rangos válidos de saltos.

- **`ContentHasher.kt`**: Genera la representación canónica JCS del mensaje original, excluyendo `signature`, y calcula su huella SHA-256. La canonicalización utiliza RFC 8785 mediante `java-json-canonicalization`.

- **`ReceiveMessageUseCase.kt`**: Coordina la recepción de mensajes mediante el flujo de validación, cálculo de huella y aceptación atómica en el almacenamiento.

- **`MessageStore.kt`**: Define el contrato que debe implementar la capa de persistencia para almacenar mensajes, consultar inventarios, recuperar paquetes y gestionar mensajes pendientes de confirmación.

- **`P2pTransport.kt`**: Define el contrato utilizado por el motor para enviar tramas a otros dispositivos sin depender directamente de Google Nearby Connections.

- **`P2pFrame.kt`**: Define las tramas utilizadas por el motor durante el intercambio, incluyendo `HELLO`, `INVENTORY`, `DIFF`, `TRANSFER` y `ACK`.

- **`P2pEngine.kt`**: Coordina el intercambio entre dispositivos y conecta las reglas de inventario, propagación, prioridad, recepción, confirmación y reintento.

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
6. Se incrementa el `hopCount` únicamente en la copia enviada.
7. El receptor valida y almacena el mensaje.
8. Solo después de confirmar el almacenamiento se genera `ACK_PEER`.
9. Si el ACK no llega, el mensaje permanece pendiente para un reintento posterior.

## 4. Reglas de interoperabilidad cumplidas

1. **Priorización:** Los mensajes solicitados se procesan siguiendo el orden `P1 → P2 → P3 → P4 → P5`.

2. **Expiración:** Un mensaje expirado no puede continuar propagándose.

3. **Control de saltos:** La retransmisión respeta `hopCount` y `maxHops`. Un mensaje que alcanza el máximo puede conservarse localmente, pero no retransmitirse a otro teléfono.

4. **Inmutabilidad del mensaje:** La retransmisión no modifica el contenido original de `ResiliaMessage`. El incremento de `hopCount` se realiza sobre la metadata de tránsito de la copia enviada.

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

La implementación definitiva con Room/SQLite debe respetar este contrato.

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
    frame = frame
)
```

Cuando el transporte recibe una trama desde otro dispositivo debe entregarla al motor mediante:

```kotlin
p2pEngine.onFrame(
    peerId = peerId,
    frame = frame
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

La finalización del envío en Nearby Connections no equivale a un `ACK_PEER`. La confirmación únicamente ocurre después de que el dispositivo receptor haya aceptado el mensaje en su almacenamiento.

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
.\gradlew.bat test
```

La ejecución correcta de las pruebas debe finalizar con:

```text
BUILD SUCCESSFUL
```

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