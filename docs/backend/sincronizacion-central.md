# Cola persistente del nodo hacia la central

Primera entrega J4 de José Pereda, [Issue #44](https://github.com/JosePeredaCarranza/Resilia/issues/44). Implementa la salida del Nodo UNMSM conforme al [contrato HTTP v1](../protocols/contrato-integracion-v1.md#8-contrato-http-compartido-con-los-backends). El servidor central real corresponde a R1 de Robert y sigue pendiente. Las pruebas de esta entrega usan una central de prueba explícita; no demuestran todavía el enlace con R1.

## Qué se guarda

`central_outbox` tiene una fila por UUID de mensaje. Se inserta dentro de la misma transacción que `received_messages` y `message_receptions`, antes de devolver `ACK_NODE`. Si falla la cola, se revierte toda la recepción y no se confirma el lote como almacenado.

El mensaje original, su firma y su autenticidad permanecen intactos. La cola conserva el menor `hop_count` observado en el nodo; HTTP no añade un salto P2P. Los reintentos de ingreso no duplican pendientes ni reabren mensajes ya entregados/rechazados.

Al iniciar la API o el worker, `initialize_database()` crea la tabla y su índice y recupera los mensajes anteriores que tienen recepciones registradas. Toma la fecha mínima y el menor salto de esas recepciones. La operación se puede repetir y no reemplaza estados existentes. No inventa recepciones para registros que carezcan de ellas. Los usuarios y las tablas anteriores se conservan; no se borra el volumen de PostgreSQL para actualizar.

## Estados

| Estado | Significado |
|---|---|
| `PENDING` | Espera envío, reintento o recuperación de una reserva abandonada. |
| `DELIVERED` | La central configurada confirmó este UUID con un `ACK_CENTRAL` válido. |
| `REJECTED` | La central rechazó el mensaje con un motivo v1, o venció su vigencia de propagación antes del envío. |

La fila conserva `attempts`, `next_attempt_at`, `lease_token`, `lease_until` y `last_error`. Una entrega confirmada guarda por separado `ack_scope`, `central_receiver_id`, `central_receipt_id` y `central_accepted_at`. Ninguno se rellena por un simple HTTP 200. Las recepciones locales siguen representando `ACK_NODE`; no se cambian para simular una recepción central.

Los mensajes rechazados se conservan con su motivo y no se reenvían automáticamente. Esta entrega no incluye una operación administrativa para corregir/redespachar rechazos ni un historial completo de intentos. Los errores de transporte, HTTP, autenticación del destino y respuestas incompletas conservan `PENDING` y se reintentan.

La expiración usa `message.expires_at` del contrato existente. Un pendiente vencido pasa a `REJECTED / EXPIRED` sin enviarse; el mensaje y sus recepciones quedan guardados para consulta histórica. Esta regla es independiente de la sesión indefinida de las cuentas, que no cambia.

## Configuración

El worker requiere tres valores que debe proporcionar la instalación de la central:

| Variable | Valor |
|---|---|
| `RESILIA_CENTRAL_URL` | URL base HTTPS de la central, con prefijo de ruta si corresponde. |
| `RESILIA_CENTRAL_TOKEN` | Token Bearer de una cuenta/cliente autorizado por R1 para recibir lotes. |
| `RESILIA_CENTRAL_RECEIVER_ID` | Identidad exacta que esa central devuelve como `receiver_id`. |

`RESILIA_NODE_ID` identifica al emisor universitario y debe diferir de la identidad central. La URL rechaza credenciales, consulta, fragmento y protocolos distintos; HTTP solo se admite para localhost/127.0.0.1/::1 en pruebas. Los tokens se leen del entorno y no se imprimen en los resultados del worker. Las redirecciones no se siguen.

`.env.example` deja los tres valores vacíos. La API guarda pendientes aun sin esta configuración, pero no inicia tráfico hacia una central. El perfil Compose `central-sync` se habilita de forma explícita después de tener una central válida. No apuntarlo al Nodo UNMSM: un resultado `ACK_NODE` no se acepta como `ACK_CENTRAL`.

Esta entrega gestiona una única central lógica configurada. El acuse conserva la identidad real que lo emitió. Cambiar de central no reinicia entregas anteriores ni distribuye el mismo estado entre destinos; una migración a otro destino requiere un procedimiento acordado.

## Ejecución

Dentro de `nodo-unmsm/`, con el entorno configurado y las dependencias instaladas:

```sh
python -m app.sync_central --once
python -m app.sync_central
```

`--once` procesa como máximo un lote y termina. La segunda forma revisa la cola cada cinco segundos. El resultado JSON muestra `claimed`, `delivered`, `rejected` y `retrying`; son cantidades de esa ejecución, no el total histórico. Un código de salida 0 con `retrying > 0` indica que el intento se procesó y quedaron pendientes. Una configuración inválida termina con código 2 antes de acceder a la base. Un fallo SQL en modo `--once` termina con código 1; en modo continuo conserva los pendientes y vuelve a intentar.

En Compose, después de completar `.env` con los valores reales:

```sh
docker compose --profile central-sync up --build -d
docker compose logs -f sync-central
docker compose stop sync-central
```

El worker comparte PostgreSQL con la API y espera su estado saludable. No publica puertos nuevos. La instalación normal mediante `docker compose up --build -d` conserva únicamente los servicios habituales. Fuera de Compose, Uvicorn y el worker necesitan las mismas variables de base de datos; los archivos `.env` no se cargan automáticamente al invocar Python.

HTTPX, ya utilizado por las pruebas del nodo, pasa a dependencia de ejecución para este cliente. No se guardan usuario y contraseña de la central ni se inventa un procedimiento de renovación; si el destino rechaza el token, el pendiente conserva el error y reintenta hasta que se corrija la configuración o venza el mensaje.

## Lotes, reservas y reintentos

El worker ordena por prioridad (`P1` primero), fecha de ingreso y UUID. Reclama hasta 50 mensajes mediante actualizaciones condicionales dentro de una transacción. Guarda un identificador de reserva y una vigencia de 120 segundos; libera la transacción antes de usar la red.

Un segundo worker no puede reclamar la misma reserva vigente. Si el proceso se interrumpe, otro puede recuperarla tras vencer. El resultado de un worker antiguo solo puede modificar filas que aún conservan su identificador de reserva. Aun así, la entrega es al menos una vez: una respuesta perdida o una reserva vencida pueden producir otro envío. R1 debe deduplicar por UUID/contenido y responder `ALREADY_PRESENT` cuando corresponda.

Cada envío respeta el máximo v1 de 256 KiB y conserva los UUID y el contenido original. Los reintentos usan un nuevo identificador de lote, pero la identidad lógica del mensaje no cambia. La espera tras un fallo es de 5, 10, 20, 40, 80, 160 y hasta 300 segundos; el próximo intento y el número de intentos quedan persistidos. HTTP tiene timeouts de 10 segundos y la respuesta tiene un límite de 256 KiB.

Si la central confirma pero falla el guardado local, no se inventa un éxito: la reserva permanece y se podrá repetir el envío al recuperarla. La central debe conservar lo aceptado antes de responder; el contrato de prueba reproduce esa secuencia con una base SQLite real y una conexión cortada después del commit.

## Validación del resultado

La respuesta debe pertenecer al lote enviado, declarar versión 1 y devolver exactamente la identidad central configurada. Cada confirmación debe identificar un UUID enviado, resultar `ACCEPTED` o `ALREADY_PRESENT`, incluir `ack_scope: ACK_CENTRAL`, comprobante UUID v4 y fecha UTC válida en segundos. Un rechazo requiere un motivo del contrato y no lleva acuse.

Los UUID ausentes se reintentan; un resultado inválido o duplicado no confirma ese mensaje. Un UUID ajeno al lote o un sobre inválido invalida la respuesta para todo el lote. Las confirmaciones válidas de una respuesta parcial pueden guardarse mientras sus elementos ausentes quedan pendientes. Los códigos internos de fallo no incluyen cuerpos remotos ni credenciales.

El acuse HTTP almacenado no es un paquete institucional firmado de `DELIVERY_RECEIPT`, no cambia el estado de atención de una emergencia y no verifica criptográficamente el mensaje. R2 debe entregar firmas/claves y el flujo de comprobantes; el retorno móvil `/v1/sync/updates` sigue separado. Las consultas J2 todavía necesitan incorporar esta información cuando se acuerde su contrato de exposición.

## Pruebas

Ejecutar `python -m pytest tests/central -q` o toda la suite desde `nodo-unmsm/`. Cubren transacción de ingreso/cola, reintentos, backfill, reservas concurrentes, recuperación tras reinicio, respuestas parciales/inválidas, rechazo, expiración y límites de lote. La prueba HTTP usa un servidor local de prueba y verifica que una respuesta perdida no duplique el mensaje persistido centralmente.

Por defecto utilizan SQLite temporal. Con `RESILIA_TEST_DATABASE_URL` repiten los casos de almacenamiento/worker sobre PostgreSQL exclusivo, con nombre que comience con `resilia_test_`. Crean y eliminan sus tablas y deben ejecutarse sin paralelizar los casos. No utilizan una base existente del equipo ni la central real de Robert.
