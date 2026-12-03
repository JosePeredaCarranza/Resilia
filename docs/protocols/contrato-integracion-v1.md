# RESILIA — Contrato de integración v1

**Archivo de destino:** `docs/protocolos/contrato-integracion-v1.md`  
**Estado:** Propuesta para revisión conjunta — no aprobado  
**Versión del protocolo:** `1`  
**Esquema de validación:** `docs/protocolos/resilia-packet-v1.schema.json`  
**Ámbito:** Android ↔ Android; Android ↔ Nodo RESILIA UNMSM; Android/Nodo RESILIA ↔ servidor externo.

## 1. Propósito

Este documento define **cómo se representan, intercambian, validan y confirman los mensajes** entre los componentes de RESILIA. Todos los módulos implementarán el mismo contrato, independientemente de que Android utilice Kotlin y los servicios backend utilicen Python.

El contrato separa tres conceptos:

- **Mensaje original:** información generada por un emisor; permanece inmutable en toda la red.
- **Metadatos de transporte:** datos del recorrido, como los saltos P2P; pueden cambiar entre copias.
- **Estado local y comprobantes:** información que registra cada dispositivo o servidor; no altera el mensaje original.

Las API administrativas, las pantallas, el cálculo de confianza comunitaria y la estructura interna de las bases de datos se documentarán por separado.

## 2. Convenciones generales

| Aspecto | Regla de interoperabilidad |
|---|---|
| Formato | JSON codificado en UTF-8. |
| Versión | `protocol_version: 1` en mensajes, tramas y solicitudes. |
| Identificadores | UUID v4 en minúsculas, representados como cadenas de 36 caracteres. |
| Fechas | ISO 8601 en UTC, por ejemplo `2026-10-25T15:30:00Z`. |
| Prioridades | `P1`, `P2`, `P3`, `P4`, `P5` (P1 es la más urgente). |
| Tamaño inicial | Máximo **4 KiB** por mensaje JSON de aplicación, sin archivos adjuntos. Configurable y sujeto a pruebas. |
| Operaciones repetidas | Deben ser idempotentes: recibir nuevamente el mismo UUID y contenido no crea un segundo mensaje lógico. |
| Codificación de contenido | El texto debe conservar Unicode; ningún intermediario cambia el texto ni normaliza el `payload`. |
| Versiones incompatibles | Rechazar con `UNSUPPORTED_VERSION`; nunca interpretar campos de una versión desconocida como si fueran de la versión 1. |

La estructura de paquetes se valida con el esquema JSON adjunto. La lista de campos requerida se valida estrictamente. Los campos adicionales dentro de `payload` podrán evolucionar mediante esquemas versionados por tipo, sin reinterpretar los campos existentes.

## 3. Estructura única de un mensaje

```json
{
  "message": {
    "protocol_version": 1,
    "id": "550e8400-e29b-41d4-a716-446655440000",
    "origin_id": "android-a-8f42",
    "type": "SOS",
    "priority": "P1",
    "created_at": "2026-10-25T15:30:00Z",
    "expires_at": "2026-10-26T15:30:00Z",
    "max_hops": 8,
    "payload": {
      "description": "Persona necesita asistencia",
      "building": "Facultad X",
      "floor": 3,
      "location": null
    },
    "signature": null
  },
  "transit": {
    "hop_count": 0
  }
}
```

`signature: null` indica que el ejemplo no está autenticado. No puede presentarse como aviso institucional verificado. El diseño de claves y firmas se define en la sección 10.

### 3.1. Campos de `message` (inmutables)

| Campo | Tipo | Regla |
|---|---|---|
| `protocol_version` | Entero | Obligatorio, valor `1`. |
| `id` | UUID | Obligatorio, no cambia al reenviar. |
| `origin_id` | Cadena | Identidad seudónima y estable del emisor, no del último retransmisor. |
| `type` | Enumeración | Obligatorio; ver sección 4. |
| `priority` | `P1`–`P5` | Obligatorio; sujeto a reglas de autorización para prioridades institucionales. |
| `created_at` | Fecha UTC | Momento declarado por el emisor. |
| `expires_at` | Fecha UTC | Debe ser posterior a `created_at`; la vigencia depende de la política por tipo. |
| `max_hops` | Entero positivo | Límite de transferencias entre **teléfonos**. |
| `payload` | Objeto JSON | Datos según `type`; no puede ser `null`. |
| `signature` | Objeto o `null` | Firma del contenido inmutable cuando existe credencial válida. |

