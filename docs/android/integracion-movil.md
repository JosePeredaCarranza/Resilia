# Integración móvil

Entrega del 20 de noviembre de 2026, [Issue #49](https://github.com/JosePeredaCarranza/Resilia/issues/49). Integra las pantallas existentes sin cambiar sus recursos, distribución ni reparto. Los textos de confirmación y trazabilidad reflejan persistencia/recepciones reales.

## Funcionamiento conectado

- SOS y Check-in usan CreateLocalMessageUseCase con la cuenta restaurada y guardan primero en Room. Sin GPS no se inventan coordenadas. Inicio, Mis envíos y Perfil observan los registros reales.
- MainActivity conecta sus ViewModels y bindings. El detalle abre el UUID pulsado. Datos sin conexión muestra almacenamiento de mensajes, preferencias y fecha de la última consulta HTTP exitosa, conservada tras reiniciar.
- RoomMessageStore une motor P2P y Room. Cada enlace procesa sus propias tramas en orden. Un fallo o silencio en la negociación reintenta pares aún visibles con espera creciente. La malla anuncia mensajes nuevos al detectar cambios en Room, solicita faltantes desde la primera página de inventario y vuelve a conciliar los pendientes cada 10 segundos.
- Un salto se incrementa una vez al recibir desde otro Android. Por HTTP se conserva. El mensaje original y la firma no se alteran durante el relevo.
- Hash y firma emplean una sola canonicalización RFC 8785. Ed25519 usa Tink para admitir el mínimo Android 10; una firma válida exige además permisos explícitos de clave para presentar avisos/comprobantes como institucionales.
- HttpSynchronizer envía lotes al nodo, recupera acuses propios y descarga avisos. Cursor, reintentos y resultados sobreviven al proceso. No requiere Internet validado para intentar llegar a un nodo LAN.
- WorkManager agenda cambios de red, mensajes nuevos y una tarea periódica de respaldo. Un fallo de envío guarda en Room cuándo puede reintentarse. La app programa trabajo para el pendiente más próximo, incluso si se ejecutó una sincronización antes de esa hora. Android decide cuándo ejecutar el trabajo.
- Con la app visible o el servicio de malla activo, la app mantiene una consulta de alertas comunitarias de hasta cinco segundos y aumenta la espera ante errores. Las alertas recibidas por el Nodo y por Nearby se notifican una sola vez por identificador y cuenta. Al abrir una notificación de un resumen del Nodo se muestra **Alertas cercanas**.

Las preferencias controlan descarga de avisos y retransmisión de las categorías recibidas. No borran mensajes guardados ni impiden crear/enviar un SOS propio. Desactivar avisos conserva su cursor para recuperarlos al volver a habilitarlos. La cifra de espacio corresponde al contenido serializado, no al tamaño total de SQLite, APK o cachés; el cupo de 80 MB es la referencia RNF existente, no una cuota física implementada.

## Segundo plano y sesión

MeshService es un servicio foreground connectedDevice, con notificación persistente del sistema y acceso a RESILIA. Comienza desde la actividad al disponer de sesión y permisos; conserva Nearby al ocultar la app. Se solicita notificación en Android 13+ y permisos de dispositivos cercanos según versión.

El servicio termina al cerrar sesión. BOOT_COMPLETED intenta restablecerlo después del desbloqueo si hay cuenta local y permisos. La sesión sigue indefinida: ningún fallo HTTP, tiempo o inactividad la elimina. No existe garantía de funcionamiento si el usuario fuerza la detención, retira permisos, desactiva radios o el sistema/fabricante interrumpe el proceso.

HTTP usa WorkManager por separado, sin convertirlo en un servicio foreground dataSync. El transporte Nearby conserva la aceptación automática del módulo existente: la autenticación segura del par sigue pendiente de la política del contrato y de pruebas físicas.

## Persistencia y actualización

La migración Room 1→2 conserva mensajes y todos los eventos, recalcula hashes con JCS y añade verificación, pendientes P2P, reintentos HTTP y cursores. No usa recreación destructiva.

La migración 2→3 agrega el almacenamiento de alertas comunitarias por cuenta y destino. Los paquetes originales y acuses mantienen su almacenamiento y reglas.

La versión anterior mezclaba creación/recepción con ACK_PEER. Sus eventos se conservan como LEGACY_ACK_PEER y el contador de pares se reinicia a cero; se vuelve a incrementar solo ante un acuse confirmado. ACK_NODE/ACK_CENTRAL existentes se conservan independientes.

Los eventos nuevos son idempotentes por mensaje/alcance/receptor. Registrar un acuse y cambiar su indicador ocurre en la misma transacción; un error revierte ambos. Un ACK_PEER requiere un envío pendiente y elimina ese pendiente de forma atómica.

## Provisión de confianza

No se incluyen claves institucionales ficticias. FileTrustedKeyStore espera una lista JSON privada en noBackupFilesDir/trusted-keys.json, provisionada por el mecanismo autorizado de R2. Cada entrada contiene keyId, rawPublicKeyBase64Url (32 bytes Ed25519, Base64URL), issuerRole, allowedTypes, allowedReceiptScopes y revoked.

La lista no descarga ni confía automáticamente en claves de Nearby/HTTP. Una clave ausente, revocada, duplicada o un archivo inválido deja el mensaje no verificado. allowedTypes y allowedReceiptScopes son permisos explícitos; issuerRole por sí solo no concede autoridad. Reiniciar la app vuelve a verificar el contenido guardado con la provisión actual antes de iniciar la malla.

Un DELIVERY_RECEIPT solo actualiza acuses si la firma y su permiso de alcance fueron autorizados. La consulta HTTP de estado propio no se propaga como comprobante firmado. Faltan el proceso operativo de provisión y los emisores R2 reales.

## Pruebas

Desde android/, con Android SDK y JDK de Android Studio:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
.\gradlew.bat :app:connectedDebugAndroidTest
```

MobileMigrationTest verifica una base v1 real; MobilePersistenceTest verifica reapertura y rollback/idempotencia de acuses; MobileHttpSyncTest comprueba HTTP y cursor transaccional; RoomMeshIntegrationTest prueba A→B→C con Room real y un transporte controlado. Las pruebas de pantallas conservan el diseño existente. Ese transporte controlado no acredita funcionamiento físico de Nearby.

### Demostración sin teléfonos

Arranca un Nodo de pruebas con un proyecto Compose y un volumen propios. En PowerShell, desde `nodo-unmsm/`:

```powershell
if (-not $env:POSTGRES_PASSWORD) {
    $env:POSTGRES_PASSWORD = [guid]::NewGuid().ToString('N')
}
$env:RESILIA_HTTP_PORT = '18651'
$env:RESILIA_CORS_ORIGINS = 'http://127.0.0.1:18652'
docker compose -p resilia-qa --env-file .env.example up -d --build --wait db api
Invoke-RestMethod http://127.0.0.1:18651/salud
docker compose -p resilia-qa --env-file .env.example exec api python -m app.create_user android-prueba --role UNIVERSITY_USER
docker compose -p resilia-qa --env-file .env.example exec api python -m app.create_user operador-prueba --role OPERATOR
```

Inicia un emulador de pruebas limpio en Android Studio. En `android/`, identifica su número con `adb devices` y sustituye el ejemplo si corresponde. `10.0.2.2` permite llegar del emulador al puerto local de la PC.

```powershell
$emulador = 'emulator-5554'
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest '-PresiliaAuthBaseUrl=http://10.0.2.2:18651/'
adb -s $emulador install -r app/build/outputs/apk/debug/resilia.apk
adb -s $emulador install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s $emulador shell am instrument -w -r -e class com.resilia.app.data.RoomMeshIntegrationTest com.resilia.app.test/androidx.test.runner.AndroidJUnitRunner
adb -s $emulador shell am instrument -w -r -e class com.resilia.app.ui.MobileNodeFlowTest -e nodeIntegration true -e offlineFirst true -e nodeTestUsername android-prueba -e nodeTestPassword CLAVE_FICTICIA com.resilia.app.test/androidx.test.runner.AndroidJUnitRunner
```

La prueba de integración crea un SOS, un check-in y un reporte de peligro. Con `offlineFirst`, el emulador los guarda sin red, recupera la conectividad y comprueba sus `ACK_NODE`. También comprueba el servicio de malla al ocultar la actividad. Usa la contraseña ficticia de la cuenta de pruebas, pues los argumentos quedan visibles en la consola.

Para verificar el cierre y la reapertura sin conexión, ejecuta la segunda fase después de que pase la primera.

```powershell
adb -s $emulador shell svc wifi disable
adb -s $emulador shell svc data disable
adb -s $emulador shell am force-stop com.resilia.app
adb -s $emulador shell am instrument -w -r -e class com.resilia.app.ui.MobileNodeFlowTest -e nodeIntegration true -e phase resume com.resilia.app.test/androidx.test.runner.AndroidJUnitRunner
adb -s $emulador shell svc wifi enable
adb -s $emulador shell svc data enable
```

En otra consola, desde `centro-comando-web/`, inicia la web con el mismo Nodo.

```powershell
npm.cmd ci
$env:VITE_API_URL = 'http://127.0.0.1:18651'
npm.cmd run dev -- --host 127.0.0.1 --port 18652 --strictPort
```

Abre `http://127.0.0.1:18652/` con `operador-prueba`. Selecciona cada reporte en la bandeja y revisa su UUID y acuse. El mapa usa el contorno local del catálogo del campus. **Modo Demo** permite comprobar la selección de marcadores sin red desde una pestaña ya cargada. Al terminar, detén Vite y ejecuta `docker compose -p resilia-qa --env-file .env.example down` desde la consola de `nodo-unmsm/`.

Evidencia de esta entrega: 243 pruebas backend con SQLite/PostgreSQL; 113 pruebas JVM; 21 instrumentadas del paquete ordinario; Android Lint sin errores (52 advertencias de mantenimiento); las dos fases contra FastAPI/PostgreSQL real pasaron por separado en el emulador Android 17. Gradle excluye MobileNodeFlowTest del paquete ordinario mediante notClass; se ejecuta por separado con adb y los argumentos del nodo QA.

## Entrega a un móvil sin pares conectados

`CommunityAlertFlowTest` ejecuta el escenario contra el Nodo aislado. Crea las cuentas universitarias ficticias `aislado-qa` y `relevo-qa` con una contraseña de prueba común. Usa un emulador limpio y el mismo APK de pruebas de la demostración local.

```powershell
adb -s $emulador shell am instrument -w -r -e communityIntegration true -e testPassword CLAVE_FICTICIA -e class com.resilia.app.ui.CommunityAlertFlowTest com.resilia.app.test/androidx.test.runner.AndroidJUnitRunner
```

Con cero pares conectados, el emulador presentó la alerta en **Alertas cercanas** aproximadamente cuatro segundos después de que el Nodo devolvió `ACK_NODE`. La contingencia se comprobó con PostgreSQL aislado. Volver a subir el reporte y entregar después el paquete original a Room produjo una sola tarjeta. Las pruebas del motor también cubren una página prioritaria recibida antes de que termine el inventario y un enlace atascado mientras otro sigue enviando.

## Pendientes para cierre

- Nearby en dos/tres teléfonos físicos: descubrimiento, permisos, relevo, recuperación, pantalla apagada, reinicio del dispositivo, consumo y restricciones del fabricante.
- R1: central real. R2: claves, política de pares y DELIVERY_RECEIPT firmado. Los fixtures de pruebas no son esos servicios.
- La entrega de [Inicio y Perfil](inicio-perfil.md#actualización-de-los-flujos-móviles-53) documenta el formulario de incidentes y los ajustes añadidos después de esta integración.
- Retención/cuota física, relojes incorrectos, pruebas de carga/consumo, despliegue y aprobación de otro integrante antes de integrar el PR.

Referencias: [servicios foreground](https://developer.android.com/develop/background-work/services/fgs/service-types), [estado de red y VALIDATED](https://developer.android.com/develop/connectivity/network-ops/reading-network-state), [WorkManager](https://developer.android.com/jetpack/androidx/releases/work), [Tink](https://github.com/tink-crypto/tink-java/releases).
