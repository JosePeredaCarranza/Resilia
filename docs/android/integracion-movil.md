# Android e integración móvil

## Compilar y conectar

Abre `android/` en Android Studio. Usa el JDK configurado por el IDE y deja que Gradle sincronice el proyecto. Para compilar desde PowerShell en esa carpeta:

```powershell
.\gradlew.bat :app:assembleDebug "-PresiliaAuthBaseUrl=https://tu-nodo/"
```

El APK queda en `app/build/outputs/apk/debug/resilia.apk`. Usa la dirección HTTPS de tu instalación para teléfonos. En el emulador, `http://10.0.2.2:8000/` apunta al puerto 8000 de la PC. Sustituye el puerto si cambiaste `RESILIA_HTTP_PORT`. Para USB con `http://127.0.0.1:8000/`, configura `adb reverse tcp:8000 tcp:8000`. Consulta [cómo levantar el Nodo](../../nodo-unmsm/README.md#ejecutar-con-docker).

## Qué hace la app

| Flujo | Implementación |
|---|---|
| Acceso y Perfil | El primer login requiere llegar al Nodo. Android guarda la sesión cifrada y puede restaurarla offline. Desde Perfil se puede editar la cuenta, consultar el identificador y cerrar sesión. El cierre local es inmediato. La revocación remota se reintenta si no hay red. |
| SOS, peligro y check-in | El caso de uso compartido valida los datos y escribe primero en Room. El GPS es opcional. Cuando hay una lectura útil, la app calcula una referencia con el catálogo del campus. |
| Inicio y Mis envíos | Inicio combina mensajes locales y resúmenes comunitarios por UUID. Mis envíos muestra el historial propio. Los envíos aún pendientes quedan en el teléfono hasta que el Nodo los reciba. |
| Datos sin conexión | Las preferencias controlan el reenvío de mensajes recibidos y la descarga de avisos. Se puede reintentar el envío manualmente. |

`MainActivity` conecta Compose con los ViewModels. El código de creación vive en `domain/creation`, P2P en `core/p2p` y `p2p/transport`, y la persistencia, autenticación y sincronización en `data/`. Las pantallas y los recursos Android se mantienen en `ui/` y `res/`, respectivamente, bajo sus carpetas habituales.

## Cómo se entrega un mensaje

1. Room conserva el mensaje y sus pendientes, incluso si el proceso se cierra. Google Nearby Connections usa `P2P_CLUSTER` con el servicio `pe.edu.unmsm.resilia.mesh.v1`. Una vez conectados, los teléfonos comparan inventarios. La ventana de envío reanuda las páginas pendientes y transfiere primero los mensajes de mayor prioridad.
2. El receptor solicita los UUID faltantes, valida el contenido y suma un salto al recibir por P2P. Emite `ACK_PEER` solo después de guardar. Repetir una transferencia conserva un solo mensaje lógico.
3. Con una ruta al Nodo, Android sube lotes por HTTP y conserva el contador de saltos. Registra `ACK_NODE` al validar la respuesta del Nodo. Room guarda el plazo de reintento y WorkManager programa el siguiente pendiente.
4. La app consulta avisos, historial y alertas del Nodo. Si el mismo SOS llega por Nearby y por HTTP, se muestra y notifica una vez por UUID y cuenta. Un resumen del Nodo abre **Alertas cercanas**.

La malla en segundo plano usa `MeshService` y su notificación persistente. Requiere sesión, permisos Nearby y radios activas. Se considera activa cuando Nearby confirma tanto el anuncio como la búsqueda. La instalación usa un identificador de transporte propio. El intercambio mantiene el contenido y la firma originales. Las reglas y modelos están en el [contrato v1](../protocols/contrato-integracion-v1.md) y la [API del Nodo](../backend/api-nodo.md#sincronización-móvil).

### Almacenamiento y confianza

Las migraciones Room conservan mensajes y acuses. Guardar cada acuse y actualizar su indicador se hace en la misma transacción. El detalle del envío muestra su último intento, rechazo y reintento cuando corresponda. El estado de atención llega del Nodo y se guarda para consultarlo offline.

Room conserva los reportes propios y los mensajes vigentes por retransmitir. De la caché de mensajes recibidos vencidos conserva hasta 200 de la última semana. Las fotos nuevas ocupan como máximo 50 MiB de espacio reservado y se suben en segundo plano, por HTTPS, después de confirmar el incidente. La conversión a JPEG elimina metadatos.

Android instala las claves públicas del Nodo por HTTPS en almacenamiento privado y vuelve a verificar los mensajes guardados cuando cambian. Cuando la instalación habilita Nearby institucional, cada enlace verifica la firma del teléfono sobre el desafío de Nearby antes de intercambiar reportes. La credencial del teléfono permanece disponible sin Internet.

## Pruebas

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
.\gradlew.bat :app:connectedDebugAndroidTest "-PresiliaAuthBaseUrl=http://127.0.0.1:8000/"
```

Las pruebas cubren migraciones, persistencia, HTTP y relevo A → B → C con Room y transporte controlado. Para probar contra un Nodo real, inicia un emulador y configura un Nodo y una cuenta exclusivos de QA. Sustituye la cuenta y la contraseña por las de ese entorno. La contraseña queda visible entre los argumentos de instrumentación.

```powershell
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest "-PresiliaAuthBaseUrl=http://10.0.2.2:8000/"
adb install -r app/build/outputs/apk/debug/resilia.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -e class com.resilia.app.ui.MobileNodeFlowTest -e nodeIntegration true -e offlineFirst true -e nodeTestUsername android-prueba -e nodeTestPassword CLAVE_QA com.resilia.app.test/androidx.test.runner.AndroidJUnitRunner
```

La [prueba de integración](../../android/app/src/androidTest/java/com/resilia/app/ui/MobileNodeFlowTest.kt) guarda un SOS, un reporte de peligro y un check-in sin red y comprueba sus acuses cuando vuelve la conexión. Para verificar la sesión restaurada, desactiva la red, detén la app con `adb shell am force-stop com.resilia.app` y repite la instrumentación con `-e nodeIntegration true -e phase resume` en lugar de los demás argumentos. Al recuperar la red, un operador puede buscar los UUID en la web. La latencia y el relevo físico de Nearby se verifican en PB-05.