### 3.2. Campos de `transit` (variables)

| Campo | Tipo | Regla |
|---|---|---|
| `hop_count` | Entero ≥ 0 | Origen: `0`; cada nuevo receptor Android agrega un salto. |

`status`, `received_at`, `received_from`, intentos de envío y comprobantes **no** se agregan al objeto `message`: cada destinatario los guarda localmente. Tampoco se utiliza un único booleano `delivered`.

### 3.3. Huella de integridad

Se define:

`content_hash = SHA-256(JCS(contenido de message sin signature))`

- JCS significa **JSON Canonicalization Scheme, RFC 8785**.
- La huella se expresa en hexadecimal minúscula de 64 caracteres.
- Se calcula y verifica al recibir; se conserva con el registro local.
- **No** incluye `transit.hop_count` ni el estado del dispositivo.
- La comparación de contenido usa el conjunto inmutable completo, no el orden textual de las claves JSON.

El contenido firmado será exactamente el mismo JSON canónico usado para `content_hash`; la firma no se incluye a sí misma.

## 4. Tipos de información

| `type` | Propósito | Prioridad normal |
|---|---|---|
| `SOS` | Solicitud inmediata de ayuda. | `P1` |
| `INCIDENT` | Riesgo, bloqueo o situación reportada. | `P2` |
| `NOTICE` | Aviso informativo o institucional. | `P3` |
| `REPORT_CONFIRMATION` | Confirmación o cuestionamiento de un reporte. | `P3` |
| `DELIVERY_RECEIPT` | Comprobante de recepción institucional o externa que puede propagarse entre móviles. | `P3` |
| `CHECK_IN` | Estado personal reportado voluntariamente. | `P4` |

Las imágenes y los archivos adjuntos se implementarán con un contrato independiente; no deben incrustarse como base64 dentro de un mensaje SOS.

**Payloads iniciales:**

- `SOS`: `description` (cadena obligatoria), `building` (cadena o `null`), `floor` (entero o `null`), `location` (objeto o `null`). La ubicación no es obligatoria.
- `INCIDENT`: `description` (cadena obligatoria), `building`, `floor` y `location` opcionales.
- `REPORT_CONFIRMATION`: `report_id` (UUID de otro mensaje), `assessment` (`CONFIRM` o `DISPUTE`), `comment` (cadena opcional).
- `NOTICE`: `title` y `description` (cadenas obligatorias), `related_message_id` (UUID o `null`); la condición de **institucional** se acredita con una firma autorizada, no con un texto declarado por el remitente.
- `DELIVERY_RECEIPT`: `message_id`, `receiver_id`, `scope`, `accepted_at` y `receipt_id`; requiere autenticación del nodo/servidor emisor.
- `CHECK_IN`: `condition` (cadena), `building` y `location` opcionales.

Los cambios o correcciones de un reporte se registrarán como mensajes nuevos relacionados con el original; nunca se modificará su `payload` firmado en tránsito.

## 5. Protocolo entre teléfonos (Nearby Connections)

Nearby Connections transporta **tramas JSON UTF-8** como `Payload.BYTES`. Cada conexión intercambia información en ambas direcciones mediante las siguientes etapas:

`DISCOVER → CONNECT → HELLO → INVENTORY → DIFF → TRANSFER → ACK → UPDATE → DISCONNECT`

`DISCOVER` y `CONNECT` son actividades del enlace Nearby; las demás son tramas del protocolo RESILIA.

### 5.1. Estructura de trama

```json
{
  "protocol_version": 1,
  "frame_type": "HELLO",
  "session_id": "041d63f9-92e8-4230-9dd4-4497cd0e255e",
  "sender_id": "android-a-8f42",
  "body": {
    "supported_versions": [1]
  }
}
```

### 5.2. Tramas permitidas

| `frame_type` | Contenido de `body` | Función |
|---|---|---|
| `HELLO` | `supported_versions` | Comprobar compatibilidad. |
| `INVENTORY` | `items` [{`id`, `content_hash`, `priority`}], `has_more` y `cursor` opcional | Anunciar los mensajes disponibles; paginar. |
| `DIFF` | `requested_ids` [UUID] | Pedir mensajes faltantes. |
| `TRANSFER` | `packet` (objeto de la sección 3) | Enviar un mensaje completo. |
| `ACK` | `message_id`, `result`, `scope: "ACK_PEER"`, `reason` opcional | Confirmar la persistencia del mensaje en el receptor. |
| `UPDATE` | `known_receipts` [UUID] | Intercambiar referencias a comprobantes recibidos; sus datos se propagan como mensajes `DELIVERY_RECEIPT`. |

