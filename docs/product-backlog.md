# Product Backlog de RESILIA

Actualizado el **30 de noviembre de 2026**. El backlog consolida el catálogo de arquitectura, el backlog inicial del Sprint 1, los entregables de gestión y el estado comprobado del código. La [trazabilidad documental](#trazabilidad-documental) enlaza cada requisito, historia y caso de uso a sus ítems actuales.

**Objetivo del MVP.** Permitir que un miembro de la comunidad universitaria registre una emergencia sin Internet, que el mensaje pueda pasar entre teléfonos y llegar al Nodo RESILIA, y que el Centro de Comando pueda consultar el reporte y coordinar su atención.

## Qué falta para cerrar el proyecto

Hay **28 ítems abiertos** y **8 capacidades implementadas**. El recorrido Android → Nodo → Centro de Comando ya se comprobó con emulador y PostgreSQL. Los bloqueos principales son la integración de las correcciones locales, el acceso estable al Nodo, el servidor central y las operaciones de atención.

| Frente | Próxima entrega | Ítems relacionados |
|---|---|---|
| **Integrar la demostración local** | Llevar a `main` mediante PR la corrección del login web, el mapa local y la prueba Android de creación sin red y reconexión. Repetir la guía de instalación desde la rama integrada. | PB-04, PB-12, PB-19, PB-31 |
| **Desplegar Nodo y web** | Configurar una URL HTTPS estable para el APK y un acceso LAN para el piloto. Compilar el APK con el destino acordado y comprobar que se puede acceder al Nodo después de reiniciar. | PB-01, PB-20, PB-30 |
| **Completar el servidor central y el retorno** | Implementar la recepción autenticada de lotes en `servidor-externo`, persistir por UUID y emitir `ACK_CENTRAL`. Conectar el worker del Nodo y después el retorno de comprobantes y avisos. | PB-08 a PB-10, PB-25, PB-29 |
| **Completar la atención desde la web** | Implementar estados de atención e historial, administración de roles, brigadas y recursos. Conectar asignaciones y avances del brigadista cuando sus API estén disponibles. | PB-07, PB-21 a PB-24 |
| **Cerrar reglas, piloto y entrega** | Acordar claves, autenticación de pares, privacidad, retención y alcance de alertas y fotos. Ejecutar la validación física de Nearby, GPS, suspensión y consumo, y completar guías, restauración, evidencias y aceptación del piloto. | PB-02, PB-03, PB-05, PB-06, PB-11, PB-26 a PB-28, PB-30 a PB-34 |

**Sin celulares físicos se puede avanzar** con los PR de integración, el servidor central, las API y pantallas web de atención, los comprobantes, las pruebas de reconexión, la restauración de PostgreSQL y la preparación del despliegue. Para el piloto aún falta validar Nearby entre teléfonos, permisos y ubicación en equipos reales, batería y la operación en la LAN acordada.

**Estado en GitHub al 29/11.** En `main`, el mapa todavía usa Google Maps, el cliente web conserva la llamada que falló en Chrome y la prueba Android aún carece de la fase `offlineFirst`. Esas tres piezas se verificaron en la copia local. [Mapa en main](https://github.com/JosePeredaCarranza/Resilia/blob/main/centro-comando-web/src/components/MapPanel.tsx) · [Cliente HTTP en main](https://github.com/JosePeredaCarranza/Resilia/blob/main/centro-comando-web/src/services/http/client.ts) · [Prueba Android en main](https://github.com/JosePeredaCarranza/Resilia/blob/main/android/app/src/androidTest/java/com/resilia/app/ui/MobileNodeFlowTest.kt).

## Estado del envío y retorno al móvil

| Flujo | Estado comprobado |
|---|---|
| **Teléfono → Nodo** | El Nodo acepta lotes, guarda los mensajes en PostgreSQL y devuelve `ACK_NODE`. En el volumen local se encontraron **25 mensajes con recepción registrada**, incluidos 11 SOS, 5 incidentes y 9 check-ins. |
| **Nodo → cuenta que creó el reporte** | **Mis envíos** recupera el historial autenticado de la cuenta. El ingreso directo del propio reporte registra esa asociación. |
| **Nodo → otra cuenta móvil** | Se conserva el canal de avisos `NOTICE`. En la nueva prueba local, un emulador con cero pares recibió un resumen de SOS por HTTP después de que otra cuenta lo subió como relevo. La copia P2P posterior se mostró bajo el mismo UUID. Falta integrar y desplegar la entrega. |
| **Android → Nodo → Centro de Comando** | El emulador guardó un SOS, un check-in y un reporte de peligro sin red. Al reconectar, el Nodo de pruebas los guardó en PostgreSQL. La web consultó los mismos tres UUID y sus acuses. |
| **Android → otro Android** | Nearby es la ruta implementada para intercambiar y retransmitir reportes entre dispositivos. La simulación A → B → C pasó con tres almacenes Room y un acuse perdido. El punto PB-05 recoge la validación física pendiente. |
| **Servicio disponible para pruebas** | En la demostración local se levantó el Nodo con el volumen PostgreSQL existente y `/salud` respondió HTTP 200. La URL temporal del APK dejó de resolver durante esa revisión. Véase PB-01. |

Las pruebas de sincronización usan cuentas y datos ficticios. La prueba de entrega comunitaria se hizo con Android y PostgreSQL aislados. El retorno autorizado de avisos y comprobantes mantiene sus contratos. PB-02 registra el alcance aprobado y PB-03 sigue la integración de las alertas comunitarias. [Recepción de lotes](../nodo-unmsm/app/services/ingest.py) · [Contrato de sincronización móvil](backend/sincronizacion-movil.md) · [Pruebas de sincronización](../nodo-unmsm/tests/reports/test_community_alerts.py).

## Backlog priorizado

Cada ítem conserva su identificador para citarlo desde requisitos, pruebas y sprints. **Validado en local** indica que la prueba pasó en la copia de trabajo. **Decisión pendiente** indica una regla que el equipo debe aprobar. **Propuesta** señala una posible ampliación del alcance. Las dependencias corresponden al cierre de cada ítem. El desarrollo y las pruebas aisladas pueden avanzar cuando sus entradas estén disponibles.

| ID | Prioridad | Historia o entrega | Estado | Criterios de aceptación | Dependencia |
|---|---|---|---|---|---|
| PB-01 | Bloqueante | **Acceso estable al Nodo.** Como usuario u operador, quiero conectarme con el APK y el Centro de Comando usando direcciones válidas después de reiniciar el entorno. | Parcial. Nodo local operativo | PostgreSQL y la API arrancan con el volumen existente. La ruta de salud confirma acceso a la base, la URL del APK sigue siendo válida tras reiniciar y se documenta el acceso al Nodo por LAN sin Internet. | — |
| PB-02 | Alta | **Definir el alcance de las alertas derivadas.** Como operador, quiero saber quién recibe una alerta a partir de un SOS o peligro. | Alcance definido. Pendiente de integrar el contrato | Toda la comunidad universitaria autenticada recibe resúmenes vigentes de SOS y peligro. El resumen contiene únicamente el UUID, tipo, prioridad y vigencia. Los check-ins conservan su historial personal. | — |
| PB-03 | Alta | **Consultar alertas de otros móviles.** Como usuario autorizado, quiero ver esas alertas aunque no haya tenido contacto Nearby con el autor. | Validado en emulador y PostgreSQL local. Pendiente de integración y despliegue | Una segunda cuenta obtiene una sola alerta vigente en **Alertas cercanas** después de que el Nodo confirma un reporte subido por relevo. El cursor respeta la cuenta. La descarga y la copia P2P se presentan bajo el mismo UUID. | PB-01, PB-02 |
| PB-04 | Alta | **Consultar emergencias reales en el Centro de Comando.** Como operador, quiero ver el reporte que llegó desde un teléfono y revisar sus recepciones. | Validado con emulador y Chrome. Pendientes el PR de integración y la prueba por LAN | Un SOS creado sin Internet llega al Nodo por LAN cuando hay ruta, aparece en la web con el mismo UUID y se puede consultar su recepción. Tras cortar y recuperar la conexión, la lista permite volver a consultar los datos persistidos. | PB-01 |
| PB-05 | Alta | **Relevo P2P con teléfonos físicos.** Como usuario sin Internet, quiero que otro dispositivo pueda acercar mi mensaje al destino. | Simulación aprobada. Validación física pendiente | Se reproduce A → B → C sin conexión directa entre A y C. Se conserva el UUID y el contenido, se suma un salto por recepción, y se comprueban deduplicación, pérdida de acuse, pantalla apagada y reconexión. | — |
| PB-06 | Alta | **Explicar el estado de mis envíos.** Como autor, quiero saber dónde está mi reporte y qué puedo hacer si la sincronización falla. | Parcial. Hay acuses técnicos, fecha de la última consulta exitosa y reintento manual. Faltan el último intercambio P2P y el estado de atención | La interfaz distingue guardado local, `ACK_PEER`, `ACK_NODE`, `ACK_CENTRAL` y atención por un operador. El usuario puede consultar el último intercambio P2P y el resultado de la última sincronización con el Nodo. Ante un error temporal se conserva el reporte y se puede reintentar desde **Datos sin conexión**. | PB-01, PB-07, PB-09 |
| PB-07 | Alta | **Clasificar y gestionar la atención de un reporte.** Como operador, quiero priorizar incidentes, actualizar su estado y asignar una brigada desde la web. | Pendiente | La cola combina prioridad técnica y estado de atención. El backend valida permisos y transiciones, registra autor y fecha, y conserva estado e historial al recargar. El operador confirma el cierre definitivo tras revisar los avances. | PB-04, PB-21 |
| PB-08 | Alta | **Publicar avisos institucionales verificables.** Como usuario, quiero reconocer qué avisos provienen de una autoridad autorizada. | Parcial | Un operador autorizado publica un aviso firmado. Android lo descarga y guarda. El indicador de autenticidad depende de verificar la firma y los permisos de la clave, también al consultar el aviso offline. El equipo puede provisionar y retirar claves. | PB-01 |
| PB-09 | Alta | **Recibir lotes en el servidor central.** Como operador, quiero conservar los reportes del Nodo en la central cuando se restablezca Internet. | Pendiente. La cola del Nodo está implementada. Falta el receptor central y la prueba conjunta | El servidor central autentica al Nodo, guarda cada UUID una sola vez y devuelve `ACK_CENTRAL` tras persistir. La cola existente reintenta después de un corte y conserva sus estados tras reiniciar el Nodo. | PB-01 |
| PB-10 | Media | **Sincronizar novedades de vuelta desde la central.** Como autor o usuario, quiero recibir comprobantes asociados a mis reportes y los avisos dirigidos a la app. | Parcial | Nodo y móvil guardan los elementos permitidos antes de avanzar sus cursores. Android muestra la confirmación central asociada al mismo UUID. Los comprobantes que vuelven por P2P validan firma y autorización. | PB-08, PB-09, PB-27 |
| PB-11 | Media | **Recuperar información y limitar almacenamiento.** Como responsable del despliegue, quiero restaurar los registros confirmados y proteger los reportes críticos cuando se agote el espacio en Android. | Parcial | Se aprueban cuota, retención y reglas de purga. Ante presión de espacio se retira primero contenido de menor prioridad según la política. Se restaura una copia de prueba con reportes, acuses y colas pendientes, y se verifica después de reiniciar. | PB-01, PB-34 |
| PB-12 | Media | **Entregar un entorno reproducible.** Como integrante del equipo, quiero poder instalar y probar RESILIA siguiendo una guía. | Parcial. Guía de emulador disponible en local. Falta repetirla desde la rama integrada y documentar el entorno del piloto | La guía permite instalar el APK, levantar Nodo y web, configurar las variables requeridas y ejecutar la demostración con cuentas y reportes identificados como datos de prueba. Incluye evidencia de los flujos aceptados. | PB-01, PB-04, PB-05 |
| PB-19 | Alta | **Mapa o vista de puntos sin Internet.** Como operador, quiero ubicar reportes durante un corte de Internet. | Implementado y validado en local. Pendiente de integración en `main` | La web muestra el perímetro local del campus y permite seleccionar reportes con coordenadas dentro del área del catálogo. Los reportes sin GPS o fuera del mapa se pueden consultar en la bandeja. Chrome carga la vista con acceso a los servicios locales y la selección de marcadores sigue disponible durante un corte. | PB-04 |
| PB-20 | Alta | **Operar el Centro de Comando en la red local del Nodo.** Como operador, quiero consultar, clasificar y actualizar incidentes desde un navegador durante un corte de Internet. | Parcial | La web y la API se sirven por LAN. Con Internet cortado se guarda un cambio de atención con autor y fecha. Al recuperarse el enlace con la central, la cola sincroniza el cambio de manera idempotente y aplica la regla de conflictos acordada. | PB-01, PB-07, PB-09, PB-19 |
| PB-21 | Media | **Administrar brigadas.** Como operador, quiero mantener el registro y disponibilidad de las brigadas antes de asignarles un incidente. | Pendiente | Los usuarios autorizados pueden registrar brigadas, consultar su disponibilidad y recuperar las asignaciones tras reiniciar. | PB-24 |
| PB-22 | Media | **Administrar recursos de emergencia.** Como operador, quiero consultar los recursos disponibles y asociar los que se usen en un incidente. | Pendiente | El inventario registra el recurso y su disponibilidad. La asignación queda asociada al incidente y el backend aplica las reglas de disponibilidad. | PB-07 |
| PB-23 | Alta | **Consultar incidentes asignados y registrar avances.** Como brigadista, quiero ver los incidentes de mi brigada y registrar el progreso de la atención. | Pendiente | Solo se muestran los incidentes asignados a su brigada. Cada avance guarda autor y fecha y aparece al operador. El permiso del brigadista se limita a la consulta y el registro de avances. | PB-07, PB-21, PB-24 |
| PB-24 | Alta | **Administrar usuarios, roles y permisos.** Como administrador, quiero gestionar qué acciones y datos quedan disponibles para cada cuenta. | Parcial | El login y la comprobación de roles existentes se integran con la administración de cuentas. Se pueden habilitar o deshabilitar usuarios y asignar roles. El backend aplica los permisos a las consultas y a las operaciones. | PB-13 |
| PB-25 | Alta | **Consultar información externa autorizada.** Como interesado externo, quiero acceder a los datos sincronizados que mi rol puede consultar. | Pendiente | Desde la web de la central, una cuenta externa autorizada consulta solo los datos permitidos y ve la fecha de actualización. El acceso es de lectura y se valida con una cuenta externa de prueba. | PB-09, PB-24, PB-28 |
| PB-26 | Baja | **Compartir imágenes de incidentes cuando haya capacidad.** Como usuario, quiero adjuntar una foto útil al reporte según las condiciones del enlace y el almacenamiento. | Parcial | La app ya adjunta fotos locales. Si se aprueba su transporte, se documentan formato, tamaños, retención y alcance. La foto viaja con sus límites y permite preservar prioridad y entrega del reporte textual. | PB-11, PB-28, PB-34 |
| PB-27 | Alta | **Autenticar pares y verificar mensajes críticos.** Como usuario, quiero intercambiar información con dispositivos autorizados y detectar alteraciones. | Parcial | Se aprueba la autenticación del par en Nearby. Android y Python aplican vectores comunes para contenido, firma y permisos. Los mensajes inválidos o no autorizados se rechazan según el contrato y se registra un motivo. | PB-08, PB-34 |
| PB-28 | Alta | **Proteger ubicación, identidad y estado personal.** Como usuario, quiero que esos datos se recojan y muestren solo para los fines y roles autorizados. | Parcial | Se aprueba qué datos pueden viajar y permanecer almacenados, incluida su retención. Las pruebas de payload, vistas y registros confirman minimización y permisos. La institución revisa el tratamiento antes del piloto autorizado. | PB-24, PB-34 |
| PB-29 | Alta | **Sincronizar por la ruta directa a la central.** Como usuario con Internet, quiero sincronizar un reporte con la central cuando el Nodo local no esté disponible. | Pendiente | Android puede usar el destino central autenticado según la política acordada. La sincronización conserva UUID y pendientes. Los acuses del Nodo y la central se registran con sus alcances. | PB-09, PB-34 |
| PB-30 | Alta | **Preparar la infraestructura del piloto institucional.** Como responsable del piloto, quiero operar un Nodo y una web local con el equipo, red y alimentación acordados. | Pendiente | Se valida equipo, ubicación, responsables y continuidad eléctrica. Se comprueba el acceso LAN, la forma de localizar el Nodo y el canal protegido entre móvil y Nodo. | PB-01, PB-34 |
| PB-31 | Alta | **Ejecutar la matriz de pruebas y la demostración integral.** Como equipo, quiero evidenciar que el sistema admite desconexión, reintentos y recuperación. | Parcial. Hay evidencia de emulador, transporte simulado y consultas web. Faltan la central y el piloto | Los casos CP-01 a CP-30 tienen resultado y evidencia del entorno correspondiente. Se demuestra A → B → C → Nodo → central → Centro de Comando en un entorno autorizado, con el mismo UUID y sin duplicados. Las pruebas pendientes o bloqueadas quedan identificadas. | PB-04, PB-05, PB-09, PB-19, PB-27, PB-30 |
| PB-32 | Media | **Medir usabilidad, batería y tráfico.** Como usuario, quiero solicitar ayuda en pocos pasos y conservar batería durante la búsqueda P2P. | Parcial | Se acuerdan umbrales de pasos, tiempos y consumo. Con usuarios y teléfonos del piloto se miden la creación del SOS, la espera sin pares, los reintentos y el uso de datos y energía en segundo plano. | PB-05, PB-34 |
| PB-33 | Media | **Capacitar y entregar el proyecto para operación.** Como responsable institucional, quiero disponer de manuales, capacitación, evidencia y una aceptación documentada. | Pendiente | Se entregan manual de usuario, manual técnico y guía de recuperación. Se registra capacitación, responsables de operación, informe final y conformidad u observaciones del piloto. | PB-12, PB-30, PB-31, PB-32 |
| PB-34 | Alta | **Cerrar el alcance y los parámetros del contrato v1.** Como equipo, quiero que móvil, Nodo, central y web apliquen las mismas reglas. | Decisión pendiente | Se aprueban los campos y payloads, TTL por tipo, saltos, tamaños, tolerancia de reloj, acuses, endpoints, TLS y claves. Android y Python comparten ejemplos de interoperabilidad y el equipo registra la revisión del Sprint 1. | — |

El [plan de cierre](plan-cierre-proyecto.md#3-responsabilidades-y-entregables) conserva las responsabilidades del equipo y la asignación de interfaces. El [contrato v1](protocols/contrato-integracion-v1.md) es la referencia técnica para aprobar cambios de mensajes, permisos y confirmaciones.

## Funcionalidades implementadas

| ID | Entrega | Resultado disponible |
|---|---|---|
| PB-13 | Sesión de la app Android | Acceso con usuario y contraseña. La sesión se guarda cifrada y puede restaurarse sin Internet tras el primer acceso. El usuario puede cerrar sesión desde Perfil. |
| PB-14 | Creación de reportes offline | SOS, Check-in y Reportar peligro se registran en Room antes de confirmar. La app conserva los pendientes e incorpora referencias de ubicación cuando hay una lectura válida. |
| PB-15 | Recepción de lotes en el Nodo | El Nodo valida, deduplica y persiste mensajes y recepciones. Android registra `ACK_NODE` después de validar la respuesta. |
| PB-16 | Historial personal y avisos | Android recupera el historial autenticado de la cuenta y descarga los avisos disponibles mediante cursores. |
| PB-17 | Consultas web de reportes | El Centro de Comando incorpora consulta de reportes, filtros, detalle y recepciones del Nodo. La validación conjunta está en PB-04. |
| PB-18 | Cola de salida del Nodo | El Nodo guarda y reintenta lotes dirigidos a la central. El receptor central y la integración real están en PB-09. |
| PB-35 | Protocolo de intercambio y retransmisión | El motor usa el formato v1, intercambia inventarios, transfiere faltantes, comprueba UUID y contenido, prioriza P1–P5 y aplica vencimiento y saltos. Nearby y Room se integran con el motor. La demostración física se sigue en PB-05. |
| PB-36 | Trazabilidad técnica básica | Android conserva estados y acuses por separado. El Nodo registra recepciones y la web consulta sus datos. Los avances, las asignaciones y el estado humano de atención se siguen en PB-07 y PB-23. |

[Integración móvil y evidencia](android/integracion-movil.md) · [Consultas de reportes](backend/consultas-reportes.md) · [Cola persistente hacia la central](backend/sincronizacion-central.md).

## Demostración sin teléfonos

| Casos | Evidencia de la ejecución local |
|---|---|
| CP-01 a CP-03 | Android creó los tres tipos de reporte con Wi-Fi y datos apagados. Tras reconectar, recibió sus acuses. Después de detener el proceso y reabrir la app sin red, conservó la sesión y los tres envíos. |
| CP-05 a CP-09, CP-12 | Tres bases Room y un transporte controlado probaron el relevo A → B → C, saltos y reintento tras perder un acuse. Descubrimiento Nearby y restricciones de teléfonos reales siguen en PB-05. |
| CP-17, CP-18 | Android sincronizó con un Nodo FastAPI y PostgreSQL al recuperar la red del emulador. Falta repetir con la LAN del piloto. |
| CP-21, CP-22 | La web consultó los UUID y acuses de los reportes de Android. En Chrome, al perder acceso al Nodo, conservó la bandeja cargada y volvió a consultarla tras reconectar. El contorno y los marcadores de demostración siguieron disponibles con Chrome sin red. |

[Pruebas de integración móvil](android/integracion-movil.md#pruebas).

## Trazabilidad documental

Los códigos **RF-01 a RF-30**, **RNF-01 a RNF-12** y **CU-01 a CU-12** se toman de *Doc de arquitectura RESILIA.docx*, secciones 3, 4 y 6. Las historias HU, los criterios CA y los casos CP se toman de *RESILIA_Sprint1_5_Archivos_Integrados.md*, secciones 6, 7, 20 y 21. El documento de gestión del primer sprint agrupa requisitos con otra numeración. Sus entregables E-01 a E-08 figuran más abajo.

### Requisitos funcionales

| Código | Alcance | Backlog |
|---|---|---|
| RF-01 | Registrar SOS offline | PB-14 |
| RF-02 | Registrar check-in offline | PB-14 |
| RF-03 | Reportar incidentes offline | PB-14, PB-26 |
| RF-04 | Componer el mensaje con sus campos y datos de autenticación | PB-14, PB-27, PB-34, PB-35 |
| RF-05 | Transmitir por prioridad P1–P5 | PB-05, PB-26, PB-35 |
| RF-06 | Descubrir dispositivos y conectar por P2P | PB-05, PB-27, PB-35 |
| RF-07 | Intercambiar inventarios y transferir faltantes | PB-05, PB-35 |
| RF-08 | Propagar por múltiples saltos | PB-05, PB-35 |
| RF-09 | Evitar duplicados lógicos | PB-05, PB-09, PB-15, PB-35 |
| RF-10 | Aplicar vencimiento y máximo de saltos | PB-05, PB-34, PB-35 |
| RF-11 | Generar confirmaciones técnicas | PB-06, PB-09, PB-10, PB-15, PB-36 |
| RF-12 | Mostrar el estado técnico de los envíos | PB-06, PB-36 |
| RF-13 | Limitar almacenamiento y eliminar según política | PB-11 |
| RF-14 | Mostrar avisos institucionales recibidos | PB-08, PB-16 |
| RF-15 | Recibir y guardar reportes en el Nodo local | PB-01, PB-04, PB-15, PB-30 |
| RF-16 | Sincronizar al recuperar conectividad | PB-06, PB-09, PB-10, PB-18, PB-29 |
| RF-17 | Consultar reportes, estados y trazabilidad por API | PB-07, PB-17, PB-36 |
| RF-18 | Mostrar SOS por prioridad y estado de atención | PB-04, PB-07, PB-17 |
| RF-19 | Mostrar ubicación con mapa o vista local | PB-19 |
| RF-20 | Actualizar el estado de atención | PB-07, PB-20 |
| RF-21 | Registrar y mostrar el recorrido disponible | PB-04, PB-06, PB-36 |
| RF-22 | Administrar y asignar brigadas | PB-07, PB-21 |
| RF-23 | Registrar recursos y disponibilidad | PB-22 |
| RF-24 | Publicar alertas institucionales desde la web | PB-08, PB-10 |
| RF-25 | Autenticar y autorizar por rol | PB-13, PB-24, PB-27 |
| RF-26 | Verificar autenticidad e integridad | PB-08, PB-27, PB-35 |
| RF-27 | Adjuntar imágenes según capacidad | PB-26 |
| RF-28 | Consultar información externa autorizada | PB-25 |
| RF-29 | Operar la web por LAN y sincronizar cambios | PB-20, PB-30 |
| RF-30 | Consultar asignaciones y registrar avances como brigadista | PB-23 |

### Requisitos no funcionales

| Código | Alcance | Backlog |
|---|---|---|
| RNF-01 | Android y navegador web | PB-12, PB-13, PB-14, PB-17 |
| RNF-02 | Registro de reportes sin Internet | PB-14, PB-31 |
| RNF-03 | Autenticidad, integridad y control de acceso | PB-08, PB-24, PB-27 |
| RNF-04 | Protección de datos personales y sensibles | PB-28 |
| RNF-05 | Control de batería, almacenamiento y tráfico | PB-11, PB-32, PB-35 |
| RNF-06 | Acciones de emergencia legibles y en pocos pasos | PB-14, PB-32 |
| RNF-07 | Persistencia después de cierres y reinicios | PB-05, PB-11, PB-14, PB-31 |
| RNF-08 | Identificadores y trazabilidad de transporte | PB-06, PB-15, PB-35, PB-36 |
| RNF-09 | Infraestructura institucional y tecnologías compatibles | PB-12, PB-30 |
| RNF-10 | Pruebas funcionales e institucionales | PB-31, PB-32 |
| RNF-11 | Documentación de arquitectura, protocolo, pruebas y operación | PB-12, PB-33, PB-34 |
| RNF-12 | Respaldo, restauración y recuperación | PB-11, PB-33 |

### Casos de uso

| Código | Alcance | Backlog |
|---|---|---|
| CU-01 | Registrar alerta SOS | PB-14, PB-05 |
| CU-02 | Registrar estado personal | PB-14 |
| CU-03 | Reportar incidente | PB-14, PB-26 |
| CU-04 | Consultar estado de mensajes | PB-06, PB-36 |
| CU-05 | Consultar avisos institucionales | PB-08, PB-16 |
| CU-06 | Consultar y priorizar incidentes | PB-04, PB-07, PB-19, PB-20, PB-36 |
| CU-07 | Actualizar el estado de atención | PB-07, PB-20 |
| CU-08 | Asignar brigadas y recursos | PB-07, PB-21, PB-22 |
| CU-09 | Emitir alertas institucionales | PB-08 |
| CU-10 | Administrar usuarios y permisos | PB-24 |
| CU-11 | Consultar información externa autorizada | PB-25 |
| CU-12 | Consultar asignaciones y registrar avances como brigadista | PB-23 |

### Historias del backlog original

La última fila del backlog original corresponde a **RF-27, imágenes en reportes**, con prioridad baja. Se sigue en **PB-26**.

| Código | Alcance | Backlog actual | Sprint objetivo original |
|---|---|---|---|
| HU-01 | SOS offline | PB-14 | 2 |
| HU-02 | Check-in offline | PB-14 | 2 |
| HU-03 | Incidente offline | PB-14 | 2 |
| HU-04 | Estado técnico en Android | PB-06, PB-36 | 4 |
| HU-05 | Bandeja de avisos | PB-08, PB-16 | 5 |
| HU-06 | Descubrimiento Nearby | PB-05, PB-35 | 3 |
| HU-07 | Inventario de faltantes | PB-05, PB-35 | 3 |
| HU-08 | Propagación A → B → C | PB-05, PB-35 | 4 |
| HU-09 | Deduplicación | PB-15, PB-35 | 4 |
| HU-10 | Transferencia priorizada | PB-05, PB-35 | 4 |
| HU-11 | Expiración y saltos | PB-05, PB-34, PB-35 | 4 |
| HU-12 | Confirmaciones técnicas | PB-06, PB-10, PB-15, PB-36 | 4–5 |
| HU-13 | Ejecutar el Nodo local | PB-01, PB-30 | 5 |
| HU-14 | Persistencia en el Nodo | PB-15 | 5 |
| HU-15 | Sincronizar con el backend | PB-09, PB-18, PB-29 | 5 |
| HU-16 | API para el Centro de Comando | PB-17, PB-36 | 5 |
| HU-17 | Cola de SOS | PB-04, PB-07, PB-17 | 5 |
| HU-18 | Mapa o vista de puntos | PB-19 | 5 |
| HU-19 | Cambiar el estado de atención | PB-07, PB-20 | 5 |
| HU-20 | Consultar trazabilidad | PB-06, PB-36 | 5 |
| HU-21 | Brigadas y recursos | PB-21, PB-22 | 5 |
| HU-22 | Emitir alertas oficiales | PB-08 | 5–6 |
| HU-23 | Autenticación y roles | PB-13, PB-24 | 5–6 |
| HU-24 | Integridad y autenticidad | PB-27, PB-35 | 6 |
| HU-25 | Matriz y ejecución de pruebas | PB-31, PB-32 | 1–6 |
| HU-26 | Manuales y documentación final | PB-12, PB-33 | 6 |

### Criterios de aceptación del Sprint 1

| Código | Alcance | Backlog |
|---|---|---|
| CA-01 | Registro offline con campos mínimos | PB-14, PB-35 |
| CA-02 | Persistencia tras cierres y reinicios | PB-14, PB-31 |
| CA-03 | Descubrimiento y transferencia de faltantes | PB-05, PB-35 |
| CA-04 | Propagación A → B → C | PB-05 |
| CA-05 | Un mensaje por UUID | PB-09, PB-15, PB-35 |
| CA-06 | Prioridad y protección de P1 | PB-05, PB-11, PB-35 |
| CA-07 | Expiración y límite de saltos | PB-05, PB-34, PB-35 |
| CA-08 | Acuses según el destino | PB-06, PB-09, PB-15, PB-36 |
| CA-09 | Sincronización y reintentos sin duplicados | PB-09, PB-18, PB-29 |
| CA-10 | Reportes y trazabilidad en web | PB-04, PB-17, PB-36 |
| CA-11 | Rechazo y registro de inválidos o no autorizados | PB-24, PB-27 |
| CA-12 | Minimización y acceso por rol | PB-28 |
| CA-13 | Usabilidad y consumo | PB-11, PB-32 |
| CA-14 | Demostración integrada | PB-31 |

### Casos de prueba previstos

La correspondencia indica dónde se controla cada prueba. El estado y la evidencia de ejecución se mantienen en PB-31. La prueba aislada de sincronización indicada al inicio aporta evidencia para parte de estos casos.

| Casos | Qué verifican | Backlog |
|---|---|---|
| CP-01, CP-02, CP-03 | Creación offline de los tres reportes y persistencia al reiniciar. | PB-14, PB-31 |
| CP-04, CP-05, CP-06, CP-07, CP-08, CP-09 | Descubrimiento, inventario, acuse tras persistir, reenvío A → B → C, saltos y duplicados en móviles. | PB-05, PB-35 |
| CP-10 | Llegada del mismo SOS al Nodo por dos rutas. | PB-15 |
| CP-11, CP-12, CP-13, CP-14 | Prioridad, corte del enlace, expiración y máximo de saltos. | PB-05, PB-34, PB-35 |
| CP-15 | Recepción confirmada por el Nodo y reflejo en el estado técnico. | PB-06, PB-15, PB-36 |
| CP-16 | Liberación de almacenamiento ante la llegada de un reporte P1. | PB-11 |
| CP-17, CP-18 | Reintento tras interrumpir una transferencia y recepción por LAN. | PB-01, PB-04, PB-05 |
| CP-19, CP-20 | Recuperación de conectividad hacia la central e idempotencia de lotes. | PB-09, PB-18 |
| CP-21, CP-22 | Detalle y trazabilidad en web, cola y ubicación sin mapa externo. | PB-04, PB-07, PB-17, PB-19, PB-36 |
| CP-23, CP-24, CP-25, CP-26 | Integridad, autenticación de pares, acceso por rol y privacidad. | PB-24, PB-27, PB-28 |
| CP-27, CP-28 | Usabilidad de SOS y consumo al buscar dispositivos. | PB-32 |
| CP-29 | Conservación del SOS hasta que aparezca un par. | PB-05, PB-14, PB-35 |
| CP-30 | Demostración del flujo completo. | PB-31 |

### Entregables de gestión y cierre

Fuente: *Copia del Documento del primer sprint.docx*, secciones 5.6 y 8.4. El *PDF de Gestión del Proyecto Integrado* aporta el escenario de demostración y los objetivos de los seis sprints. El *Product Backlog inicial del Sprint 1* aporta su orden histórico, que la tabla de historias conserva para consulta.

| Entregable | Seguimiento |
|---|---|
| E-01 · Acta y planes de gestión | Aprobación del proyecto y sus planes por el equipo y la instancia que corresponda. Relación con PB-30, PB-33 y PB-34. |
| E-02 · Requisitos y arquitectura | PB-34 y esta matriz. |
| E-03 · Android y comunicación distribuida | PB-05, PB-06, PB-13, PB-14, PB-16 y PB-35. |
| E-04 · Nodo local y sincronización | PB-01, PB-10, PB-15, PB-18, PB-29 y PB-30. |
| E-05 · Servicios centrales y Centro de Comando | PB-04, PB-07 a PB-09, PB-17, PB-19 a PB-25. |
| E-06 · Instalación e informe de pruebas | PB-12, PB-30, PB-31 y PB-32. |
| E-07 · Manuales, capacitación y transferencia | PB-12 y PB-33. |
| E-08 · Informe y aceptación final | PB-31 y PB-33. |
