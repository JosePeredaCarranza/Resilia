# Sesión y cliente HTTP de la web

Entrega J3 de José Pereda, [Issue #42](https://github.com/JosePeredaCarranza/Resilia/issues/42). Implementa servicios TypeScript para que los responsables de interfaz conecten sus pantallas. No cambia `App.tsx`, sus componentes, su diseño ni el cliente anterior de simulación.

## Preparación

Usar Node 24.18 o posterior de la serie 24 para el ejecutor de pruebas TypeScript integrado. Desde `centro-comando-web/`, ejecutar `npm ci`. No se añaden dependencias de ejecución ni un framework de pruebas.

Copiar `.env.example` a `.env.local` y configurar `VITE_API_URL` con la URL del Nodo UNMSM. Vite incorpora esa URL a la web al compilar. No colocar tokens ni contraseñas en variables `VITE_*`. La URL admite HTTP(S), un prefijo de ruta si el despliegue lo usa y una barra final opcional; rechaza credenciales, consulta y fragmento. El mismo nodo debe tener configurado el origen web en [CORS](../../nodo-unmsm/README.md#acceso-desde-el-navegador--cors).

Los servicios de cuenta funcionan con las rutas de autenticación ya integradas. Las consultas de reportes necesitan también la API J2 del [PR #41](https://github.com/JosePeredaCarranza/Resilia/pull/41). No se utiliza `/v1/sync/updates` como listado administrativo.

## Entrada para los componentes

Crear una sola instancia por ejecución de la web y compartirla entre sus consumidores:

```ts
import { createBrowserServices } from './services/browser-services';

export const services = createBrowserServices();
```

El módulo no inicia peticiones al importarlo. La interfaz decide cuándo restaurar, autenticar o consultar:

```ts
const savedSession = services.auth.restore(); // Lectura local; no necesita red.
const session = await services.auth.login(username, password);
const updatedSession = await services.auth.refreshAccount();

const reports = await services.reports.list({ type: 'SOS', limit: 20 });
const nextPage = reports.next_cursor === null ? null
  : await services.reports.list({ type: 'SOS', limit: 20, cursor: reports.next_cursor });
const totals = await services.reports.summary({ type: 'SOS' });
```

El componente mantiene su propio estado visual y captura los errores. No llamar a `refreshAccount()` como condición para aceptar la restauración local: una pérdida de conectividad no invalida los datos ya guardados. Si se decide actualizar el perfil desde el servidor, hacerlo como operación separada. La restauración local de identidad no instala una PWA ni permite cargar por sí sola los archivos de la web sin red.

`services.reports.detail(id)` y `services.reports.receptions(id, { limit, cursor })` completan la lectura. Todas las consultas toman el token guardado en el momento de enviar la petición. Sin sesión no se envía la solicitud protegida. La fecha, el UUID y la forma de las respuestas se validan antes de entregarlas al consumidor; esa validación estructural no verifica firmas criptográficas.

## Política de sesión

El backend devuelve `expires_in: null`. No se programa un cierre por tiempo, inactividad o desconexión. El cliente también reconoce la respuesta anterior con duración positiva, sin calcular un vencimiento local; la API sigue siendo la autoridad sobre la validez de su token.

Se persisten únicamente el token Bearer, tipo/duración informados y los datos mínimos de cuenta (`id`, `username`, `role`), más las revocaciones pendientes. No se guarda la contraseña. El registro se escribe mediante una única operación de `localStorage`, con versión de formato y clave vinculada a la URL normalizada del nodo. Cambiar de nodo no reutiliza una sesión de otro destino. La sesión se puede recuperar al recrear los servicios o volver a abrir el navegador en el mismo origen y perfil.

El almacenamiento web es accesible al JavaScript de ese origen; no equivale al cifrado con Android Keystore. Borrar los datos del sitio, usar otro perfil o las restricciones del modo privado pueden impedir la persistencia. Un error de lectura, formato o escritura se comunica como `storage`, sin borrar automáticamente el contenido ni aceptar un login que no haya podido guardarse.

Un 401 de una consulta se comunica como `unauthenticated` y no borra la copia local. El consumidor debe distinguir que la API rechazó la petición de una falta de Internet; no afirmar que una operación se confirmó ni inventar una sesión nueva.

## Cierre local y revocación

```ts
services.auth.logout(); // Síncrono: guardar cierre local antes de cambiar la vista.
// Si la llamada anterior terminó bien, la interfaz puede retirar su sesión visual.

const allRevoked = await services.auth.flushPendingRevocations(); // Comprobación opcional.
```

El cierre almacena juntos `session: null` y el token pendiente de revocar; no espera al nodo. Si esa escritura falla, lanza `storage` y conserva la sesión anterior. Al iniciar sesión o cerrarla, el servicio intenta enviar las revocaciones guardadas. Las llamadas simultáneas de reintento comparten la misma ejecución. Una respuesta 204 elimina el pendiente; un fallo de red, timeout, 401 u otro error HTTP conserva la cola.

Para reintentar también al iniciar la web y recibir el evento `online` del navegador:

```ts
const stopRetries = services.startRevocationRetries(handleBackgroundError);
// Al desmontar el contenedor que inició el servicio:
stopRetries();
```

`handleBackgroundError` recibe errores inesperados de almacenamiento/configuración. `online` es solo una señal para intentar; no asegura que el nodo sea alcanzable. Tras un cierre offline, el token remoto continúa válido hasta que el nodo confirme su revocación. La cola pertenece al almacenamiento de ese sitio y nodo; borrarlo elimina también sus pendientes.

Los servicios impiden logins simultáneos en su instancia. Un cierre mientras llega una respuesta de login impide que esa respuesta reabra la sesión. Una respuesta tardía de cuenta o de revocación no sobrescribe un login posterior. Las lecturas consultan siempre el almacenamiento actual; la interfaz debe volver a leerlo si necesita reflejar un cambio realizado desde otra pestaña. No se ofrece una transacción distribuida de acciones simultáneas entre pestañas.

## Permisos y errores

`canReadReports(session?.user ?? null)` es una ayuda de presentación para `OPERATOR` y `ADMIN`; no concede autorización. El servidor comprueba cada solicitud y puede rechazar un permiso que haya cambiado desde la última actualización de cuenta. El cliente no agrega estados de atención, ubicaciones, `ACK_CENTRAL` ni autenticidad positiva que la API no haya proporcionado. Conserva separados los DTO administrativos y los paquetes P2P.

`ApiError` expone `code`, `message` y, si existe respuesta HTTP, `status`:

| Código | Tratamiento |
|---|---|
| `credentials` | HTTP 401 durante login: usuario o contraseña incorrectos. |
| `unauthenticated` | Falta token o la API rechaza la sesión de una solicitud protegida. |
| `forbidden` | HTTP 403: la cuenta no tiene permiso. |
| `rate_limit` | HTTP 429: demasiados intentos. |
| `validation`, `not_found` | Parámetros inválidos o recurso inexistente. |
| `network`, `timeout` | No se pudo comunicar con el nodo o agotó el tiempo de espera. |
| `server`, `http` | Respuesta de error del servidor u otro estado HTTP. |
| `invalid_response` | JSON o datos de respuesta incompatibles con el contrato. |
| `storage`, `configuration`, `busy` | Almacenamiento, URL/timeout inválidos o login ya en curso. |

La cancelación solicitada por el consumidor conserva el motivo de su `AbortSignal`; no se transforma en desconexión. Los métodos asíncronos de consultas rechazan su promesa también ante un UUID local inválido. El cliente tiene un timeout de 10 segundos, omite cookies, evita caché y rechaza redirecciones; todas las solicitudes permanecen bajo la URL y el prefijo del nodo configurado.

## Organización y pruebas

- `src/services/auth/`: modelos mínimos de cuenta, almacenamiento y reglas de sesión.
- `src/services/http/`: envío HTTP, clasificación de errores y validadores básicos.
- `src/services/reports/`: modelos, validación y consultas del contrato J2.
- `create-services.ts`: composición con dependencias explícitas para pruebas y otros entornos.
- `browser-services.ts`: acceso al almacenamiento del navegador y registro opcional de reintentos.

Ejecutar `npm test`, `npm run check:services` y `npm run build`. Las pruebas unitarias usan almacenamiento controlado y `fetch` sustituido para reproducir fallos y carreras; no se presentan como una prueba de las pantallas.

`npm run test:integration` inicia FastAPI real en un puerto efímero de localhost, crea una base SQLite temporal con cuentas ficticias y la retira al terminar. Requiere Python con las dependencias de `nodo-unmsm/requirements-dev.txt` instaladas. Por defecto usa el backend del mismo checkout; antes de integrar #41, configurar `RESILIA_NODE_PATH` con el directorio `nodo-unmsm` de esa rama. `RESILIA_PYTHON` permite indicar el ejecutable de Python. No usa una base existente del equipo.

El lint global se ejecuta por separado. El error previo de `App.tsx` descrito como ROM-04 en el plan sigue a cargo de Romeo; `check:services` verifica estrictamente el alcance nuevo, sin desactivar reglas globales. La conexión de estos servicios a login, navegación y panel requiere las interfaces ya asignadas; este PR entrega los servicios y no declara esa conexión realizada.
