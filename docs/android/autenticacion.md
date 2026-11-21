# Autenticación móvil

La app utiliza `AuthClient` para enviar usuario y contraseña a `POST /v1/auth/login`. Una respuesta HTTP satisfactoria solo habilita la sesión cuando contiene los campos requeridos, un token no vacío de tipo Bearer e identificador, nombre y rol de usuario no vacíos. El nodo devuelve `expires_in: null` para indicar que la sesión no caduca. Por compatibilidad se aceptan respuestas anteriores con duración positiva, pero Android no aplica un temporizador de cierre local.

## Sesión persistente y acceso offline — J1

Después de iniciar sesión con esta versión, `SessionRepository` la guarda antes de habilitar Inicio. `AndroidSessionStore` cifra el token y los datos mínimos de cuenta con AES-GCM usando una clave de Android Keystore. La contraseña no se guarda.

El archivo se escribe de forma atómica en `noBackupFilesDir`, excluido del backup. Reiniciar el proceso de la app o el teléfono conserva la sesión en el mismo dispositivo. La restauración consulta únicamente el almacenamiento local: no llama a `/me` ni espera Internet o al nodo. El arranque nativo permanece visible durante esa lectura local y no se añade una pantalla intermedia.

No hay cierres automáticos por tiempo, inactividad o cambios de conectividad. Un fallo de red no elimina las credenciales locales. Si el archivo no puede descifrarse o sus datos son inválidos, se informa del problema sin borrar el archivo ni aceptar una identidad falsa.

La clave no se exporta ni se incluye en el archivo. El token no se traslada mediante copias de seguridad a otro teléfono; iniciar sesión en un equipo nuevo es una operación independiente.

## Cierre voluntario desde Perfil

La acción **Cerrar sesión**, incorporada a Perfil por solicitud de José, borra la sesión activa local sin esperar una respuesta de red. Los reportes y comprobantes de Room se conservan.

La revocación del token anterior queda en una cola cifrada en el mismo archivo. Se intenta al cerrar sesión y se reintenta al iniciar la app, recuperar conectividad o completar un nuevo login. Solo una respuesta satisfactoria retira el pendiente; los errores HTTP o de conexión lo conservan. El cierre del nodo es idempotente y devuelve 204 también si el token ya había sido revocado. La cola nunca elimina la sesión de un login posterior.

El backend conserva `POST /v1/auth/logout` y ofrece una [herramienta manual por pérdida del teléfono](../../nodo-unmsm/README.md#sesiones-y-revocación-manual). Una revocación impide usar el token en las API protegidas. No hay una consulta remota obligatoria al abrir la aplicación ni una tarea periódica que cierre las sesiones locales.

## Mi identificador y Mis datos

El nodo asigna un código único `RSL-…` la primera vez que la cuenta inicia sesión con el nuevo esquema. El código se conserva en los siguientes inicios de sesión y es independiente del UUID de la cuenta. `POST /v1/auth/login` y `GET /v1/auth/me` devuelven `public_identifier`, `display_name` y `phone` junto con los campos existentes. El nombre inicial se toma del usuario de la cuenta y el teléfono puede estar vacío.

En Perfil, **Mi identificador** genera un QR con el código público. **Copiar ID** y **Compartir** entregan solo ese código. **Mis datos** muestra el nombre y el teléfono recibidos en la sesión. **Guardar cambios** usa `PUT /v1/auth/me` con el token Bearer y un cuerpo `{"display_name": "...", "phone": null}`. La app actualiza la sesión cifrada tras la confirmación del nodo. Los datos confirmados se pueden consultar sin conexión y para editar se necesita acceso al nodo.

El nodo agrega los campos al arrancar sobre una base existente. Al abrir una de las pantallas con una sesión anterior al cambio, la app intenta completar el perfil mediante `GET /v1/auth/me`. Las preferencias locales del formulario anterior se conservan en el dispositivo y los valores del nuevo formulario proceden de la cuenta del nodo.

## Respuestas inválidas — JOS-01

El cliente convierte JSON malformado, campos faltantes o valores de sesión inválidos en `InvalidLoginResponseException`. No incluye la respuesta ni las credenciales en el mensaje de error.

El ViewModel utiliza el mensaje existente «No se pudo iniciar sesión», conserva la sesión sin autenticar y finaliza la carga. Los errores HTTP mantienen su código: 401 conserva el mensaje de credenciales inválidas y 429 el de límite de intentos. Un fallo de IO mantiene el mensaje de conexión. Las cancelaciones se propagan y no se presentan como errores de autenticación.

Se conserva la interfaz y sus recursos, con la única incorporación de la acción de cierre solicitada en Perfil.

## Verificación

Desde `android/`:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest
.\gradlew.bat :app:connectedDebugAndroidTest
```

`AuthClientTest` utiliza un servidor HTTP de prueba para comprobar respuestas válidas, duración nula, campos adicionales, cuerpos inválidos o vacíos, valores de sesión incorrectos, errores HTTP, desconexiones y cierre con Bearer. `LoginViewModelTest` y `SessionRepositoryTest` comprueban restauración sin red, cierre voluntario, errores, cancelaciones y conservación de los pendientes tras un nuevo login.

`EncryptedSessionStoreTest` utiliza archivos y alias de clave exclusivos de la prueba: comprueba cifrado real, reapertura del archivo, restauración sin nodo, persistencia del cierre y rechazo de datos alterados. `ProfileLogoutTest` comprueba la acción de Perfil. `HomeFlowTest` conserva la prueba de login, navegación y mensajes reales de Room, y elimina únicamente su sesión de prueba y sus registros.

## Referencias de plataforma

- [Android Keystore](https://developer.android.com/privacy-and-security/keystore).
- [Archivos excluidos de Auto Backup](https://developer.android.com/identity/data/autobackup#Files).
