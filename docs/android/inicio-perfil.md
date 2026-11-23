# Inicio, Perfil y navegación Android

Responsable: José Pereda. Seguimiento: #22.

Pantallas de referencia: Figma `246:563` (Avisos oficiales), `210:743`
(Mis envíos), `210:901` (Alertas cercanas), `210:425` (Perfil), `74:647`
(Reporte de peligro), `220:441` (Configuración) y `222:611` (Mis reportes).

## Actualización de los flujos móviles (#53)

- Reportar peligro crea un incidente P2 en Room con el tipo elegido, las
  preguntas rápidas y el texto del formulario. Usa la sincronización existente.
  La foto opcional se selecciona en Android y se conserva en el dispositivo
  para consultarla desde el detalle. El protocolo v1 envía los datos del reporte.
- SOS, Check-in y Reporte de peligro conservan la cabecera visible al desplazar
  sus formularios y respetan los márgenes del sistema.
- Perfil muestra el último check-in vigente con su color. Mi identificador
  muestra el código público de la cuenta en un QR y permite copiarlo o compartirlo.
- Mis datos permite editar el nombre y el teléfono opcional. Guarda los cambios
  mediante la API de perfil y conserva los datos de la cuenta en la sesión.
  Mis reportes usa los datos reales y permite buscar, filtrar y abrir el detalle.
- Configuración y Notificaciones abren los mismos ajustes. El sonido y la vibración
  se aplican a los avisos y alertas que entran durante una sesión, sujetos a permisos
  del sistema. Compartir ubicación es voluntario y requiere permiso de ubicación
  precisa. Los envíos incluyen una posición GPS reciente cuando está disponible.
  SOS admite una referencia manual y se puede enviar sin coordenadas. Español (Perú) es el idioma
  disponible, y Privacidad abre los ajustes de permisos de Android.

## Flujo y organización

- `LoginViewModel` publica la sesión en su estado. Una autenticación correcta
  abre `MainScreens`; las credenciales y el token permanecen en memoria.
- `MainScreens` conserva el destino Inicio/Perfil y la pestaña de Inicio ante
  recreaciones de la actividad. Atrás desde Perfil vuelve a Inicio.
- `HomeViewModel` observa Room, la conectividad validada por Android y el estado
  del transporte Nearby compartido por `ResiliaApplication`.
- `HomeMessageMapper` transforma los datos locales sin depender de Compose.
- Los componentes visuales reutilizan `AppText`, `SvgImage` y `ResiliaColors`.
  Los SVG son los originales descargados de Figma, sin modificaciones.
  La barra inferior usa Inter; su licencia está en `docs/licenses/Inter-OFL.txt`.

Room usa KSP para procesar las entidades Kotlin y generar `ResiliaDatabase_Impl`.
No hay cambios de esquema ni migraciones en esta entrega.

## Reglas de los datos

- **Mis envíos:** SOS, INCIDENT y CHECK_IN de la cuenta activa. Los envíos locales
  permanecen en Room al cerrar y abrir la app. En una instalación nueva se recuperan
  los que la cuenta envió directamente al Nodo desde que se registra su historial.
  La descarga conserva el acuse y deduplica por UUID y contenido.
- Los envíos propios se ordenan por fecha, conservando el historial expirado.
  `ACK_PEER`, `ACK_NODE` y `ACK_CENTRAL` se muestran por separado. Los saltos no
  acreditan entrega y ningún comprobante acredita atención de una emergencia.
- **Alertas cercanas:** SOS e INCIDENT vigentes recibidos de otros móviles,
  ordenados por prioridad y fecha. Son cercanos por recepción local en la red;
  aún no existe un filtro geográfico, radio definido ni posición del usuario.
  Por ello no se muestran metros o distancias inventadas.
- **Avisos oficiales:** NOTICE recibidos y vigentes. Todos llevan **No verificado**:
  la existencia de `signature` no demuestra autenticidad y todavía no hay un
  verificador con claves autorizadas integrado. No se atribuyen a INDECI,
  SENAMHI u otra entidad a partir de texto declarado por el emisor.
- Los rechazados no aparecen. La vigencia se recalcula cada minuto mientras la
  pantalla está observada. Room notifica inmediatamente inserciones y ACK.
- No hay mensajes de demostración precargados. Una lista vacía conserva solo
  la estructura y el título de la pestaña. Los errores de lectura permiten reintentar.
- **Perfil:** muestra el nombre guardado en Mis datos o el usuario de la
  cuenta. El estado personal se toma del último check-in vigente.

## Integración del resto de pantallas

`MainActions` recibe callbacks opcionales para SOS, Check-in, Reporte de peligro,
Configuración, Mis datos, Mis reportes, Datos sin conexión, Notificaciones,
Acerca y detalle de mensaje. Cada integrante conecta su pantalla en ese punto.

Mientras el callback no exista, el control conserva la apariencia de Figma y
expone estado deshabilitado a accesibilidad. No navega a pantallas ficticias ni
crea reportes. Esta entrega tampoco inicia Nearby ni solicita permisos nuevos
de ubicación: esos flujos corresponden a la integración del transporte.

La consulta de avisos del backend y la persistencia de sesión entre reinicios
completos de la app siguen pendientes. No se habilitan Google ni recuperación
por correo.

## Verificación

```powershell
cd android
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
.\gradlew.bat :app:connectedDebugAndroidTest
```

`HomeMessageMapperTest` cubre procedencia, vigencia, prioridades, confirmaciones
independientes y estado personal. `HomeViewModelTest` comprueba error/reintento
y actualizaciones de conectividad. `HomeFlowTest` usa un servidor HTTP de prueba
en el puerto 8000, guarda mensajes en Room, recorre las tres pestañas y Perfil,
y comprueba la recreación de la actividad. Elimina solo sus propios registros.

La prueba de interfaz genera capturas en el directorio externo de archivos de
la app. Ejecutarla con la URL de autenticación predeterminada, en un emulador de
prueba sin otro servicio escuchando en el puerto 8000.