**Límites iniciales:** máximo 50 identificadores por página de inventario y un mensaje por trama `TRANSFER`. No enviar inventarios ilimitados en un solo paquete.

**Reglas de conexión:**

1. La aplicación acepta el enlace Nearby y valida que ambos extremos utilicen una versión compatible.
2. Se intercambia `INVENTORY` en ambos sentidos; cada parte solicita por `DIFF` los UUID que no posee o cuyo contenido requiere verificar.
3. Los mensajes solicitados se transmiten en orden de prioridad `P1 → P5`.
4. La recepción de bytes **no** equivale a confirmación de almacenamiento: el receptor valida y persiste antes de responder `ACK_PEER`.
5. Si se pierde la conexión antes del ACK, el emisor conserva su copia y reintenta en un encuentro posterior.
6. Los datos ya almacenados nunca se sobrescriben por una copia repetida con distinto contenido.

## 6. Deduplicación y Store-and-Forward

### 6.1. Regla de deduplicación

Al recibir un paquete:

1. Validar estructura, versión, tamaño, integridad y reglas de vigencia y saltos.
2. Calcular `content_hash` del objeto inmutable.
3. Buscar el UUID en la base de datos, dentro de una transacción.
4. Si no existe, insertar mensaje y evento de recepción: `ACCEPTED`.
5. Si existe con la misma huella **y el mismo contenido canónico**, no insertar otro registro: `ALREADY_PRESENT`.
6. Si existe con UUID igual y contenido distinto, no reemplazarlo: `ID_CONFLICT`.
7. Enviar ACK de aplicación únicamente cuando el resultado `ACCEPTED` o `ALREADY_PRESENT` esté confirmado en almacenamiento.

Debe existir **restricción única de UUID en la base de datos** para evitar duplicados bajo recepción concurrente. Los eventos de recepción pueden repetirse; el registro lógico del mensaje no.

### 6.2. Reenvío

- Un mensaje originado en A tiene `hop_count = 0`.
- Cuando B recibe el mensaje de A, lo conserva con `hop_count = 1`.
- Cuando C lo recibe desde B, registra `hop_count = 2`.
- Solo se reenvía a otro móvil si no expiró y `hop_count < max_hops`.
- Si ya alcanzó `max_hops`, aún puede **entregarse al Nodo RESILIA o al servidor externo**: esos enlaces no cuentan como saltos entre teléfonos.
- Ante rutas repetidas, el receptor podrá conservar el menor `hop_count` observado, registrando los eventos de recepción por separado.
- Los mensajes no se borran por recibir `ACK_PEER`. El borrado o retención dependerá de una política de almacenamiento documentada.

## 7. Confirmaciones y estados

| Comprobante | Quién lo genera | Qué significa |
|---|---|---|
| `ACK_PEER` | Android receptor | Mensaje almacenado en otro teléfono. |
| `ACK_NODE` | Nodo RESILIA UNMSM | Mensaje almacenado en el servicio universitario. |
| `ACK_CENTRAL` | Servidor externo | Mensaje almacenado en el backend externo. |

`ACK_NODE` y `ACK_CENTRAL` son **independientes**: recibir uno no implica recibir el otro. Ninguno significa que la emergencia haya sido atendida.

Un mensaje podrá tener los siguientes estados locales de transporte: `PENDING`, `RECEIVED`, `EXPIRED` y `REJECTED`. Los estados de atención (`NEW`, `IN_REVIEW`, `ASSIGNED`, `RESOLVED`) pertenecen al módulo de coordinación y se guardan por separado.

Los comprobantes emitidos por la UNMSM o por el servidor externo podrán difundirse por P2P como `DELIVERY_RECEIPT`, siempre que su autenticidad pueda verificarse.

## 8. Contrato HTTP compartido con los backends

Los servicios universitario y externo utilizarán **la misma interfaz de ingesta y la misma estructura de respuesta**. El dominio, la dirección y la identidad del receptor distinguirán cada destino.

**Transporte:** `HTTPS` con `Content-Type: application/json`. La red local de la universidad puede funcionar sin Internet; la configuración de certificados y el descubrimiento local se documentarán en su módulo de infraestructura.

### 8.1. `POST /v1/messages/batch`

Envía hasta **50 mensajes por lote**, con tamaño total máximo inicial de **256 KiB**.

