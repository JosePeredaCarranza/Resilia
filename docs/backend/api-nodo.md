# API del Nodo RESILIA

Para ejecutar el servicio y crear cuentas, consulta [el README del Nodo](../../nodo-unmsm/README.md). La instalación local también expone los modelos de la API en `/docs` y `/openapi.json`. El formato P2P y el sobre HTTP se definen en el [contrato v1](../protocols/contrato-integracion-v1.md).

## Autenticación e ingreso

| Ruta | Comportamiento |
|---|---|
| `POST /v1/auth/login` | Recibe `username` y `password`. Devuelve una sesión con `expires_in: null`. Limita los intentos fallidos. |
| `GET /v1/auth/me` | Devuelve la cuenta autenticada. |
| `PUT /v1/auth/me` | Actualiza los datos de perfil permitidos. |
| `POST /v1/auth/logout` | Revoca el token de la sesión. |
| `POST /v1/messages/batch` | Valida y persiste el lote v1. Cada mensaje aceptado o ya presente obtiene `ACK_NODE` después de guardar su recepción. Un rechazo incorpora un motivo. |

El Nodo usa Argon2 para contraseñas y guarda el hash SHA-256 de cada token. La sesión permanece activa hasta el cierre, la revocación o la desactivación de la cuenta. Un Bearer ausente o inválido devuelve 401. Una cuenta válida sin el permiso requerido obtiene 403.

## Sincronización móvil

Estas rutas requieren una cuenta activa con rol `UNIVERSITY_USER`, `BRIGADIST`, `OPERATOR` o `ADMIN`. Las páginas incluyen `protocol_version`, `items`, `next_cursor` y `has_more`. La primera consulta omite el cursor y `limit` admite de 1 a 50. Reutiliza cada cursor únicamente con la misma cuenta y canal.

| Ruta | Datos |
|---|---|
| `GET /v1/sync/updates` | Avisos `NOTICE` en formato v1, con el menor salto registrado. Los avisos vencidos se omiten aunque su posición se recorra. Continúa si la página está vacía y `has_more` es verdadero. |
| `GET /v1/sync/alerts` | Resúmenes vigentes de SOS y peligro, incluso si el Nodo recibió el original por relevo. Cada resumen contiene `report_id`, `type`, `priority`, `published_at` y `expires_at`. Admite `wait_ms` de hasta 5000. |
| `GET /v1/mobile/sent` | Historial propio de SOS, peligro y check-ins, incluso vencidos. Cada entrada contiene `packet` y su acuse `node`. El vínculo se crea al subir directamente el mensaje con la cuenta del autor y cero saltos. La página incluye `receipt_revision` para detectar cambios en los acuses. |
| `POST /v1/mobile/message-status` | Recibe `protocol_version: 1` y hasta 50 UUID v4 en `message_ids`. Omite UUID inexistentes o de otra cuenta. Cada resultado incluye `message_id`, `node`, `central`, `central_state` y `central_reason`. |

Los resúmenes comunitarios excluyen identidad, texto libre, ubicación y fotos. Los check-ins se quedan en el historial propio. El Nodo publica los avisos y alertas dentro de la transacción de recepción, con un único registro por UUID. Android guarda la página y el cursor juntos. Ante una recuperación del servidor con un cursor inválido, Room puede volver a consultar sin cursor sin duplicar los mensajes.

Los acuses `node` y `central` son nulos o incluyen `scope`, `receiver_id`, `receipt_id` y `accepted_at`. `ACK_CENTRAL` exige una entrega confirmada y persistida. Las respuestas HTTP alimentan la trazabilidad local. Los comprobantes institucionales que pueden circular por Nearby siguen el formato firmado del contrato v1.

### Funciones con el Nodo

| Ruta | Acceso y efecto |
|---|---|
| `GET /v1/mobile/central-access` | Una cuenta interna obtiene un permiso para enviar reportes propios por la ruta central HTTPS, cuando está configurada. |
| `GET /v1/mobile/trusted-keys` | Entrega las claves públicas institucionales con su revisión. Android las instala por HTTPS. |
| `POST /v1/mobile/peer-certificate` | Inscribe la clave P-256 de un teléfono autenticado cuando la instalación habilita Nearby institucional. |
| `POST /v1/notices` | Un operador publica un aviso firmado. Con firma habilitada, la consulta privada de acuses también incluye los comprobantes disponibles. |
| `PUT /v1/reports/{id}/photo` | El autor de un incidente confirmado puede subir un JPEG de hasta 1 MiB. Android pide adjuntarlo en el formulario. El Nodo elimina los metadatos y limita el acceso a 30 días. El autor o un operador pueden consultarlo con `GET`. |
| `GET /v1/reports/{id}/attention` | El autor, un operador o un administrador acceden al estado de atención de un SOS o incidente. |
| `PUT /v1/reports/{id}/attention` | Un operador registra el avance de `RECIBIDO` a `EN_ATENCION` y luego a `RESUELTO`. El cierre requiere confirmación y cada avance conserva autor y fecha. |

## Reportes del Centro de Comando

Requieren rol `OPERATOR` o `ADMIN`. Ofrecen lectura histórica, incluidos mensajes con la vigencia de propagación vencida.

| Ruta GET | Respuesta |
|---|---|
| `/v1/reports` | Reportes únicos con mensaje original y metadatos de recepción. |
| `/v1/reports/summary` | `total_reports`, `total_receptions`, `by_type`, `by_priority` y `by_authenticity`. |
| `/v1/reports/{id}` | Detalle de un UUID v4. |
| `/v1/reports/{id}/receptions` | Recepciones con `receipt_id`, `message_id`, `batch_id`, `sender_id`, `hop_count`, `accepted_at` y alcance `ACK_NODE`. |

Listado y resumen admiten `type`, `priority`, `origin_id`, `created_from` y `created_to`. Las fechas son inclusivas y usan UTC en segundos. Listado y recepciones ordenan de más reciente a más antiguo, con un identificador como desempate. `limit` admite 1–100 y el valor por defecto es 50. Mantén ruta y filtros al continuar con `next_cursor`. Un cursor nulo indica el final.

El reporte conserva sus campos originales. La API agrega `authenticity`, `ack_node`, `reception_count`, `first_received_at`, `last_received_at` y `min_hop_count` como metadatos. Varias recepciones pueden corresponder al mismo mensaje. La verificación institucional requiere una clave autorizada.

**Errores de consulta:** 400 para cursor inválido o de otro flujo, 404 para un reporte inexistente, 422 para parámetros inválidos y 503 para fallos de almacenamiento.
