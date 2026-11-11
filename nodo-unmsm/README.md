# Login del Nodo RESILIA UNMSM

El nodo autentica cuentas de la app móvil con usuario y contraseña. Las cuentas se crean por consola; no hay registro público. Las contraseñas se almacenan con Argon2 y los tokens de sesión se guardan únicamente como huellas SHA-256. Las sesiones vencen a los 60 minutos; cerrar sesión las revoca.

## Ejecutar

Desde esta carpeta:

1. Instalar dependencias: python -m pip install -r requirements.txt
2. Configurar RESILIA_DATABASE_URL. Para desarrollo puede omitirse y se usará SQLite local. Para PostgreSQL usar postgresql+psycopg://usuario:clave@host/base.
3. Crear una cuenta: python -m app.create_user usuario --role UNIVERSITY_USER
4. Iniciar el servicio: uvicorn app.main:app --reload

En desarrollo, inicie el nodo en el equipo y ejecute `adb reverse tcp:8000 tcp:8000` con el emulador o con un dispositivo conectado por USB antes de abrir la app. La compilación debug usa `http://127.0.0.1:8000/`. Para conectarse a un nodo real, configure la propiedad Gradle `resiliaAuthBaseUrl` con su URL HTTPS. No incluya claves ni contraseñas en el repositorio.

## Contrato

- POST /v1/auth/login con {"username":"...","password":"..."} devuelve access_token, token_type, expires_in y user (id, username, role).
- GET /v1/auth/me con Authorization: Bearer <token> devuelve el usuario autenticado.
- POST /v1/auth/logout con Authorization: Bearer <token> revoca la sesión.

Las cuentas inactivas, los usuarios inexistentes y las contraseñas erróneas reciben el mismo error de acceso. Después de cinco intentos fallidos por usuario en quince minutos, el servicio devuelve HTTP 429. Los permisos por rol se comprueban en el servidor mediante require_roles cuando se agreguen rutas protegidas.
