# Nodo RESILIA UNMSM

## Ejecutar con Docker

Desde `nodo-unmsm/`, copia `.env.example` a `.env` y completa `POSTGRES_PASSWORD` con una contraseña propia. Usa `RESILIA_HTTP_PORT` para cambiar el puerto local y `RESILIA_NODE_ID` para identificar la instalación.

```powershell
Copy-Item .env.example .env
# Edita .env antes de levantar los servicios.
docker compose up -d --build --wait
Invoke-RestMethod http://127.0.0.1:8000/salud
docker compose exec api python -m app.create_user usuario --role UNIVERSITY_USER
docker compose exec api python -m app.create_user operador --role OPERATOR
```

`/salud` devuelve 200 con PostgreSQL disponible o 503 si falla la consulta. El volumen `postgres-data` conserva cuentas, mensajes y acuses. `docker compose down` detiene el entorno sin borrar ese volumen.

Compose publica la API en la interfaz local de la PC. Para un despliegue externo, publica las rutas necesarias mediante un proxy HTTPS. Cuando la web y la API usan orígenes distintos, configura `RESILIA_CORS_ORIGINS` con los orígenes exactos, separados por comas y sin ruta ni barra final. Después aplica el cambio con `docker compose up -d api`.

## Recibir reportes de Android por Bluetooth en Windows

Con la sesión y los permisos de dispositivos cercanos preparados, la persona solo pulsa SOS. El teléfono busca el Nodo sin pedir emparejamiento, PIN ni selección de equipo. La laptop necesita Bluetooth, el receptor de Windows y el Nodo local activo. Docker ejecuta la API y PostgreSQL.

### Preparación del equipo por TI

1. Prepara Docker y las cuentas. Instala las dependencias de `centro-comando-web` con `npm ci`. En Windows usa Python 3.14 con `cryptography` y Bluetooth clásico. El anuncio de proximidad también requiere BLE en modo periférico.
2. Desde `nodo-unmsm`, ejecuta `python windows/identidad.py` antes de compilar Android. Guarda la clave privada en el perfil de Windows, fuera del proyecto. Solo la dirección y el certificado público se escriben en `android/nodos.local`. La app usa las entradas de este archivo al compilar. Si cambia la identidad o el adaptador, actualiza el archivo y redistribuye el APK. Sin directorio siguen disponibles la API y Nearby entre celulares.
3. Ejecuta `.\windows\iniciar.ps1` con `-Entorno RUTA` y `-Proyecto NOMBRE` si corresponde. Mantén abierta la terminal. La web escucha en `http://127.0.0.1:5173/`. Para comprobar solo la API y las radios usa `python windows/receptor.py --puerto 8000 --verificar` con el puerto configurado.
4. Antes de la emergencia, inicia sesión con acceso al mismo Nodo y concede los permisos de dispositivos cercanos. En un laboratorio con la API en `http://127.0.0.1:PUERTO/`, usa `-PrepararTelefono` para instalar por USB y completar el primer acceso. Retira el cable.

### Comprobar la entrega

En un entorno aislado, usa un teléfono sin emparejar y con Bluetooth encendido. Desactiva wifi y datos, crea un SOS de prueba y comprueba el mismo identificador en **Mis envíos** y en el Centro de Comando. Repite con el receptor inicialmente apagado para comprobar el reintento al detectarlo. Comprueba que el reenvío conserva una sola ficha.

El anuncio BLE adelanta los reintentos. Android también busca el servicio por la dirección registrada si falta el anuncio. TLS 1.3 verifica el certificado antes de transmitir por RFCOMM. El permiso de entrega solo permite subir lotes y vence con la sesión. El receptor devuelve el resultado del Nodo después de que persista la transacción. La atención de Seguridad se registra por separado.

## Ejecutar sin Docker

```powershell
python -m pip install -r requirements.txt
python -m app.create_user usuario --role UNIVERSITY_USER
python -m uvicorn app.main:app --reload
```

Por defecto utiliza SQLite. Para PostgreSQL, exporta `RESILIA_DATABASE_URL` con una URL `postgresql+psycopg` antes de iniciar Uvicorn.

## Revocar sesiones a petición del titular

