# Integración móvil

Entrega del 20 de noviembre de 2026, [Issue #49](https://github.com/JosePeredaCarranza/Resilia/issues/49). Integra las pantallas existentes sin cambiar sus recursos, distribución ni reparto. Los textos de confirmación y trazabilidad reflejan persistencia/recepciones reales.

## Funcionamiento conectado

- SOS y Check-in usan CreateLocalMessageUseCase con la cuenta restaurada y guardan primero en Room. Sin GPS no se inventan coordenadas. Inicio, Mis envíos y Perfil observan los registros reales.
- MainActivity conecta sus ViewModels y bindings. El detalle abre el UUID pulsado. Datos sin conexión muestra almacenamiento de mensajes, preferencias y fecha de la última consulta HTTP exitosa, conservada tras reiniciar.
- RoomMessageStore une motor P2P y Room; NearbyEngineTransport y MeshCoordinator unen motor y Nearby. Los mensajes nuevos se anuncian también en conexiones existentes y se reintentan acuses pendientes.
- Un salto se incrementa una vez al recibir desde otro Android. Por HTTP se conserva. El mensaje original y la firma no se alteran durante el relevo.
- Hash y firma emplean una sola canonicalización RFC 8785. Ed25519 usa Tink para admitir el mínimo Android 10; una firma válida exige además permisos explícitos de clave para presentar avisos/comprobantes como institucionales.
- HttpSynchronizer envía lotes al nodo, recupera acuses propios y descarga avisos. Cursor, reintentos y resultados sobreviven al proceso. No requiere Internet validado para intentar llegar a un nodo LAN.
- WorkManager agenda consulta inicial, cambios de red, mensajes nuevos y una tarea periódica de 15 minutos. Android decide el momento efectivo; no es una promesa de entrega cada 15 minutos. Sin ruta al nodo se conservan los pendientes. Abrir una sesión, recuperar una red o pulsar Sincronizar ahora adelanta el reintento de fallos temporales, respetando los rechazos por destino.

Las preferencias controlan descarga de avisos y retransmisión de las categorías recibidas. No borran mensajes guardados ni impiden crear/enviar un SOS propio. Desactivar avisos conserva su cursor para recuperarlos al volver a habilitarlos. La cifra de espacio corresponde al contenido serializado, no al tamaño total de SQLite, APK o cachés; el cupo de 80 MB es la referencia RNF existente, no una cuota física implementada.

## Segundo plano y sesión

MeshService es un servicio foreground connectedDevice, con notificación persistente del sistema y acceso a RESILIA. Comienza desde la actividad al disponer de sesión y permisos; conserva Nearby al ocultar la app. Se solicita notificación en Android 13+ y permisos de dispositivos cercanos según versión.

El servicio termina al cerrar sesión. BOOT_COMPLETED intenta restablecerlo después del desbloqueo si hay cuenta local y permisos. La sesión sigue indefinida: ningún fallo HTTP, tiempo o inactividad la elimina. No existe garantía de funcionamiento si el usuario fuerza la detención, retira permisos, desactiva radios o el sistema/fabricante interrumpe el proceso.

HTTP usa WorkManager por separado, sin convertirlo en un servicio foreground dataSync. El transporte Nearby conserva la aceptación automática del módulo existente: la autenticación segura del par sigue pendiente de la política del contrato y de pruebas físicas.

## Persistencia y actualización

La migración Room 1→2 conserva mensajes y todos los eventos, recalcula hashes con JCS y añade verificación, pendientes P2P, reintentos HTTP y cursores. No usa recreación destructiva.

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

MobileNodeFlowTest es una prueba opcional contra un nodo real. Usar una cuenta y un emulador exclusivos de pruebas. Instalar ambos APK y configurar resiliaAuthBaseUrl (o adb reverse del puerto 8000 del emulador hacia el nodo de QA). Ejecutar:

```powershell
adb -s <emulador-qa> shell am instrument -w -r -e class com.resilia.app.ui.MobileNodeFlowTest -e nodeIntegration true -e nodeTestUsername <cuenta-qa> -e nodeTestPassword <clave-qa> com.resilia.app.test/androidx.test.runner.AndroidJUnitRunner
```

La prueba crea SOS/Check-in, espera sus ACK_NODE reales y comprueba servicio foreground al ocultar la actividad. Detener solo el nodo QA y repetir con -e phase resume (sin usuario/clave) comprueba restauración del proceso offline, mensajes conservados y cierre local voluntario. Los argumentos de prueba son visibles en la consola: emplear exclusivamente credenciales ficticias desechables.

Evidencia de esta entrega: 243 pruebas backend con SQLite/PostgreSQL; 113 pruebas JVM; 21 instrumentadas del paquete ordinario; Android Lint sin errores (52 advertencias de mantenimiento); las dos fases contra FastAPI/PostgreSQL real pasaron por separado en el emulador Android 17. Gradle excluye MobileNodeFlowTest del paquete ordinario mediante notClass; se ejecuta por separado con adb y los argumentos del nodo QA.

## Pendientes para cierre

- Nearby en dos/tres teléfonos físicos: descubrimiento, permisos, relevo, recuperación, pantalla apagada, reinicio del dispositivo, consumo y restricciones del fabricante.
- R1: central real. R2: claves, política de pares y DELIVERY_RECEIPT firmado. Los fixtures de pruebas no son esos servicios.
- Las acciones sin pantalla implementada en main (por ejemplo Reportar peligro, configuración y datos personales) no adquieren una interfaz inventada en esta entrega. Su caso de creación de incidente ya existe, pero su pantalla debe conectarse al diseño correspondiente.
- Retención/cuota física, relojes incorrectos, pruebas de carga/consumo, despliegue y aprobación de otro integrante antes de integrar el PR.

Referencias: [servicios foreground](https://developer.android.com/develop/background-work/services/fgs/service-types), [estado de red y VALIDATED](https://developer.android.com/develop/connectivity/network-ops/reading-network-state), [WorkManager](https://developer.android.com/jetpack/androidx/releases/work), [Tink](https://github.com/tink-crypto/tink-java/releases).
