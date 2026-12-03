# Backlog de RESILIA

Actualizado el 3 de diciembre de 2026. Se mantiene el reparto de interfaces acordado.

[Parte móvil](#parte-móvil) · [Nodo RESILIA](#nodo-resilia) · [Servidor externo](#servidor-externo) · [Trazabilidad](#trazabilidad-documental)

## Parte móvil

| ID | Entrega | Estado | Resultado |
|---|---|---|---|
| PB-02 | Alcance de las alertas comunitarias | Completado | La comunidad autenticada recibe resúmenes vigentes de SOS y peligro. El historial de check-ins es privado. |
| PB-03 | Alertas de otros móviles por Internet | Completado | Un teléfono aislado recibe el resumen de un reporte que llegó al Nodo por relevo. Si recibe el mismo reporte por Nearby, Android lo identifica por UUID y muestra una sola alerta. |
| PB-06 | Explicar el estado de cada envío | Completado | El detalle muestra el último intento, el motivo del rechazo y la opción de reintentar cuando corresponde. También permite consultar el estado de atención. |
| PB-11 | Recuperar información y limitar el almacenamiento | Completado | Room conserva los reportes propios y los pendientes. La app limita la caché de mensajes recibidos vencidos y el espacio reservado para fotos. El historial autenticado recupera los reportes confirmados y sus acuses. |
| PB-13 | Sesión de la app Android | Completado | Tras el primer acceso, la sesión cifrada se restaura sin Internet. El usuario puede cerrarla desde Perfil. |
| PB-14 | Creación de reportes sin Internet | Completado | SOS, check-in y peligro se guardan en Room antes de confirmar. El SOS puede incluir una referencia del campus cuando hay una lectura GPS válida. |
| PB-16 | Historial personal y avisos | Completado | Android restaura el historial de la cuenta, descarga avisos mediante cursores y verifica offline los avisos con firma autorizada. |
| PB-26 | Envío de fotos de incidentes | Completado | Las fotos elegidas se convierten a JPEG sin metadatos y se suben por HTTPS tras confirmar el reporte en el Nodo. El texto se envía primero y la foto queda disponible para el autor y operadores autorizados. |
| PB-27 | Autenticación de pares y verificación de mensajes | Completado | Con la autenticación institucional habilitada, Nearby verifica la credencial de instalación y la firma del desafío de cada enlace. Android también verifica las firmas de avisos y comprobantes. |
| PB-28 | Privacidad de ubicación, identidad y estado personal | Completado | Los resúmenes comunitarios excluyen identidad, texto libre, ubicación y fotos. La app restringe la vista de check-ins ajenos y aplica la preferencia de ubicación al crear reportes. |
| PB-29 | Ruta directa a la central | Completado | Si falla la conexión con el Nodo, Android puede enviar reportes propios por la ruta HTTPS configurada usando un permiso de alcance limitado. Conserva el UUID y el pendiente de entrega al Nodo. |
| PB-35 | Intercambio y retransmisión P2P | Completado | El motor v1 intercambia inventarios, solicita faltantes, deduplica y aplica prioridad, vencimiento y límite de saltos. La malla puede funcionar en segundo plano. |
| PB-36 | Trazabilidad técnica | Completado | Android guarda por separado los acuses P2P, Nodo y central. El estado de atención se consulta como un dato independiente. |

La verificación con teléfonos físicos, por LAN y con mediciones de consumo sigue en el piloto del Nodo (PB-05, PB-31 y PB-32).

## Nodo RESILIA

### Pendientes

| ID | Prioridad | Entrega | Estado | Criterio de aceptación | Depende de |
|---|---|---|---|---|---|
| PB-01 | Bloqueante | Acceso estable al Nodo | HTTPS disponible en el entorno de pruebas. Falta verificar el acceso LAN del piloto. | Levantar el Nodo con su volumen y mantener la misma URL tras reiniciar. Verificar también el acceso LAN durante un corte. | — |
| PB-04 | Alta | Consultar emergencias reales en el Centro de Comando | Validado en emulador y web local. Pendiente LAN del piloto. | Un reporte creado offline llega al Nodo al recuperar una ruta. La web consulta el mismo UUID y sus recepciones. | PB-01 |
| PB-05 | Alta | Relevo P2P con teléfonos físicos | Relevo con Room, transporte controlado y autenticación de enlace verificados en pruebas automatizadas. Queda el recorrido físico. | Probar A → B → C sin enlace A–C, con apagado de pantalla, reintentos y acuses perdidos. Conservar UUID y contar un salto por recepción. | — |
| PB-07 | Alta | Clasificar y gestionar la atención de un reporte | API de atención con estados, auditoría y cierre confirmado. Faltan la interfaz de operación y las asignaciones. | Clasificar y asignar desde el Centro de Comando. Guardar cada avance, operador y fecha. | PB-04, PB-21 |
| PB-08 | Alta | Publicar avisos institucionales verificables | Publicación por API y firma Ed25519 disponibles. Falta provisionar la clave del piloto y conectar la publicación desde la web. | Publicar desde el Centro de Comando con una cuenta autorizada. Confirmar verificación offline y rotación de claves. | PB-01 |
| PB-10 | Media | Sincronizar novedades de vuelta desde la central | El Nodo registra la confirmación central y puede firmar el comprobante que consulta Android. Falta importar avisos originados en la central. | Importar novedades sin perder ni duplicar mensajes al paginar después de un corte. | PB-08, PB-09, PB-27 |
| PB-12 | Media | Entregar un entorno reproducible | Guías locales disponibles. Queda validar el despliegue del piloto. | Repetir el arranque de Android, Nodo y web desde un checkout limpio. Registrar pasos y evidencia de los flujos. | PB-01, PB-04, PB-05 |
| PB-19 | Alta | Mapa o vista de puntos sin Internet | La web incluye el mapa local. Android resuelve referencias del campus. | Verificar el mapa web en la LAN del piloto y mantener accesibles los reportes sin GPS o fuera del área. | PB-04 |
| PB-20 | Alta | Operar el Centro de Comando en la red local del Nodo | La consulta web por LAN está disponible. Falta cerrar la operación durante el corte y el retorno de cambios a la central. | Operar la web por LAN durante un corte. Guardar cambios de atención y sincronizarlos con la central aplicando la regla de conflictos. | PB-01, PB-07, PB-09, PB-19 |
| PB-21 | Media | Administrar brigadas | Pendiente. | Registrar brigadas, disponibilidad y asignaciones con permisos y persistencia. | PB-24 |
| PB-22 | Media | Administrar recursos de emergencia | Pendiente. | Registrar recursos y asignaciones por incidente. Aplicar las reglas de disponibilidad. | PB-07 |
| PB-23 | Alta | Consultar incidentes asignados y registrar avances | Pendiente. | Mostrar al brigadista solo sus incidentes asignados. Registrar avances con autor y fecha. | PB-07, PB-21, PB-24 |
| PB-24 | Alta | Administrar usuarios, roles y permisos | Login y control de roles listos. Administración pendiente. | Habilitar y deshabilitar cuentas y asignar roles. Aplicar permisos en el servidor. | PB-13 |
| PB-30 | Alta | Preparar la infraestructura del piloto institucional | Pendiente. | Validar equipo, LAN, energía y responsables del piloto. Comprobar la comunicación protegida con el Nodo. | PB-01, PB-34 |
| PB-31 | Alta | Ejecutar la matriz de pruebas y la demostración integral | Parcial. | Registrar evidencia de CP-01 a CP-30 y del recorrido físico hasta Nodo, central y web con el mismo UUID. | PB-04, PB-05, PB-09, PB-19, PB-27, PB-30 |
| PB-32 | Media | Medir usabilidad, batería y tráfico | Pendiente de medición en el piloto. | Acordar umbrales y medir creación del SOS, latencia, tráfico y batería en segundo plano. | PB-05, PB-34 |
| PB-33 | Media | Capacitar y entregar el proyecto para operación | Pendiente. | Entregar guías de usuario, operación y recuperación. Registrar responsables, capacitación y aceptación del piloto. | PB-12, PB-30, PB-31, PB-32 |
| PB-34 | Alta | Cerrar el alcance y los parámetros del contrato v1 | Decisión pendiente. | Aprobar campos, TTL, saltos, tamaño, tolerancia de reloj, acuses, endpoints, TLS y claves. Validar interoperabilidad. | — |

### Implementado

| ID | Entrega | Resultado |
|---|---|---|
| PB-15 | Recepción de lotes | El Nodo valida, deduplica y devuelve el acuse después de guardar. |
| PB-17 | Consultas para el Centro de Comando | Listado, filtros, detalle, resumen y recepciones de reportes reales. |
| PB-18 | Salida persistente | La cola reintenta los lotes hacia la central y conserva la confirmación. |

## Servidor externo

La configuración y la operación del receptor se documentan en el [README del Nodo](../nodo-unmsm/README.md#servidor-externo).

## Responsables y dependencias

| Responsable | Entregables del plan |
|---|---|
| José Pereda | **J1** sesión móvil, **J2** consultas y descarga del Nodo, **J3** cliente autenticado web, **J4** cola persistente y retorno de la central. J4 necesita R1 y los comprobantes dependen de R2. |
| Renzo Ccente | **C1** consultas Room, **C2** puertos e integración, **C3** propagación y acuses, **C4** trazabilidad y prueba multihop con Arnol. |
| Arnol | **A1** adaptación asíncrona a Nearby, **A2** conexiones y permisos, **A3** sincronización HTTP, **A4** validación física de conectividad y LAN. |
| Erick | **E1** validaciones y preferencias, **E2** creación local, **E3** confianza y avisos con R2, **E4** pruebas funcionales offline. |
| Robert Paredes | **R1** receptor central, **R2** claves y firmas, **R3** operaciones de atención, **R4** persistencia y recuperación. |
| Romeo Trujillo | **T1** consultas web reales y mapa local, **T2** operaciones con R3, **T3** avisos con R2/R3, **T4** despliegue reproducible con Robert. |

### Correcciones por autor

Los códigos identifican hallazgos de la revisión original. Se cierran al verificar el caso y su integración en el módulo vecino.

| Autor | Controles |
|---|---|
| Robert | **ROB-01** hash JCS, **ROB-02** acuse y estado atómicos, **ROB-03** contador sin duplicados. [PR #12](https://github.com/JosePeredaCarranza/Resilia/pull/12) |
| Renzo | **REN-01** salto único por recepción, **REN-02** verificación coherente con el Nodo, **REN-03** puertos con transporte y persistencia real, **REN-04** responsabilidades del motor. [PR #7](https://github.com/JosePeredaCarranza/Resilia/pull/7) |
| Arnol | **ARN-01** rechazar UTF-8 inválido, **ARN-02** validar JSON completo, **ARN-03** declarar Nearby activo tras confirmar el arranque. [PR #6](https://github.com/JosePeredaCarranza/Resilia/pull/6) |
| José | **JOS-01** manejar respuestas inválidas en login, **JOS-02** configurar CORS por origen. [PR #15](https://github.com/JosePeredaCarranza/Resilia/pull/15) y [PR #17](https://github.com/JosePeredaCarranza/Resilia/pull/17) |
| Romeo | **ROM-01/02** actualizar y deduplicar UUID, **ROM-03** distinguir firma de autenticidad verificada, **ROM-04** pasar lint, **ROM-05** consultar solo datos reales y manejar errores, **ROM-06** respetar precisión ausente. [PR #13](https://github.com/JosePeredaCarranza/Resilia/pull/13) y [PR #18](https://github.com/JosePeredaCarranza/Resilia/pull/18) |
| Erick | Verificar validaciones, preferencias y creación local con fallos de GPS, red y almacenamiento. [Issue #5](https://github.com/JosePeredaCarranza/Resilia/issues/5) |

### Sprints

| Sprint | Alcance |
|---|---|
| 1 | Arquitectura y acuerdo del contrato. |
| 2 | Registro, sesión y persistencia offline. |
| 3 | Nearby directo y permisos. |
| 4 | Retransmisión entre varios teléfonos y acuses. |
| 5 | Nodo, central y operación web. |
| 6 | Confianza, piloto, despliegue y entrega. |

El cierre del piloto requiere aceptación de los criterios, una compilación reproducible y evidencia del recorrido de extremo a extremo.

La validación del piloto conserva la matriz CP-01 a CP-30. [Cómo repetir las pruebas de Android](android/integracion-movil.md#pruebas).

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
