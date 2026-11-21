# Nodo RESILIA UNMSM

El nodo ejecuta la API FastAPI y autentica cuentas de la app móvil con usuario y contraseña. Las cuentas se crean por consola. Las contraseñas se almacenan con Argon2 y los tokens de sesión se guardan como huellas SHA-256. Las sesiones son indefinidas: no caducan por tiempo ni inactividad. Se revocan al cerrar sesión o mediante una acción manual solicitada por el titular.

## Ejecutar con Docker Compose

Desde `nodo-unmsm/`:

1. Copiar `.env.example` a `.env` y completar `POSTGRES_PASSWORD`.
2. Ejecutar `docker compose up --build -d`.
3. Consultar `http://127.0.0.1:8000/salud`. La API responde `200` si PostgreSQL está disponible y `503` si no puede consultarlo.
4. Crear una cuenta con `docker compose exec api python -m app.create_user usuario --role UNIVERSITY_USER`.

PostgreSQL conserva los datos en el volumen `postgres-data`. Para detener los servicios, usar `docker compose down`. Si el puerto 8000 está ocupado, cambiar `RESILIA_HTTP_PORT` en `.env`.

## Ejecutar sin Docker

1. Instalar las dependencias con `python -m pip install -r requirements.txt`.
2. Crear una cuenta con `python -m app.create_user usuario --role UNIVERSITY_USER`.
3. Iniciar el servicio con `python -m uvicorn app.main:app --reload`.

Por defecto se usa SQLite local. Para usar PostgreSQL fuera de Compose, configurar `RESILIA_DATABASE_URL` con una URL del controlador `postgresql+psycopg`.

Para probar Android en el emulador o por USB, ejecutar `adb reverse tcp:8000 tcp:8000` antes de abrir la app. Si Compose usa otro puerto, sustituir el segundo `8000` por ese puerto. Para un nodo real, configurar `resiliaAuthBaseUrl` con su URL HTTPS.

## API de autenticación

- `POST /v1/auth/login` recibe `username` y `password` y devuelve el token, su vigencia y el usuario.
- `GET /v1/auth/me` devuelve el usuario autenticado con `Authorization: Bearer <token>`.
- `POST /v1/auth/logout` revoca la sesión asociada al token.

Las cuentas inactivas, los usuarios inexistentes y las contraseñas erróneas reciben el mismo error. Tras cinco intentos fallidos por usuario en quince minutos, la API devuelve `429`.

## Acceso desde el navegador — CORS

Configurar `RESILIA_CORS_ORIGINS` con los orígenes exactos de la web, separados por comas. Un origen contiene esquema, host y puerto si corresponde; no lleva ruta ni barra final. Por ejemplo:

```dotenv
RESILIA_CORS_ORIGINS=http://localhost:3000,http://127.0.0.1:3000
```

`.env.example` incluye también el puerto 5173 de Vite. Conservar solo los orígenes que utilice la instalación. `localhost`, `127.0.0.1` y otro puerto son orígenes distintos. Los comodines, las rutas, las credenciales y las URL inválidas se rechazan al crear la aplicación. Sin la variable, o con un valor vacío, no se habilitan orígenes externos.

En Docker Compose, añadir la variable a `.env` y recrear la API con `docker compose up --build -d api`. No es necesario borrar el volumen de PostgreSQL. Al ejecutar Uvicorn directamente, exportar la variable antes de iniciarlo; el servicio no carga por sí mismo el archivo `.env`. En PowerShell:

```powershell
$env:RESILIA_CORS_ORIGINS='http://localhost:3000,http://127.0.0.1:3000'
python -m uvicorn app.main:app --reload
```

La configuración admite los métodos GET y POST de las rutas actuales y las cabeceras `Authorization` y `Content-Type`. Los cambios futuros de métodos se revisan junto con sus rutas. Las sesiones siguen utilizando `Authorization: Bearer <token>`: permitir un origen no concede acceso a una API protegida ni habilita cookies entre orígenes.

El preflight de login desde un origen configurado responde 200 con la cabecera de autorización CORS correspondiente. Una petición sin token a `/v1/auth/me` sigue respondiendo 401 y permite al navegador leer ese error cuando su origen está autorizado. `tests/test_cors.py` cubre ambos casos y los orígenes, métodos y cabeceras rechazados.

## Recepción de mensajes

