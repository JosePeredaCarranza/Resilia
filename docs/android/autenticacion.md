# Autenticación móvil

La app utiliza `AuthClient` para enviar usuario y contraseña a `POST /v1/auth/login`. Una respuesta HTTP satisfactoria solo habilita la sesión cuando contiene los campos requeridos, un token no vacío de tipo Bearer, duración positiva e identificador, nombre y rol de usuario no vacíos.

## Respuestas inválidas — JOS-01

El cliente convierte JSON malformado, campos faltantes o valores de sesión inválidos en `InvalidLoginResponseException`. No incluye la respuesta ni las credenciales en el mensaje de error.

El ViewModel utiliza el mensaje existente «No se pudo iniciar sesión», conserva la sesión sin autenticar y finaliza la carga. Los errores HTTP mantienen su código: 401 conserva el mensaje de credenciales inválidas y 429 el de límite de intentos. Un fallo de IO mantiene el mensaje de conexión. Las cancelaciones se propagan y no se presentan como errores de autenticación.

La corrección conserva la interfaz, los recursos y la navegación. La persistencia de sesión entre reinicios y la política de acceso offline siguen siendo tareas independientes del plan.

## Verificación

Desde `android/`:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

`AuthClientTest` utiliza un servidor HTTP de prueba para comprobar respuestas válidas, campos adicionales, cuerpos inválidos o vacíos, valores de sesión incorrectos, errores HTTP y desconexiones. `LoginViewModelTest` comprueba los mensajes, el fin de la carga, la ausencia de una sesión falsa, las cancelaciones y los toques repetidos.
