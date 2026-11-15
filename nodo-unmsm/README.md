# Nodo RESILIA UNMSM

El nodo ejecuta la API FastAPI y autentica cuentas de la app móvil con usuario y contraseña. Las cuentas se crean por consola. Las contraseñas se almacenan con Argon2 y los tokens de sesión se guardan como huellas SHA-256. Las sesiones vencen a los 60 minutos y se pueden revocar al cerrar sesión.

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

## Pruebas

Ejecutar `python -m pip install -r requirements-dev.txt` y `python -m pytest -q` desde esta carpeta.