`POST /v1/messages/batch` acepta lotes JSON del [contrato v1](../docs/protocols/contrato-integracion-v1.md#8-contrato-http-compartido-con-los-backends). Para la primera integración, enviar el token de una cuenta interna con `Authorization: Bearer <token>`.

- `ACCEPTED` y `ALREADY_PRESENT` incluyen `ACK_NODE` después de guardar el mensaje y su evento de recepción.
- `REJECTED` incluye un motivo por elemento. Si el paquete no contiene un UUID válido, ese resultado se identifica por su posición en el lote.
- Los mensajes comunitarios sin firma o con clave desconocida se registran como no verificados. La provisión de claves institucionales se mantiene como decisión del contrato.

Compose permite configurar `RESILIA_NODE_ID`, que se devuelve como `receiver_id`.

## Consultas administrativas de reportes

Las cuentas `OPERATOR` y `ADMIN` pueden consultar los mensajes persistidos con su token Bearer:

- `GET /v1/reports`: listado paginado con filtros de tipo, prioridad, emisor original y fecha de creación.
- `GET /v1/reports/summary`: cantidades de mensajes únicos y recepciones con los mismos filtros.
- `GET /v1/reports/{id}`: mensaje original y metadatos de recepción.
- `GET /v1/reports/{id}/receptions`: comprobantes de recepción registrados por este nodo, paginados.

El [contrato de consultas](../docs/backend/consultas-reportes.md) documenta parámetros, permisos, respuestas, errores y límites de los cursores para el cliente web. Los mensajes vencidos siguen disponibles para consulta histórica; un acuse no implica atención de la emergencia. Las operaciones de atención y la conexión de las interfaces web siguen pendientes.

La [sincronización móvil](../docs/backend/sincronizacion-movil.md) implementa `GET /v1/sync/updates` para avisos persistidos y `POST /v1/mobile/message-status` para acuses de la propia cuenta. El arranque añade el índice de publicaciones sin borrar mensajes y recupera los avisos anteriores. Los comprobantes firmados y la central real conservan la dependencia R1/R2.

## Sesiones y revocación manual

`POST /v1/auth/login` devuelve `expires_in: null`. Las rutas protegidas comprueban que el token exista y que la cuenta esté habilitada; no calculan una fecha de vencimiento. Se mantienen los roles y el límite de intentos de login. La vigencia de los mensajes P2P sigue siendo independiente de la sesión y conserva sus reglas del contrato.

Al iniciar la API se actualiza el esquema anterior retirando únicamente `auth_sessions.expires_at`, tanto en PostgreSQL como en SQLite. Se conservan usuarios, mensajes y tokens almacenados. Las sesiones que solo habían superado la antigua hora de duración pasan a la regla indefinida; las sesiones revocadas y eliminadas no se recrean. La actualización es repetible.

Desplegar el APK que admite duración nula antes de actualizar la API. Ese APK también acepta las respuestas anteriores de duración positiva. La primera sesión que guarde esta versión móvil podrá restaurarse localmente sin Internet; las versiones anteriores solo la mantenían en memoria.

Cuando el titular solicite revocar sus sesiones, por ejemplo por pérdida del teléfono, un operador con acceso a la consola del nodo ejecuta:

```sh
docker compose exec api python -m app.revoke_sessions usuario
```

Sin Docker: `python -m app.revoke_sessions usuario`. El comando elimina los tokens de esa cuenta sin borrar la cuenta, los mensajes ni los de otros usuarios. La persona puede iniciar sesión de nuevo en su dispositivo. No se ejecuta automáticamente ni forma parte del arranque del servicio.

El cierre offline de Android se realiza primero en el teléfono; el cliente conserva la revocación pendiente cifrada y la envía cuando puede comunicarse con el nodo.

`POST /v1/auth/logout` requiere la cabecera Bearer y devuelve 204 tanto al eliminar un token como al repetir el cierre de un token que ya no existe. Esto permite reintentar sin revelar su existencia ni confundir un rechazo temporal con una revocación confirmada.

## Sincronización persistente hacia la central

Cada mensaje recibido se encola en la misma transacción de recepción. La nueva tabla `central_outbox` se crea al iniciar y recupera mensajes anteriores con recepciones, sin borrar datos. Los UUID repetidos conservan una sola salida lógica.

El worker `python -m app.sync_central` envía lotes v1 y conserva pendientes ante fallos; `--once` procesa como máximo un lote. Solo registra `ACK_CENTRAL` con una confirmación válida del destino configurado. Los rechazos y los mensajes vencidos conservan su registro y motivo, sin borrar el mensaje original.

Completar `RESILIA_CENTRAL_URL`, `RESILIA_CENTRAL_TOKEN` y `RESILIA_CENTRAL_RECEIVER_ID` cuando R1 esté disponible. El envío no se inicia desde la API ni se activa por defecto. Con Compose se puede habilitar mediante `docker compose --profile central-sync up --build -d`.

El [contrato de salida del nodo](../docs/backend/sincronizacion-central.md) detalla configuración, reservas, reintentos, ejecución y validación. La central real, los comprobantes institucionales y el retorno móvil conservan sus responsables y seguimiento separado.

## Pruebas

Ejecutar `python -m pip install -r requirements-dev.txt` y `python -m pytest -q` desde esta carpeta.

Las pruebas de migración usan SQLite y admiten además una base PostgreSQL exclusiva mediante `RESILIA_TEST_DATABASE_URL`. Su nombre debe comenzar con `resilia_test_`; esas pruebas crean y eliminan sus tablas. Si no se configura, se omite únicamente la variante PostgreSQL. Las pruebas de autenticación comprueban vigencia tras años de inactividad, cierre y revocación manual.
