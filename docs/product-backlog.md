# Backlog de RESILIA

Estado revisado el 3 de diciembre de 2026 contra [`main` tras integrar el PR #64](https://github.com/JosePeredaCarranza/Resilia/commit/f6b8ff31a7c4872f4666feec27c830768e993bfb). Se mantiene el reparto de interfaces acordado.

## Prioridades de cierre

1. Repetir Android → Nodo → web en la LAN del piloto y validar Nearby entre teléfonos físicos.
2. Implementar el receptor central y confirmar el retorno de acuses y avisos.
3. Completar las operaciones de atención, brigadas, recursos y administración de cuentas.
4. Aprobar las reglas de confianza y privacidad, medir el piloto y entregar guías y evidencia.

## Android

Ya funcionan la sesión persistente, la creación de SOS, peligro y check-in sin Internet, las referencias GPS del campus, el historial local, la malla Nearby en segundo plano y la sincronización con el Nodo. El PR #64 separó el envío del historial, conservó los plazos de reintento y evitó repetir la notificación cuando una alerta llega por HTTP y por Nearby. La consulta por Internet entrega resúmenes de SOS y peligro sin datos personales.

| Falta en Android | Backlog | Dependencia |
|---|---|---|
| Explicar qué pasó con cada envío. Mostrar su último intento, el motivo si el Nodo lo rechazó y cuándo se puede reintentar. Mostrar el estado de atención cuando esté disponible. | PB-06 | La trazabilidad del envío puede completarse en Android. El estado de atención necesita PB-07. |
| Limitar el almacenamiento local y liberar espacio sin perder SOS pendientes. | PB-11 | Acordar cuota, retención y orden de eliminación. |
| Recibir avisos y comprobantes institucionales verificables y autenticar a los pares de Nearby. | PB-08, PB-10, PB-27 | Acordar cómo se distribuyen y revocan claves. Publicación y comprobantes dependen de Nodo y central. |
| Sincronizar con la central cuando el Nodo no esté disponible. | PB-29 | Receptor central operativo y reglas de acceso y reintento aprobadas. |
| Aplicar las reglas de privacidad al contenido que se guarda, se retransmite y se muestra en el teléfono. | PB-28 | Acordar qué ubicación, identidad y estados personales se comparten y por cuánto tiempo. |
| Enviar junto al incidente las fotos que ya se guardan localmente, si se aprueba su transporte. | PB-26 | Baja prioridad. Definir tamaño, destino y privacidad. |

**Validación del piloto.** Queda probar el relevo A → B → C, la continuidad con pantalla apagada, la entrega al Nodo por LAN sin Internet y el alcance GPS en teléfonos. Registrar latencia, batería y tráfico. El emulador y el transporte controlado ya cubren parte de los flujos. PB-01, PB-04, PB-05, PB-30, PB-31 y PB-32.

La consulta de incidentes asignados y el registro de avances por brigadistas se siguen en PB-23. El requisito define el rol y las acciones. Falta acordar en qué cliente se ofrecerán.

## Pendientes y criterios de aceptación

| ID | Prioridad | Entrega | Estado | Criterio de aceptación | Depende de |
|---|---|---|---|---|---|
| PB-01 | Bloqueante | Acceso estable al Nodo | HTTPS fijo validado en el entorno de prueba. Piloto LAN pendiente. | Levantar el Nodo con su volumen y mantener la misma URL tras reiniciar. Verificar también el acceso LAN durante un corte. | — |
| PB-04 | Alta | Consultar emergencias reales en el Centro de Comando | Validado en emulador y web local. Pendiente LAN del piloto. | Un reporte creado offline llega al Nodo al recuperar una ruta. La web consulta el mismo UUID y sus recepciones. | PB-01 |
| PB-05 | Alta | Relevo P2P con teléfonos físicos | Room y transporte simulado validados. Pendiente en teléfonos. | Probar A → B → C sin enlace A–C, con apagado de pantalla, reintentos y acuses perdidos. Conservar UUID y contar un salto por recepción. | — |
| PB-06 | Alta | Explicar el estado de mis envíos | Android ya muestra pendiente, acuses P2P/Nodo/central y vencimiento. Guarda los rechazos del Nodo por destino. | Mostrar último intento, motivo de rechazo y reintento cuando corresponda. Presentar el estado de atención por separado en cuanto exista en el backend. | PB-01, PB-07, PB-09 |
| PB-07 | Alta | Clasificar y gestionar la atención de un reporte | Pendiente. | Validar las transiciones y asignaciones desde la web. Guardar estado, historial, autor y fecha. Requerir confirmación del operador para cerrar. | PB-04, PB-21 |
| PB-08 | Alta | Publicar avisos institucionales verificables | Validación móvil parcial. | Publicar avisos firmados con permisos explícitos. Acreditar la verificación offline y el retiro de claves. | PB-01 |
| PB-09 | Alta | Recibir lotes en el servidor central | Cola del Nodo disponible. Falta receptor central. | Autenticar al Nodo, guardar cada UUID una vez y devolver ACK_CENTRAL tras persistir. Recuperar la cola tras un corte y un reinicio. | PB-01 |
| PB-10 | Media | Sincronizar novedades de vuelta desde la central | Parcial. | Entregar avisos y comprobantes al Nodo y al móvil. Asociar cada comprobante a su UUID y guardar cambios antes de avanzar cursores. | PB-08, PB-09, PB-27 |
| PB-11 | Media | Recuperar información y limitar almacenamiento | El móvil elimina resúmenes comunitarios vencidos. Queda la política general para Room y adjuntos locales. | Acordar cuota, retención y orden de purga. Liberar espacio preservando los SOS pendientes y restaurar reportes, acuses y pendientes. | PB-01, PB-34 |
| PB-12 | Media | Entregar un entorno reproducible | Guías locales disponibles. Piloto pendiente. | Repetir el arranque de Android, Nodo y web desde un checkout limpio. Registrar pasos y evidencia de los flujos. | PB-01, PB-04, PB-05 |
| PB-19 | Alta | Mapa o vista de puntos sin Internet | Android muestra referencias del campus. La web incluye el mapa local. | Verificar el mapa web en la LAN del piloto y mantener accesibles los reportes sin GPS o fuera del área. | PB-04 |
| PB-20 | Alta | Operar el Centro de Comando en la red local del Nodo | Consulta web local disponible. Piloto y escritura pendientes. | Operar la web por LAN durante un corte. Guardar cambios de atención y sincronizarlos con la central aplicando la regla de conflictos. | PB-01, PB-07, PB-09, PB-19 |
| PB-21 | Media | Administrar brigadas | Pendiente. | Registrar brigadas, disponibilidad y asignaciones con permisos y persistencia. | PB-24 |
| PB-22 | Media | Administrar recursos de emergencia | Pendiente. | Registrar recursos y asignaciones por incidente. Aplicar las reglas de disponibilidad. | PB-07 |
| PB-23 | Alta | Consultar incidentes asignados y registrar avances | Pendiente. | Mostrar al brigadista solo sus incidentes asignados. Registrar avances con autor y fecha. | PB-07, PB-21, PB-24 |
| PB-24 | Alta | Administrar usuarios, roles y permisos | Login y control de roles listos. Administración pendiente. | Habilitar y deshabilitar cuentas y asignar roles. Aplicar permisos en el servidor. | PB-13 |
| PB-25 | Alta | Consultar información externa autorizada | Pendiente. | Publicar en la central una consulta de solo lectura limitada al rol externo. Mostrar la fecha de actualización. | PB-09, PB-24, PB-28 |
| PB-26 | Baja | Compartir imágenes de incidentes cuando haya capacidad | Adjuntos locales disponibles. Transporte pendiente de decisión. | Si se aprueba, limitar fotos por tamaño, retención y alcance, preservando la prioridad del mensaje textual. | PB-11, PB-28, PB-34 |
| PB-27 | Alta | Autenticar pares y verificar mensajes críticos | Android comprueba integridad y verifica firmas con claves autorizadas cuando están instaladas. El enlace Nearby acepta la conexión sin comprobar identidad institucional. | Acordar autenticación de pares y compartir vectores de firma e integridad Android/Python. | PB-08, PB-34 |
| PB-28 | Alta | Proteger ubicación, identidad y estado personal | Parcial. | Aprobar datos permitidos, retención y alcance por rol. Verificar que payloads, pantallas y registros apliquen esas restricciones. | PB-24, PB-34 |
| PB-29 | Alta | Sincronizar por la ruta directa a la central | Pendiente. | Sincronizar con la central según la política acordada si el Nodo no responde. Preservar UUID, pendientes y alcance de cada acuse. | PB-09, PB-34 |
| PB-30 | Alta | Preparar la infraestructura del piloto institucional | Pendiente. | Validar equipo, LAN, energía y responsables del piloto. Comprobar la comunicación protegida con el Nodo. | PB-01, PB-34 |
| PB-31 | Alta | Ejecutar la matriz de pruebas y la demostración integral | Parcial. | Registrar evidencia de CP-01 a CP-30 y del recorrido físico hasta Nodo, central y web con el mismo UUID. | PB-04, PB-05, PB-09, PB-19, PB-27, PB-30 |
| PB-32 | Media | Medir usabilidad, batería y tráfico | Pendiente de medición del piloto. | Acordar umbrales y medir creación del SOS, latencia, tráfico y batería en segundo plano. | PB-05, PB-34 |
| PB-33 | Media | Capacitar y entregar el proyecto para operación | Pendiente. | Entregar guías de usuario, operación y recuperación. Registrar responsables, capacitación y aceptación del piloto. | PB-12, PB-30, PB-31, PB-32 |
| PB-34 | Alta | Cerrar el alcance y los parámetros del contrato v1 | Decisión pendiente. | Aprobar campos, TTL, saltos, tamaño, tolerancia de reloj, acuses, endpoints, TLS y claves. Validar interoperabilidad. | — |

## Funcionalidades implementadas

| ID | Entrega | Resultado disponible |
|---|---|---|
| PB-02 | Alcance de las alertas comunitarias | SOS y peligro vigentes se comparten como resúmenes con la comunidad autenticada. Los resúmenes excluyen identidad, descripción, ubicación y fotos. Los check-ins se conservan en el historial privado del Nodo. |
| PB-03 | Alertas de otros móviles por Internet | Una cuenta sin pares cercanos puede recibir una alerta que el Nodo recibió por relevo. Android deduplica el resumen y el paquete Nearby por UUID. Hay prueba instrumentada de la consulta y deduplicación. El relevo físico se sigue en PB-05. |
| PB-13 | Sesión de la app Android | Acceso con usuario y contraseña. La sesión se guarda cifrada y puede restaurarse sin Internet tras el primer acceso. El usuario puede cerrar sesión desde Perfil. |
| PB-14 | Creación de reportes offline | SOS, Check-in y Reportar peligro se registran en Room antes de confirmar. La app conserva los pendientes e incorpora referencias de ubicación cuando hay una lectura válida. |
| PB-15 | Recepción de lotes en el Nodo | El Nodo valida, deduplica y persiste mensajes y recepciones. Android registra `ACK_NODE` después de validar la respuesta. |
| PB-16 | Historial personal y avisos | Android recupera el historial autenticado de la cuenta y descarga los avisos disponibles mediante cursores. |
| PB-17 | Consultas web de reportes | El Centro de Comando incorpora consulta de reportes, filtros, detalle y recepciones del Nodo. La validación conjunta está en PB-04. |
| PB-18 | Cola de salida del Nodo | El Nodo guarda y reintenta lotes dirigidos a la central. El receptor central y la integración real están en PB-09. |
| PB-35 | Protocolo de intercambio y retransmisión | El motor usa el formato v1, intercambia inventarios, transfiere faltantes, comprueba UUID y contenido, prioriza P1–P5 y aplica vencimiento y saltos. Nearby y Room se integran con el motor. La demostración física se sigue en PB-05. |
| PB-36 | Trazabilidad técnica básica | Android conserva estados y acuses por separado. El Nodo registra recepciones y la web consulta sus datos. Los avances, las asignaciones y el estado humano de atención se siguen en PB-07 y PB-23. |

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

El cierre requiere aceptación del ítem, prueba en el entorno correspondiente y PR aprobado. Para el MVP también se necesita un APK, una web de producción, guías y evidencia del recorrido de extremo a extremo.

La validación registrada cubre creación y reapertura offline en el emulador (CP-01 a CP-03), relevo con Room y transporte controlado (CP-05 a CP-09, CP-12), recuperación de red hacia FastAPI y PostgreSQL (CP-17, CP-18) y consulta de los mismos UUID y acuses en la web tras reconectar (CP-21, CP-22). Para el piloto quedan las pruebas físicas y por LAN. [Cómo repetir las pruebas de Android](android/integracion-movil.md#pruebas).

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
