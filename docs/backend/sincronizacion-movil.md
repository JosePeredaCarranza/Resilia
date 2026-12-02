# Sincronización del móvil con el Nodo UNMSM

Implementación del 20 de noviembre de 2026, seguimiento [#49](https://github.com/JosePeredaCarranza/Resilia/issues/49). Se conserva el lote de mensajes v1. Las rutas móviles requieren Bearer y una cuenta activa UNIVERSITY_USER, BRIGADIST, OPERATOR o ADMIN. Cuenta inactiva/token revocado: 401; rol externo: 403; fallo de almacenamiento: 503. Ninguno de estos errores cierra automáticamente la sesión local.

## Avisos guardados en el nodo

`GET /v1/sync/updates?cursor=<opaco>&limit=50`

La primera petición omite cursor. El límite es 1–50. Respuesta:

```json
{
  "protocol_version": 1,
  "items": [],
  "next_cursor": "cursor-opaco-del-servidor",
  "has_more": false
}
```

Cada item es un paquete v1 con el mensaje original y el menor salto persistido en sus recepciones. Descargar por HTTP no añade un salto P2P. Este canal entrega `NOTICE`. Las alertas comunitarias tienen su propio contrato.

Una recepción de NOTICE publica su posición en la misma transacción. Un contador bloqueado hasta commit impide adelantar una publicación concurrente y perderla al paginar. Los UUID repetidos no crean publicaciones nuevas. El arranque recupera los avisos de instalaciones anteriores y conserva cuentas/mensajes.

El cursor pertenece al nodo y a la cuenta. No se modifica ni se reutiliza con otra cuenta. Un cursor inválido, de otra cuenta o posterior a los datos disponibles devuelve 400. Tras restaurar una copia anterior del nodo, Android puede reiniciar la consulta sin cursor: Room deduplica por UUID y contenido, conservando sus datos.

Los avisos vencidos se omiten, pero avanzan la posición de la página. Por ello, una página vacía con has_more=true exige continuar. Android guarda todos los elementos y el cursor en una sola transacción; ante conflicto, cancelación o fallo de SQLite no avanza el cursor.

No se atribuye confianza institucional por proceder de esta ruta: el móvil comprueba firma y permisos de la clave. Sin provisión R2, el aviso sigue no verificado.

## Alertas comunitarias

`GET /v1/sync/alerts?cursor=…&limit=50` permite a las cuentas autenticadas de la comunidad universitaria consultar alertas vigentes de SOS y peligro, incluso si el reporte llegó a través de un móvil intermediario. El Nodo publica el resumen dentro de la transacción que confirma el reporte y lo identifica por el UUID del original. Volver a enviar el mismo UUID conserva una sola publicación. Al habilitar el servicio se recuperan los reportes vigentes previamente recibidos.

La respuesta v1 contiene `items`, `next_cursor` y `has_more`. Cada alerta incluye `report_id`, `type`, `priority`, `published_at` y `expires_at`. La cuenta y el canal vinculan el cursor. El resumen se construye con campos explícitos. Los datos del autor, el texto libre, la ubicación exacta, las fotografías y los check-ins siguen en sus flujos respectivos. La alerta es un reporte comunitario y su publicación registra la recepción técnica en el Nodo.

Android guarda la alerta y el cursor en la misma transacción de Room. Si el paquete original llega por Nearby, la bandeja muestra esa copia bajo el mismo UUID. El resumen solo se usa en **Alertas cercanas** y permanece disponible sin conexión hasta vencer.

El ingreso HTTPS para móviles debe enrutar también la petición autenticada `GET /v1/sync/alerts`. Las instalaciones anteriores pueden seguir usando sus endpoints de avisos, historial y acuses.

## Historial de envíos

`GET /v1/mobile/sent?cursor=<opaco>&limit=50`

La página contiene `protocol_version`, `items`, `next_cursor` y `has_more`. Cada elemento contiene `packet` (paquete v1) y `node` (acuse `ACK_NODE`). El cursor pertenece a la cuenta y a este historial. La primera llamada omite el cursor y el límite es de 1 a 50.

El Nodo indexa SOS, incidentes y check-ins admitidos con cero saltos cuando el usuario autenticado que envía el lote coincide con el autor. Guarda el vínculo y el acuse en la misma transacción de recepción. Los reportes anteriores a ese registro carecen de la asociación autenticada necesaria para entrar en el historial. Los reportes recibidos solo por retransmisión siguen disponibles por los flujos existentes.

Android repone el historial en Room por cuenta de forma idempotente, incluso si un mensaje ya venció. Esto permite ver envíos confirmados tras cambiar de instalación. Los envíos pendientes permanecen en el dispositivo original hasta que se sincronicen.

## Acuses de mensajes propios

`POST /v1/mobile/message-status`

```json
{
  "protocol_version": 1,
  "message_ids": ["550e8400-e29b-41d4-a716-446655440000"]
}
```

Máximo 50 UUID v4. La respuesta versionada incluye items con message_id, node, central, central_state y central_reason. Los UUID inexistentes o cuyo origin_id no corresponde al UUID de la cuenta autenticada se omiten; tampoco un operador obtiene reportes ajenos por esta ruta. Las consultas administrativas mantienen su API separada.

node/central son null o contienen scope, receiver_id, receipt_id y accepted_at. ACK_NODE se obtiene de una recepción persistida; ACK_CENTRAL solo de una salida DELIVERED que conserve la confirmación central completa y el alcance correcto. PENDING, REJECTED, una respuesta 200 genérica o la mera existencia del mensaje no acreditan recepción central.

Android crea mensajes con el UUID de la cuenta como origin_id. La identificación de transporte es otro UUID privado por instalación, conservado sin copia de seguridad; no se anuncian nombre, correo ni contraseña en Nearby. El UUID de autor sigue siendo un seudónimo público del mensaje, no una prueba criptográfica de identidad.

Esta consulta permite recuperar un acuse central posterior al ACK_NODE sin reenviar el mensaje. Su respuesta autenticada actualiza la trazabilidad local; **no** se convierte en un paquete DELIVERY_RECEIPT ni se anuncia por P2P.

## Límites y verificación

- El envío conserva /v1/messages/batch y sus resultados ACCEPTED/ALREADY_PRESENT/REJECTED por elemento. Un acuse se guarda tras validar lote, UUID, receptor, alcance, comprobante y fecha.
- Reintentos y rechazos por destino se guardan en Room. Un mensaje rechazado no se borra ni impide enviar los demás.
- R1 central real y R2 claves/comprobantes institucionales siguen pendientes. La consulta no los sustituye.
- tests/reports/test_mobile_sync.py comprueba permisos, aislamiento por cuenta, deduplicación, vencimiento, reinicio y orden de publicación concurrente en SQLite/PostgreSQL.
- [Integración Android y pruebas reproducibles](../android/integracion-movil.md).