Si el titular solicita cerrar todas sus sesiones, por ejemplo por pérdida del teléfono, ejecuta `docker compose exec api python -m app.revoke_sessions usuario`. Sin Docker, usa `python -m app.revoke_sessions usuario`. El comando elimina los tokens de esa cuenta y conserva sus mensajes. El usuario puede iniciar sesión de nuevo.

## Cola hacia la central

La API guarda una fila de salida por UUID en la misma transacción que el mensaje y su recepción. El arranque recupera mensajes anteriores con recepciones, respetando estados ya registrados. Los reintentos conservan el mensaje y el menor salto registrado.

Define en `.env` `RESILIA_CENTRAL_URL` (HTTPS), `RESILIA_CENTRAL_TOKEN` y `RESILIA_CENTRAL_RECEIVER_ID` al enlazar el receptor central. La identidad central debe diferir de `RESILIA_NODE_ID`.

```powershell
docker compose --profile central-sync up -d --build
docker compose logs -f sync-central
```

También puedes ejecutar `python -m app.sync_central --once` con el mismo entorno de base de datos y central. Sin `--once`, el worker revisa la cola periódicamente.

- `PENDING` espera envío o reintento. Se reservan hasta 50 mensajes por lote durante 120 segundos y se libera la transacción antes de enviar.
- `DELIVERED` requiere un `ACK_CENTRAL` válido de la identidad configurada. Un lote parcial conserva pendientes los mensajes sin resultado válido.
- `REJECTED` guarda el motivo sin borrar el original. Los errores temporales conservan el pendiente y reintentan, con espera de hasta 300 segundos. Un envío puede repetirse tras una respuesta perdida, por lo que el receptor debe deduplicar.

[API del Nodo](../docs/backend/api-nodo.md) · [Formato de lote y acuses](../docs/protocols/contrato-integracion-v1.md#8-contrato-http-compartido-con-los-backends)

## Servidor externo

El receptor de `servidor-externo/` usa una base independiente. Arráncalo con las dependencias del Nodo y añade `nodo-unmsm/` a `PYTHONPATH`. Desde `servidor-externo/`, ejecuta `python -m uvicorn central:from_environment --factory --port 8001`. Para una imagen, ejecuta `docker build -f servidor-externo/Dockerfile -t resilia-central .` desde la raíz.

Configura `RESILIA_CENTRAL_DATABASE_URL`, `RESILIA_CENTRAL_RECEIVER_ID` y `RESILIA_CENTRAL_TOKEN` en la central. Usa una base propia y almacenamiento persistente. El valor de `RESILIA_CENTRAL_TOKEN` debe coincidir con el del worker del Nodo. El receptor confirma después de guardar y devuelve el mismo `ACK_CENTRAL` si recibe el UUID de nuevo.

Para permitir el envío directo de Android, configura además la misma `RESILIA_CENTRAL_MOBILE_KEY` en el Nodo y la central. Usa secretos independientes de al menos 32 bytes para la clave móvil y el token del worker. Publica la central por HTTPS. Android guarda cifrado un permiso de subida de siete días que solo sirve para reportes propios. La app sigue intentando la entrega al Nodo después de recibir un acuse de la central.

## Firma institucional

Configura `RESILIA_SIGNING_KEY_FILE` con la ruta privada de un PEM Ed25519. En Docker, monta el archivo como solo lectura y configura la ruta interna del contenedor. Los operadores pueden publicar con `POST /v1/notices`. Android recibe la clave pública al sincronizar por HTTPS y verifica avisos y comprobantes sin red. Al cambiar la clave del Nodo, las instalaciones renuevan su confianza en la próxima sincronización.

Activa `RESILIA_AUTHENTICATE_NEARBY=true` si los teléfonos del entorno usan la autenticación institucional. Cada instalación inscrita firma el desafío de Nearby con su clave de Android Keystore. La inscripción requiere conexión al Nodo una vez y el certificado permanece válido offline hasta que cambie la clave institucional de confianza. Para el piloto, inscribe cada teléfono antes de cortar la red.

## Pruebas

```powershell
python -m pip install -r requirements-dev.txt
python -m pytest -q
```

Para repetir las pruebas compatibles en PostgreSQL, configura `RESILIA_TEST_DATABASE_URL` con una base exclusiva cuyo nombre comience con `resilia_test_`. La suite crea y elimina sus tablas.