```json
{
  "protocol_version": 1,
  "batch_id": "9621a331-5bda-49f3-861b-8248441848e0",
  "sender_id": "android-c-2f9d",
  "messages": [
    {
      "message": {
        "protocol_version": 1,
        "id": "550e8400-e29b-41d4-a716-446655440000",
        "origin_id": "android-a-8f42",
        "type": "SOS",
        "priority": "P1",
        "created_at": "2026-10-25T15:30:00Z",
        "expires_at": "2026-10-26T15:30:00Z",
        "max_hops": 8,
        "payload": {
          "description": "Persona necesita asistencia",
          "building": "Facultad X",
          "floor": 3,
          "location": null
        },
        "signature": null
      },
      "transit": { "hop_count": 2 }
    }
  ]
}
```

### 8.2. Respuesta por mensaje

El nodo universitario utilizará `ACK_NODE`; el servidor externo utilizará `ACK_CENTRAL`. El backend registrará además un estado de autenticidad (`VERIFIED`, `UNVERIFIED` o `UNVERIFIED_KEY`) separado del resultado de entrega.

```json
{
  "protocol_version": 1,
  "batch_id": "9621a331-5bda-49f3-861b-8248441848e0",
  "receiver_id": "resilia-unmsm-01",
  "results": [
    {
      "message_id": "550e8400-e29b-41d4-a716-446655440000",
      "result": "ACCEPTED",
      "ack_scope": "ACK_NODE",
      "receipt_id": "bf6fe88d-9b3c-4ac3-9d59-5d3bb5a486c1",
      "accepted_at": "2026-10-25T15:35:00Z"
    }
  ]
}
```

- `ACCEPTED`: almacenado durablemente.
- `ALREADY_PRESENT`: ya existe el mismo UUID y contenido; no se crea otro reporte.
- `REJECTED`: no se almacenó como mensaje aceptado; incluir `reason`.
- Un `HTTP 200` significa que se procesó el lote; **solo los resultados individuales** determinan qué mensajes fueron aceptados.
- Si falla la respuesta, el emisor repite el lote usando los mismos UUID: el receptor debe responder idempotentemente.

### 8.3. Códigos de rechazo por elemento

`INVALID_FORMAT`, `UNSUPPORTED_VERSION`, `INVALID_SIGNATURE`, `EXPIRED`, `HOP_LIMIT`, `ID_CONFLICT`, `PAYLOAD_TOO_LARGE`, `UNAUTHORIZED`.

Una clave desconocida se marca `UNVERIFIED_KEY` en el registro de seguridad; no equivale a `INVALID_SIGNATURE`. Para contenido comunitario puede admitirse como no verificado sujeto a controles, pero no habilita funciones institucionales.

### 8.4. Descarga de actualizaciones

`GET /v1/sync/updates?cursor=<cursor>&limit=50` devuelve un objeto versionado con `items`, `next_cursor` y `has_more`. Requiere el token de una cuenta interna activa.

```json
{
  "protocol_version": 1,
  "items": [],
  "next_cursor": "cursor-opaco-001",
  "has_more": false
}
```

Cada elemento no vacío de `items` tendrá el formato de paquete de la sección 3. El cursor es **opaco**: el cliente no debe modificarlo ni inferir números de secuencia.

- El receptor debe guardar primero los elementos y después avanzar su cursor.
- Los elementos descargados se entregarán al motor P2P si corresponde propagarlos.
- Cada destino tendrá su propio cursor y estados de entrega; no se reutilizará el mismo estado para UNMSM y servidor externo.
- Una página vacía puede tener `has_more: true` si omite mensajes vencidos; el cliente continúa con su cursor.

