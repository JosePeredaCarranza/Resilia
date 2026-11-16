# Consultas administrativas del Nodo UNMSM

Implementación de José Pereda, primera entrega de J2, [Issue #40](https://github.com/JosePeredaCarranza/Resilia/issues/40). Las rutas consultan mensajes y recepciones ya persistidos por `POST /v1/messages/batch`. No modifican mensajes ni incorporan datos de demostración. No requieren cambios del esquema existente.

## Autenticación y permisos

Todas las rutas requieren `Authorization: Bearer <token>` de una cuenta activa con rol `OPERATOR` o `ADMIN`. Se utiliza el login existente y su política de sesión indefinida. Un token ausente, revocado o de cuenta inactiva recibe 401; una cuenta con otro rol recibe 403. Los roles de ingesta móvil conservan sus permisos anteriores, pero no obtienen acceso a la consulta administrativa.

Crear una cuenta operadora con `python -m app.create_user operador --role OPERATOR` o el comando equivalente dentro de Compose. El cliente obtiene el token mediante `POST /v1/auth/login`. El navegador debe usar uno de los orígenes CORS configurados en el nodo.

## Rutas

| Método y ruta | Respuesta |
|---|---|
| `GET /v1/reports` | Página de mensajes únicos y sus metadatos de recepción. |
| `GET /v1/reports/summary` | Cantidades sobre todos los mensajes que cumplen los filtros, sin paginación. |
| `GET /v1/reports/{id}` | Detalle de un mensaje identificado por UUID v4. |
| `GET /v1/reports/{id}/receptions` | Página de recepciones de ese mensaje registradas por el nodo. |

El listado y las recepciones devuelven `{"items": [], "next_cursor": null}` cuando no hay resultados. El detalle y las recepciones de un UUID válido inexistente responden 404. El contrato OpenAPI y sus modelos están disponibles en `/openapi.json` y `/docs`.

## Filtros del listado y del resumen

| Parámetro | Regla |
|---|---|
| `type` | Uno de `SOS`, `INCIDENT`, `NOTICE`, `REPORT_CONFIRMATION`, `DELIVERY_RECEIPT`, `CHECK_IN`. |
| `priority` | `P1`, `P2`, `P3`, `P4` o `P5`. |
| `origin_id` | Coincidencia exacta con el emisor original; de 1 a 128 caracteres. No es el retransmisor. |
| `created_from` | Fecha de creación mínima, inclusiva, en UTC y segundos: `YYYY-MM-DDTHH:MM:SSZ`. |
| `created_to` | Fecha de creación máxima, inclusiva, con el mismo formato. |

Los filtros se combinan con AND. Las fechas deben existir en el calendario y `created_from` no puede superar `created_to`. Se rechazan parámetros desconocidos; no hay filtro de atención porque ese estado operativo todavía corresponde a R3.

Las consultas son históricas: incluyen los mensajes aceptados aunque después haya vencido su vigencia de propagación. No equivalen a una lista de emergencias activas o pendientes de atención.

## Datos de cada reporte

`message` conserva el objeto inmutable del [contrato v1](../protocols/contrato-integracion-v1.md#3-estructura-única-de-un-mensaje), incluida su firma original. Los metadatos administrativos se entregan separados:

| Campo | Significado |
|---|---|
| `authenticity` | Resultado almacenado por el nodo. Actualmente `UNVERIFIED` o `UNVERIFIED_KEY`; una firma presente no implica verificación. |
| `ack_node` | Hay al menos una recepción persistida para este mensaje. |
| `reception_count` | Número de recepciones registradas, incluidos reenvíos. No es cantidad de pares distintos. |
| `first_received_at`, `last_received_at` | Fechas de aceptación mínima y máxima registradas por el nodo. |
| `min_hop_count` | Menor contador de saltos observado entre esas recepciones. No modifica el mensaje. |

Sin recepciones, `ack_node` es falso, el contador es cero y las fechas y saltos son nulos. No se fabrican `ACK_CENTRAL`, estado de atención ni confirmaciones institucionales. Estos DTO administrativos no son paquetes nuevos para reenviar por P2P y no se deben firmar como si fueran el mensaje original.

Cada recepción expone `receipt_id`, `message_id`, `batch_id`, `sender_id`, `hop_count`, `accepted_at` y `ack_scope: "ACK_NODE"`. Dos reintentos aceptados pueden tener comprobantes distintos sin producir dos reportes. Estos eventos describen únicamente lo que este nodo recibió; no reconstruyen la ruta completa entre teléfonos.

## Resumen

La respuesta incluye `total_reports`, `total_receptions`, `by_type`, `by_priority` y `by_authenticity`. Los tipos y prioridades definidos incluyen sus cantidades cero; autenticidad contiene los resultados realmente almacenados. Los reenvíos incrementan recepciones, no reportes únicos. Se calculan los grupos y sus cantidades en una sola consulta SQL para mantenerlos coherentes dentro de esa lectura.

No se etiqueta un SOS como activo/resuelto ni se deduce atención a partir de un acuse. Esa información requerirá las operaciones persistentes de Robert.

## Paginación

- `limit`: de 1 a 100, por defecto 50, tanto en listado como en recepciones.
- `cursor`: copiar literalmente el `next_cursor` anterior, conservando ruta y filtros. Se permite cambiar únicamente el tamaño de página.
- Listado: orden descendente por fecha de creación y, en caso de empate, UUID.
- Recepciones: orden descendente por fecha de aceptación y, en caso de empate, identificador del comprobante.
- `next_cursor: null` indica fin. No se usa offset ni se devuelve una página adicional vacía para confirmar el final.

El cursor es opaco para el cliente, está versionado y vinculado a la consulta y sus filtros. No es un secreto, un token de autorización ni una instantánea de la base. Cada petición vuelve a comprobar la sesión y el rol. Un cursor malformado, de otra ruta/reporte, versión incompatible o filtros distintos responde 400.

La paginación evita repetir filas por desplazamiento cuando llegan elementos más recientes. Las altas posteriores pueden quedar antes o después de la posición recorrida según la fecha del mensaje. Para ver el conjunto actualizado, iniciar nuevamente sin cursor. El resumen y las distintas páginas reflejan sus propias lecturas, no una transacción común. Este mecanismo no sustituye el cursor de sincronización móvil ni ofrece una secuencia de todos los cambios.

Ejemplo de consulta desde un cliente con token en una variable local:

```sh
curl -H "Authorization: Bearer $TOKEN" \
  "http://localhost:8000/v1/reports?type=SOS&priority=P1&limit=20"
curl -H "Authorization: Bearer $TOKEN" \
  "http://localhost:8000/v1/reports/summary?type=SOS"
```

## Errores y conexión de la web

Filtros, límites, fechas o UUID inválidos responden 422. Los errores SQL durante las consultas nuevas responden 503 con un mensaje genérico, sin exponer sentencias ni datos del controlador. Un error de autenticación o autorización no debe presentarse como desconexión.

Romeo debe consumir `/v1/reports` para el listado administrativo y `/summary` para sus cantidades, usando el cliente autenticado de J3 cuando se integre. El cliente mantiene una fila por `message.id` y actualiza sus metadatos al volver a consultar. La presencia de `message.signature` no reemplaza `authenticity`. Los cambios de atención necesitan las API de R3 y no se confirman solo en memoria.

`GET /v1/sync/updates` sigue pendiente para avisos y comprobantes móviles; no se implementa como alias del listado administrativo. Esta entrega tampoco conecta las pantallas, cambia su reparto ni inicia la sincronización HTTP de Android.

## Verificación

Ejecutar `python -m pytest tests/reports -q` desde `nodo-unmsm/`. Las pruebas ingresan lotes por HTTP, consultan usando sesiones reales y verifican persistencia tras recrear la aplicación, filtros, resumen, reenvíos, paginación, errores y permisos.

Por defecto usan SQLite temporal. Con `RESILIA_TEST_DATABASE_URL` ejecutan también los casos sobre PostgreSQL; el nombre de la base debe comenzar con `resilia_test_`. Usar una base exclusiva y ejecutar sin paralelizar los casos, pues crean y eliminan sus tablas. No apuntar esta variable a una instalación del equipo.