La primera implementación del nodo publica paquetes `NOTICE` conservando mensaje y saltos. Un aviso sin firma autorizada conserva el estado **no verificado**. La emisión y publicación de `DELIVERY_RECEIPT` firmados depende de R2 y no se simula con respuestas HTTP. El [contrato móvil implementado](../backend/api-nodo.md#sincronización-móvil) documenta paginación, privacidad y la consulta autenticada de acuses propios mediante `POST /v1/mobile/message-status`. Estos estados HTTP no se retransmiten como comprobantes firmados.

El esquema detallado de los avisos institucionales, los filtros y la paginación administrativa se documentará en la API del centro de comando.

## 9. Contratos internos entre módulos Android

| Módulo | Recibe | Entrega |
|---|---|---|
| **UI / ViewModel** | Eventos de usuario y estados observables | Solicitud de creación de mensaje y consulta de historial. |
| **Repositorio Room** | `message`, metadatos y resultado de validación | Persistencia transaccional, consulta por UUID, inventarios y mensajes pendientes. |
| **Nearby Transport** | Tramas JSON serializadas | Conexión y bytes recibidos/enviados; no determina por sí mismo si se guardó un mensaje. |
| **Motor P2P (Renzo)** | Inventarios, mensajes y ACK recibidos | Decisión de DIFF, priorización, deduplicación lógica y reenvío. |
| **Cliente HTTP** | Mensajes pendientes y destino | Resultados por mensaje `ACK_NODE` / `ACK_CENTRAL`; actualizaciones de servidor. |

Todas las implementaciones de estos módulos utilizarán las enumeraciones y los campos de este documento. El modelo Room puede usar columnas propias, pero **no alterar el contrato JSON intercambiado**.

## 10. Seguridad y autenticidad

- Se propone firmar el JSON canónico del contenido inmutable con **Ed25519**. El objeto `signature` tendría `algorithm: "Ed25519"`, `key_id` y `value` en Base64URL.
- Una firma válida identifica una clave, **no confirma que el incidente sea verdadero**.
- Un mensaje sin firma o cuya clave todavía no pueda resolverse se registra como **no verificado**, bajo cuotas y controles de abuso. Una firma verificablemente inválida se rechaza.
- Los avisos institucionales y los comprobantes de entrega deberán contar con firma verificable de un emisor autorizado; de lo contrario, no se presentarán como institucionales.
- En conexiones Nearby deberá emplearse verificación/autenticación del par. En API REST se utilizará HTTPS y autorización por rol o tipo de cliente.
- La provisión de claves, su revocación, la verificación offline y el modo de conexión segura sin interacción del usuario requieren un diseño de seguridad aprobado antes de operar en producción.

## 11. Pruebas obligatorias de interoperabilidad

| Caso | Resultado esperado |
|---|---|
| A envía SOS a B | B conserva UUID y contenido original. |
| B reenvía a C | C recibe el mismo UUID con `hop_count = 2`. |
| Se reenvía dos veces el mismo SOS | Un solo registro lógico; la segunda respuesta es `ALREADY_PRESENT`. |
| Mismo UUID y contenido distinto | Se rechaza como `ID_CONFLICT`; no se sobreescribe. |
| Nearby indica transferencia completa pero falla SQLite | No se emite `ACK_PEER` exitoso. |
| El receptor se reinicia después del ACK | El mensaje confirmado sigue almacenado. |
| Se pierde la respuesta HTTP después de guardar | El reintento no duplica; responde `ALREADY_PRESENT`. |
| Llega a la UNMSM, pero no al exterior | Existe `ACK_NODE`, no `ACK_CENTRAL`. |
| Llega al exterior antes que a la UNMSM | Existe `ACK_CENTRAL`, no se inventa `ACK_NODE`. |
| `hop_count = max_hops` | No se reenvía a otro Android; puede entregarse a API de destino. |
| La versión es desconocida | Se rechaza con `UNSUPPORTED_VERSION`. |
| Un usuario firma un aviso que pretende ser institucional | No obtiene condición institucional sin clave autorizada. |

## 12. Acuerdo y control de cambios

**Responsables de aprobación del contrato inicial:** José, Renzo, Arnol y Robert Erick. El resto del equipo implementará los tipos y endpoints que le correspondan respetando este mismo contrato.

Antes de desarrollar funcionalidades dependientes del contrato, se deben aprobar:

1. Campos y enumeraciones definitivas de la versión `1`.
2. Esquemas del `payload` por tipo y políticas numéricas de expiración.
3. Estrategia de autenticación de pares, firma de mensajes y provisión offline de claves.
4. Autenticación del cliente HTTP y distribución de certificados para el Nodo RESILIA local.
5. Política de retención, tamaños de lotes y tratamiento de relojes incorrectos.

Una modificación incompatible obliga a incrementar `protocol_version`. Las modificaciones aprobadas se introducirán en `docs/protocolos/` mediante Pull Request y deberán acompañarse de pruebas de interoperabilidad Android ↔ Python.

## Referencias técnicas

- [Google Nearby Connections — gestionar conexiones](https://developers.google.com/nearby/connections/android/manage-connections)
- [Google Play Services `ConnectionsClient.sendPayload`](https://developers.google.com/android/reference/com/google/android/gms/nearby/connection/ConnectionsClient)
- [RFC 8785 — JSON Canonicalization Scheme](https://www.rfc-editor.org/rfc/rfc8785.html)
