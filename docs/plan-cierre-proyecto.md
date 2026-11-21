# Plan de cierre e integración de RESILIA

Actualización: **14 de noviembre de 2026**. Base de código revisada: [`5ad04eb`](https://github.com/JosePeredaCarranza/Resilia/tree/5ad04eb97f8fc244b62fa5868d1a8c28aea839f0).

Este documento reúne el trabajo técnico pendiente para completar el MVP y las correcciones de los features publicados. Distingue las funciones implementadas, las integraciones pendientes, los defectos reproducidos y las decisiones que todavía requieren acuerdo técnico.

**El reparto de todas las interfaces móviles y web se mantiene como lo organizó José. Aquí no se reasignan pantallas ni componentes visuales.**

El equipo está integrado por José Pereda, Renzo Ccente, Arnol, Erick, Robert Paredes y Romeo Trujillo. Erick y Robert son integrantes distintos. Cada corrección corresponde al autor original del feature; el trabajo nuevo se organiza considerando esas correcciones y las interfaces ya asignadas.

Publicar este plan no marca sus tareas como terminadas ni aprueba automáticamente las decisiones pendientes del contrato v1. Las tareas nuevas y las correcciones se registran y verifican conforme al flujo del repositorio.

## Contenido

- [Plan de trabajo pendiente](#plan-de-trabajo-pendiente): responsabilidades, entregables, dependencias, sprints, decisiones y criterios para completar el MVP.
- [Correcciones por autor](#correcciones-por-autor-de-los-features-publicados): hallazgos, archivos, reproducción y pruebas de aceptación de cada feature.
- [Reglas de colaboración](../README.md#flujo-de-trabajo).
- [README anterior, conservado íntegro](historico/readme-2026-11-14.md).

Las prioridades de corrección se interpretan así: **P1**, bloquea una integración o afecta datos/confirmaciones/confianza; **P2**, fallo funcional o ajuste necesario para cerrar la integración; **P3**, mantenimiento. Los asuntos marcados como pendientes de integración o detectados por lectura no se presentan como fallos ya reproducidos en dispositivos.

## Regla de sesión acordada para J1

La sesión móvil debe ser indefinida y persistente, restaurarse al reiniciar la app o el teléfono y permitir el acceso local sin Internet. El usuario puede cerrarla voluntariamente desde Perfil. La revocación excepcional se realiza manualmente a petición del titular, por ejemplo por pérdida del dispositivo; no hay cierres automáticos por tiempo o inactividad.

El [contrato de autenticación y almacenamiento móvil](android/autenticacion.md) documenta la implementación, el cierre offline y la cola de revocaciones. El [README del nodo](../nodo-unmsm/README.md#sesiones-y-revocación-manual) describe la actualización del esquema y la herramienta manual. Seguimiento: [J1 — Issue #34](https://github.com/JosePeredaCarranza/Resilia/issues/34).

## Plan de trabajo pendiente

**Actualización móvil — 20/11/2026, [Issue #49](https://github.com/JosePeredaCarranza/Resilia/issues/49):** José asumió la integración móvil pendiente con autorización expresa, conservando el reparto de interfaces y la autoría de los features anteriores. Esta entrega conecta SOS/Check-in, ViewModels, Room, motor/Nearby, servicio foreground y HTTP con el nodo. Corrige JCS, acuses atómicos/idempotentes y añade descarga persistente de avisos y consulta privada de acuses. La [evidencia y pendientes móviles](android/integracion-movil.md) distinguen pruebas en emulador de validación Nearby física. No cierra automáticamente tareas R1/R2, pantallas faltantes, cuotas ni la demostración final. La revisión histórica por autor que sigue se conserva como referencia de sus hallazgos.

**Entrega de servicios J3 — [Issue #42](https://github.com/JosePeredaCarranza/Resilia/issues/42):** el [contrato de sesión web](web/sesion-servicios.md) documenta login/cuenta/cierre, persistencia local, revocaciones pendientes, permisos y cliente autenticado para J2. El consumo desde las pantallas conserva sus responsables; las consultas necesitan integrar la API del PR #41. La entrega no marca realizada la conexión de la interfaz ni las operaciones de R3.

### 1. Alcance y situación real

La meta es completar el MVP documentado: aplicación Android que funciona sin Internet, retransmisión P2P, nodo universitario, servidor central, centro de comando web y demostración integrada con pruebas y documentación. No se añade una aplicación iOS, integración productiva con servicios de emergencia ni garantía de entrega cuando no existen contactos de red.

Hay una base aprovechable: proyecto Android, modelos, persistencia Room, transporte Nearby, motor P2P con pruebas aisladas, login por usuario y contraseña, Inicio y Perfil con datos locales, recursos de marca, backend del nodo con autenticación e ingreso persistente de lotes y una primera interfaz web.

**Tener los módulos por separado todavía no demuestra el funcionamiento del sistema completo.** Faltan los adaptadores entre transporte, motor y Room, la sincronización HTTP, las consultas y operaciones del centro de comando, el servidor central y las pruebas entre componentes. El avance y la responsabilidad de las interfaces se gestionan mediante el reparto de José.

La interfaz web todavía incorpora datos de demostración y cambios locales. El servidor externo contiene únicamente `.gitkeep`. El contrato de integración sigue marcado como propuesta no aprobada. Estos puntos impiden considerar terminado el proyecto aunque las tareas iniciales estén cerradas.

### 2. Criterio de equilibrio

- Arnol, Erick, Renzo y José mantienen las responsabilidades técnicas móviles. José y Renzo participan también en servicios e integración web, sin reasignar interfaces.
- Robert asume backend, confianza y servidor central; Romeo asume integración de datos web, pruebas de ese enlace y despliegue. Se aprovecha lo ya construido.
- La carga considera lógica, integración, operación, trabajo ya integrado y las interfaces que José ya asignó. Esta propuesta no establece cantidades de pantallas por integrante.
- Cada responsable entrega pruebas, documentación y evidencia de su propio componente. La revisión y la demostración final se reparten; no recaen solamente en José.
- Las correcciones de features publicados corresponden a su autor original y se priorizan antes de ampliar funciones dependientes. El detalle está en el [informe de correcciones](#correcciones-por-autor-de-los-features-publicados); esa carga también se considera al secuenciar el trabajo nuevo.
- Las tareas web de José y Renzo se secuencian con su trabajo móvil. No se presupone que tengan el doble de disponibilidad.
- Este es un reparto inicial por complejidad. Al cerrar el primer bloque se revisa el esfuerzo real y se redistribuyen tareas aún no iniciadas si un componente resulta sustancialmente mayor.

### 3. Responsabilidades y entregables

#### José Pereda: sesión, consultas del nodo y sincronización central

| Tarea | Trabajo pendiente | Entrega verificable |
|---|---|---|
| J1. Cuenta y sesión móvil | Implementar persistencia y restauración de sesión, cierre de sesión y política de ingreso sin conexión después de reiniciar. Exponer los datos de cuenta mediante servicios consumibles por las interfaces existentes. | Reiniciar la aplicación respeta la política aprobada. Cerrar sesión elimina el acceso autenticado. Los servicios devuelven los datos reales de la cuenta. |
| J2. Consultas y actualizaciones del nodo | Implementar consultas de reportes, detalle, eventos y resumen para web. Implementar `GET /v1/sync/updates` para los elementos del flujo móvil acordado, con permisos y cursores. | Web consulta reportes reales. Android obtiene avisos y comprobantes por su flujo de sincronización. Los cursores no provocan pérdidas ni duplicados lógicos. |
| J3. Servicios de sesión y permisos web | Implementar cliente HTTP autenticado, persistencia y restauración de sesión indefinida y política de permisos. Proporcionar estos servicios a quienes ya tienen asignadas las interfaces web. | Las solicitudes incluyen la autenticación correspondiente; el servidor rechaza operaciones restringidas. El cliente expone errores de sesión identificables, sin redefinir la interfaz. |
| J4. Salida persistente del nodo | Implementar la cola de sincronización nodo → central, reintentos, resultados por mensaje y almacenamiento de `ACK_CENTRAL`. Consumir las actualizaciones de vuelta que defina el contrato. | Un lote pendiente sobrevive al reinicio del nodo. Al volver Internet se sincroniza sin duplicar registros y sin confundir recepción local con central. |

José coordina los contratos de API del nodo, pero no asume automáticamente las pruebas, documentación o integración de los módulos ajenos.

**Primera entrega de J2 — [Issue #40](https://github.com/JosePeredaCarranza/Resilia/issues/40):** se implementan consultas de mensajes persistidos, detalle, recepciones y resumen en `/v1/reports`, con filtros, paginación y acceso para `OPERATOR`/`ADMIN`. El [contrato administrativo](backend/consultas-reportes.md) define su consumo y sus límites. La integración web de T1, J3 y la descarga móvil `/v1/sync/updates` siguen pendientes; esta entrega no marca J2 completo ni añade estados de atención de R3.

#### Renzo Ccente: protocolo persistente y datos de trazabilidad

| Tarea | Trabajo pendiente | Entrega verificable |
|---|---|---|
| C1. Consultas locales y estado del mensaje | Exponer consultas Room para mensajes propios, pendientes, vencidos y comprobantes, reutilizando los DAO existentes. Definir una interpretación común de sus estados. | Los consumidores obtienen datos persistidos y coherentes después de reiniciar; un acuse de transporte y la atención de una emergencia se distinguen. |
| C2. Puertos P2P e integración con Room | Adaptar los puertos del motor a la ejecución asíncrona y conectarlos con el adaptador persistente que entrega Robert como responsable de Room. Acordar pendientes y confirmaciones sin bloquear el hilo principal. Cada autor corrige su módulo. | El motor utiliza la base real. Un cierre del proceso conserva mensajes y pendientes; un fallo de escritura impide emitir un acuse de recepción satisfactoria. |
| C3. Política de propagación | Integrar prioridades, vencimiento, máximo de saltos, reintentos y acuses. Unificar el cálculo de saltos entre motor y mapper; consumir el resultado del verificador de autenticidad de Erick. | En A → B → C, cada transferencia suma un único salto. Se mantiene UUID y contenido; no se reenvían mensajes vencidos ni se inventan acuses. |
| C4. Adaptador de trazabilidad y prueba multihop | Normalizar eventos y estados devueltos por J2 en un servicio de datos web, para que lo consuma quien tenga asignada su interfaz. Preparar y ejecutar con Arnol la prueba de tres teléfonos y pérdida de acuses. | El servicio distingue `ACK_PEER`, `ACK_NODE` y `ACK_CENTRAL`. La evidencia muestra retransmisión real con A y C sin conexión directa y reintentos sin duplicados lógicos. |

#### Arnol: transporte real y sincronización Android

| Tarea | Trabajo pendiente | Entrega verificable |
|---|---|---|
| A1. Adaptador de transporte | Conectar el contrato del motor con el envío asíncrono y la recepción de Nearby. Gestionar resultados, cancelación, fallos y distribución de eventos sin bloquear el hilo principal. | El motor conoce el resultado real del transporte y recibe los paquetes completos. Un intento de envío no se interpreta automáticamente como entrega confirmada. |
| A2. Ciclo de conexión Nearby | Integrar permisos, descubrimiento, desconexión, reconexión y ciclo de vida. Aplicar el mecanismo de autenticación de pares que se apruebe, coordinando cualquier interacción visual con su responsable existente. | Dos teléfonos intercambian mensajes sin Internet. Las conexiones se recuperan de forma controlada y respetan la política de autenticación aprobada. |
| A3. Sincronización HTTP móvil | Implementar envío de lotes y descarga de actualizaciones contra nodo y central según conectividad; trabajo persistente, reintentos y cursores separados por destino. | Con Wi-Fi local y sin Internet, el teléfono llega al nodo sin depender de `adb reverse`. Con Internet usa la ruta central aprobada. Guarda cada elemento antes de avanzar el cursor. |
| A4. Conectividad en dispositivos | Validar permisos y comportamiento en los Android disponibles, cambios de red, suspensión y reinicio. Documentar la configuración LAN y las limitaciones reales de ejecución en segundo plano. | Pruebas reproducibles en teléfonos físicos y guía que permite configurar la comunicación local sin depender del entorno de desarrollo de una sola persona. |

#### Erick: creación local, preferencias y confianza en Android

| Tarea | Trabajo pendiente | Entrega verificable |
|---|---|---|
| E1. Validaciones y preferencias | Implementar reglas de dominio para los datos de SOS, check-in y peligro; persistencia de las preferencias ya previstas y su aplicación a los servicios correspondientes. Exponer resultados a los responsables de interfaz. | Los datos inválidos se rechazan con errores identificables. Las preferencias persisten y modifican únicamente los comportamientos acordados. |
| E2. Creación local compartida | Crear un caso de uso sencillo para SOS, check-in y peligro: UUID, fecha UTC, identidad acordada, payload, prioridad y vencimiento según política; ubicación opcional y escritura Room antes de encolar. | Los tres formularios comparten las reglas sin duplicarlas. Una falta de ubicación no produce coordenadas falsas ni bloquea injustificadamente el registro local. |
| E3. Confianza móvil y avisos | Integrar la verificación criptográfica y el almacenamiento de claves de confianza acordados con Robert. Aplicar el resultado en avisos y comprobantes; implementar notificaciones y preferencias ya previstas. | La presencia de una firma no basta para mostrar “verificado”. Una clave desconocida y una firma inválida reciben el tratamiento definido por el contrato. |
| E4. Pruebas funcionales offline | Verificar casos de uso de creación, lectura, validaciones, preferencias y reinicio sin red. Consolidar la guía de funcionamiento móvil con aportes de los otros tres y de los responsables de interfaz. | Guía y evidencia de los flujos móviles offline. Las pruebas de los módulos de José, Renzo y Arnol siguen siendo responsabilidad de sus autores. |

#### Robert Paredes: servidor central, confianza y operaciones del backend

Se reutiliza el trabajo Room ya aportado. Este bloque corresponde al backend y su operación.

| Tarea | Trabajo pendiente | Entrega verificable |
|---|---|---|
| R1. Servidor central | Implementar FastAPI/PostgreSQL, configuración, salud, ingreso de lotes compatible con v1, deduplicación y autenticación de clientes y nodos. | Acepta lotes y devuelve resultados por mensaje con `ACK_CENTRAL` únicamente después de persistir. Repetir un envío no crea otro mensaje lógico. |
| R2. Confianza y comprobantes | Definir con el equipo y aplicar autorización, claves confiables, provisión y revocación adecuadas al MVP. Implementar firma y validación de avisos y comprobantes autorizados y su distribución. | Nodo, central y móvil comparten vectores de prueba de autenticidad. Existe un procedimiento documentado para configurar y retirar una clave sin subir secretos al repositorio. |
| R3. Operaciones y esquema | Implementar modelos, migraciones y API para estado de atención, brigadas, recursos, asignaciones y publicación de avisos oficiales del alcance aprobado. Acordar los DTO con José y Romeo. | Los cambios del operador se validan y persisten. Los avisos autorizados están disponibles para el flujo de actualizaciones. Los estados de atención son independientes de los acuses de transporte. |
| R4. Persistencia y recuperación | Definir migraciones y respaldo/restauración; pruebas de rechazo, permisos, transacciones e idempotencia. Preparar con José las interfaces de sincronización de vuelta y con Romeo la operación de los servicios. | Se puede crear y restaurar una instalación de prueba siguiendo instrucciones. No se pierde información aceptada ante un reinicio normal; se documentan límites y recuperación. |

#### Romeo Trujillo: integración de datos web y entrega desplegable

Los servicios y adaptadores de este bloque se entregan a quienes ya tienen asignadas las interfaces web. No se reasignan paneles, tablas, mapas ni formularios.

| Tarea | Trabajo pendiente | Entrega verificable |
|---|---|---|
| T1. Consultas web con datos reales | Implementar la capa de consulta de resumen, filtros y listados contra J2; separar los datos de prueba del flujo normal y proporcionar los datos geográficos que requiera la solución offline aprobada. | El cliente obtiene reportes persistidos en el nodo. Los fallos del mapa externo no impiden consultar los datos locales a través de los servicios. |
| T2. Cliente de operaciones web | Implementar servicios para atención, brigadas, recursos y asignaciones contra R3, con la sesión de José. Exponer estados de petición y errores para las interfaces ya asignadas. | Una operación se considera confirmada después de la respuesta del servidor. La consulta posterior recupera el cambio persistido. |
| T3. Cliente de avisos y pruebas del enlace web | Implementar servicios de publicación y consulta de avisos contra R2/R3; conservar la autenticidad devuelta por backend. Probar autenticación, errores, reintentos seguros y persistencia del enlace web/API. | Las pruebas demuestran publicación autorizada y rechazo de operaciones no permitidas. El cliente no convierte la mera presencia de una firma en autenticidad verificada. |
| T4. Despliegue y entrega | Preparar configuración reproducible de web, nodo y central con Robert: variables, Docker/Compose, acceso LAN, TLS del entorno acordado, verificación automática y guía de instalación. Consolidar el paquete de demostración. | Otra persona instala los componentes con la guía. La compilación de producción web funciona, las verificaciones pertinentes se ejecutan y el entorno permite repetir la demostración integrada. |

### Avance por sprint

El contenido de los sprints permite ordenar los pendientes; no hay una fecha oficial de inicio que permita asignar semanas de calendario. El código tiene avances en varios sprints y todavía no acredita el cierre integrado de esas etapas.

| Sprint | Contenido del plan | Situación al revisar la base |
|---|---|---|
| 1 | Definición y arquitectura | Hay documentación y modelos; el contrato v1 mantiene decisiones pendientes y estado de propuesta. |
| 2 | Uso móvil offline | Room y la base móvil están disponibles; faltan casos de uso completos, sesión offline e integración de las funciones con sus interfaces ya asignadas. |
| 3 | P2P directo | Nearby existe como módulo; falta demostrar su integración con motor y almacenamiento en teléfonos reales. |
| 4 | Store-and-Forward y multihop | Hay motor con pruebas aisladas; faltan corregir incompatibilidades, persistir sus estados y probar retransmisión real y recuperación. |
| 5 | Nodo, backend y web | El nodo autentica y recibe lotes; faltan consultas, operaciones, sincronización y web con datos reales. El central sigue pendiente. |
| 6 | Seguridad, integración y entrega | Faltan confianza completa, validación conjunta, despliegue, manuales, evidencia e informe/demostración final. |

La prioridad inmediata es corregir las incompatibilidades de los módulos existentes y cerrar sus enlaces antes de considerar terminados los sprints correspondientes.

### 4. Orden de ejecución y dependencias

1. **Cerrar decisiones y contratos técnicos.** Los seis revisan el contrato v1; José documenta las consultas del nodo, Robert las operaciones y confianza, Renzo los estados del protocolo y Arnol el intercambio asíncrono. Erick participa en los payload de mensajes y Romeo en los DTO web. Se acuerdan ejemplos pequeños compartidos antes de escribir clientes incompatibles.
2. **Completar uso local.** Erick entrega E2 primero para habilitar la creación local compartida; Renzo expone las consultas persistentes y José resuelve J1. Los responsables de interfaz consumen esos servicios según el reparto existente. En paralelo, Robert inicia central/operaciones y Romeo prepara el consumo real de las API definidas.
3. **Integrar P2P persistente.** Renzo y Arnol conectan motor, Room y Nearby. Erick conecta el verificador de confianza cuando R2 esté disponible. Primero dos teléfonos; después tres y recuperación tras fallos.
4. **Conectar móvil, nodo y web.** José entrega consultas/actualizaciones, Arnol conecta HTTP y Romeo/Renzo entregan los adaptadores de datos web a los responsables de interfaz existentes. Se valida una emergencia creada offline que llega al nodo por la red local y aparece en web.
5. **Cerrar central y retorno.** Robert entrega ingreso central y avisos/comprobantes; José conecta la cola del nodo. Arnol completa las rutas móviles. Se verifica recuperación de Internet y sincronización sin duplicados.
6. **Cerrar entrega conjunta.** Cada autor aporta pruebas y documentación; Romeo integra instalación, Erick la guía móvil, Robert la operación de bases y José/Renzo/Arnol la evidencia de sus enlaces. Los seis preparan y ensayan la exposición final.

Este orden corresponde al contenido de los sprints del plan: uso móvil offline (2), P2P directo (3), retransmisión (4), nodo/backend/web (5) y seguridad/integración/entrega (6). La seguridad se diseña desde el primer bloque. No es correcto declarar un sprint terminado por la presencia de sus carpetas ni asignar semanas de calendario sin la fecha oficial de inicio.

### 5. Criterio común para declarar terminado el MVP

- Los servicios se integran con las interfaces ya asignadas, respetando los diseños y recursos proporcionados; la comprobación conjunta incluye datos reales y funciones principales conectadas.
- Un móvil crea SOS, check-in y peligro sin red, los guarda y los recupera tras reiniciar.
- Se demuestra A → B → C con teléfonos físicos, sin contacto directo A/C, conservando UUID, contenido y prioridad; cada transferencia cuenta un salto.
- Se comprueban deduplicación, vencimiento, límite de saltos, pérdida de acuses y reinicio. Un fallo de almacenamiento no genera acuse satisfactorio.
- Un teléfono llega al nodo por Wi-Fi local sin Internet. El nodo persiste y devuelve resultados reales; web muestra el reporte recibido.
- Al recuperar Internet, la cola del nodo llega al central sin duplicados. La ruta móvil directa al central se prueba según el escenario de conectividad del plan.
- Los estados `ACK_PEER`, `ACK_NODE`, `ACK_CENTRAL` y atención de la emergencia se distinguen correctamente.
- Los avisos/comprobantes vuelven al móvil, se guardan antes de avanzar cursores y siguen disponibles offline. La redistribución P2P respeta sus reglas.
- El operador cambia estados y asignaciones con persistencia y permisos. Las consultas locales tienen una alternativa útil cuando el mapa externo no carga.
- Los mensajes oficiales solo aparecen como verificados después de validar firma y autorización. Se prueban solicitudes no autorizadas y no se publican secretos.
- Se entregan APK instalable, web de producción, configuración de servicios, migraciones, manuales y evidencia de la demostración. El informe y la exposición incluyen aportes de los seis.

La demostración principal será: **SOS offline → intermediarios P2P → nodo local → web → sincronización central al volver Internet → comprobante o aviso de retorno al móvil**. Se usan datos de prueba identificados como tales, sin mezclarlos con el flujo normal del producto.

### 6. Decisiones y recursos pendientes

| Decisión o recurso | Quién prepara la propuesta | Condición antes de implementar |
|---|---|---|
| TTL, máximo de saltos, retención, tamaño de lotes y tolerancia de reloj | Renzo y Robert, con José | Valores explícitos y consistentes; no inventarlos por pantalla. |
| Política de sesión e identidad móvil offline | José y Erick | Definir qué identifica al dispositivo, qué al usuario y qué acciones se permiten tras reiniciar sin red. |
| Confianza, autenticación Nearby y distribución de claves | Robert, Arnol y Erick | Aprobar el mecanismo y sus pruebas; no añadir una interfaz nueva sin diseño. |
| DTO administrativos y permisos de operadores | Robert, José y Romeo | Contrato de consultas y operaciones; no usar el flujo móvil de actualizaciones como sustituto indefinido de toda la API web. |
| Pantallas o rutas sin diseño disponible | Responsable de la función | Obtener el diseño o una decisión explícita. No inventar pantallas ni recursos gráficos. |
| Google y recuperación de contraseña | José para clientes; Robert para servidor | Siguen pendientes de configuración externa. El alcance autorizado primero es usuario y contraseña; ampliar requiere los datos de configuración y aprobación correspondientes. |
| Alojamiento central, dominio y certificados | Romeo y Robert | Definir el destino real del despliegue y su configuración. |
| Archivos o imágenes adjuntas a reportes | Equipo | El contrato v1 actual no define este transporte. No incorporarlo al MVP sin acordar su alcance y formato. |

### 7. Revisión y seguimiento

**Primera entrega J4 — [Issue #44](https://github.com/JosePeredaCarranza/Resilia/issues/44):** se implementan cola transaccional, recuperación de pendientes, worker HTTP v1, reservas persistentes, reintentos y registro separado de `ACK_CENTRAL`. El [contrato de salida del nodo](backend/sincronizacion-central.md) documenta operación y límites. La verificación usa centrales de prueba; el enlace real depende de R1/R2 de Robert. El retorno de avisos/comprobantes y su descarga móvil siguen pendientes; esta entrega no declara J4 completo.

Cada paquete se convierte en tareas pequeñas con responsable, dependencia y criterio de aceptación. No se agrupa todo el trabajo de una persona en un PR enorme.

Se mantiene el flujo del README: Issue antes de programar, rama temporal `feature/...`, `fix/...` o `docs/...`, PR hacia `main` y aprobación de otro integrante. Ningún responsable aprueba su propio trabajo.

Revisiones de integración sugeridas: José y Robert para API/sincronización; Renzo y Arnol para protocolo/transporte; Erick revisa casos de uso móviles y Romeo el enlace web/API. Los responsables de interfaz verifican sus propios flujos según el reparto de José. En seguridad y persistencia participa además alguien que no haya escrito el módulo. Estas revisiones complementan las pruebas del autor.

El seguimiento utiliza estados verificables: pendiente, en desarrollo, revisión, integrado y probado de extremo a extremo. Un PR integrado puede seguir pendiente de prueba conjunta.

### 8. Fuentes del plan

- Plan local `RESILIA_Gestion_Proyecto_Integrado.pdf`: alcance MVP, conectividad, sprints y criterios de demostración.
- [README revisado en main](https://github.com/JosePeredaCarranza/Resilia/blob/5ad04eb/README.md): tecnologías, responsabilidades iniciales y reglas de colaboración.
- [Contrato v1 revisado](https://github.com/JosePeredaCarranza/Resilia/blob/5ad04eb/docs/protocols/contrato-integracion-v1.md): mensajes, confirmaciones, sincronización y decisiones aún pendientes de aprobación.
- Código de Android, nodo, web y servidor externo en el mismo commit: diferencia entre módulos disponibles y funciones todavía sin integrar.
- El reparto de interfaces realizado por José es la referencia para sus responsables. Esta propuesta no lo reemplaza ni añade una nueva distribución de Figma.

## Correcciones por autor de los features publicados

La revisión conserva el reparto de interfaces. La autoría se comprobó mediante PR e historial Git. Se distinguen defectos confirmados, riesgos detectados por lectura y trabajo de integración pendiente; una función ya declarada pendiente no se presenta como regresión de otra que sí cumplió su alcance.

### 1. Autoría comprobada

| Responsable | Feature y evidencia |
|---|---|
| Arnol | [PR #6: Nearby](https://github.com/JosePeredaCarranza/Resilia/pull/6), rama `feature/nearby-transfer`. PR de `arnolCP`; implementación atribuida a `arnol-condori` en Git. |
| Renzo Ccente | [PR #7: motor P2P](https://github.com/JosePeredaCarranza/Resilia/pull/7), rama `feature/p2p-message-forwarding`, autor `RenzoCce`. |
| Robert Paredes | [PR #12: Room](https://github.com/JosePeredaCarranza/Resilia/pull/12), rama `feature/room-messages`, autor `robertparedes15`; commit de implementación de Robert Erick Paredes Flores. Es distinto del integrante Erick. |
| Romeo Trujillo | [PR #13: centro de comando](https://github.com/JosePeredaCarranza/Resilia/pull/13) y [PR #18: estilo institucional](https://github.com/JosePeredaCarranza/Resilia/pull/18), autor `romeopiero45-hash`. |
| José Pereda | PR #2/#3 (base y modelos), [#15 (login)](https://github.com/JosePeredaCarranza/Resilia/pull/15), [#17 (nodo)](https://github.com/JosePeredaCarranza/Resilia/pull/17), [#19 (ingreso de lotes)](https://github.com/JosePeredaCarranza/Resilia/pull/19), #21/#23/#25 (imagen, Inicio/Perfil y marca) y #27 (compatibilidad de dependencias web). |
| Erick | La [tarea #5](https://github.com/JosePeredaCarranza/Resilia/issues/5), de `Erick-de-la-cruz`, sigue abierta. No se encontró un PR suyo ni una rama publicada correspondiente en este repositorio durante la revisión. No hay un feature suyo cerrado que pueda recibir hallazgos en esta base. |

La autoría se contrastó con los PR y el historial de los archivos. Que José haya integrado un PR no cambia quién implementó el feature.

### 2. Verificación realizada y sus límites

| Comprobación | Resultado |
|---|---|
| Android: `:app:testDebugUnitTest :app:assembleDebug --offline` | Compilación correcta; **70 pruebas unitarias, cero fallos**. |
| Nodo: pruebas existentes con dependencias aisladas | **11 pruebas aprobadas**, usando los fixtures SQLite del proyecto. Una advertencia de deprecación de las dependencias de prueba. |
| Web: `npm run build` | Correcto. |
| Web: `npm run lint` | **Falla:** error `react-hooks/set-state-in-effect` en `App.tsx:91` y advertencia de dependencia del efecto. |
| Reproducción Java sobre clases compiladas del proyecto | Hash distinto entre Room y motor; doble salto; acuses duplicados y escritura parcial; aceptación de UTF-8 inválido/JSON corrupto; firma de longitud inválida aceptada por el validador P2P; error de deserialización del login sin traducir. |
| Reproducción de la expresión de mezcla web | Descarta actualizaciones del mismo UUID y conserva duplicados dentro de una página. |
| Rutas y CORS del nodo mediante TestClient | `/v1/sync/updates` devuelve 404. Preflight de login desde origen web devuelve 405, sin `Access-Control-Allow-Origin`. |

Las reproducciones de acuses usan el repositorio real con un DAO controlado para observar sus llamadas y simular un fallo. No sustituyen una prueba transaccional instrumentada con Room. Esta revisión no ejecutó la retransmisión en teléfonos físicos, pruebas instrumentadas Android ni una nueva prueba contra PostgreSQL. La compilación correcta no acredita esas integraciones.

Las comprobaciones se ejecutaron en un entorno de revisión aislado. Esta actualización publica los resultados y los casos de reproducción; no incorpora los programas de diagnóstico ni sus dependencias al código del proyecto.

### 3. Corrección compartida de saltos: cada autor corrige su lado

**INT-01 — P1: un solo enlace termina contado como dos saltos. Reproducido.**

- Renzo incrementa en `PropagationPolicy.prepareForForward`, línea 41, usado por `P2pEngine.sendPacket`.
- Robert incrementa nuevamente en `MessageMapper.toEntity`, línea 26.
- Al pasar el paquete por las dos clases actuales: origen `0` → salida del motor `1` → almacenamiento Room `2`.
- Con `max_hops = 1`, el flujo actual además puede rechazar en `receivePeerPacket` el primer envío, porque llega con el incremento ya realizado.

El contrato documenta el incremento al recibir: A guarda `0`, B `1`, C `2`. **Renzo debe ajustar la preparación/envío y sus fakes/pruebas a esa convención. Robert debe conservar una única aplicación del incremento en recepción, revisar el límite y probar su adaptador con la salida real del motor.** Si el equipo cambia la convención, debe actualizar el contrato y ambos módulos en conjunto antes de integrar.

Aceptación: prueba motor + persistencia con A → B → C; comprobar `0/1/2`, recepción del primer salto con máximo `1`, conservación de la ruta menor y entrega a API cuando se alcanza el límite sin reenviar a otro Android. No basta una prueba solo con el almacén en memoria.

Fuentes: `android/app/src/main/java/com/resilia/app/core/p2p/domain/PropagationPolicy.kt:32`, `core/p2p/domain/P2pEngine.kt:505`, `data/local/entity/MessageMapper.kt:26`, `data/repository/MessageRepository.kt:72`; contrato, sección 6.

### 4. Robert: correcciones del feature Room, PR #12

#### ROB-01 — P1: el hash almacenado no cumple JCS en todos los casos

**Reproducido.** `MessageContentHasher` ordena claves, pero serializa cada número con `JsonPrimitive.toString()`. El motor y el nodo utilizan canonicalización JCS. Para el mismo SOS con `accuracy_m: 1.0` se obtuvo:

- Motor/nodo: `9ec646f2ac087933627cf417222dcc4517a888581f0714e0316610e8f37440a8`.
- Room: `c6b123772a92ffa4819538a4786979a43c7b1bae2b3c3ac3ac22625c7940e47c`.

JCS representa ese valor como `1`; Room conserva `1.0`. Las formas numéricamente equivalentes pueden convertirse en conflictos de UUID o anuncios de inventario incompatibles.

Corrección: Robert debe sustituir la canonicalización propia por la implementación compartida que cumpla JCS y definir cómo recalcular los hashes ya almacenados si se conserva esa base. Renzo aporta los vectores de su motor; José compara con Python. La corrección del almacenamiento sigue siendo de Robert.

Aceptación: el mismo mensaje produce los mismos bytes canónicos y SHA-256 en Room, motor y nodo; incluir números equivalentes, exponentes, cero negativo, Unicode y claves con distinto orden. Reenviar el mismo UUID y contenido equivalente devuelve `ALREADY_PRESENT`.

Fuente: `android/app/src/main/java/com/resilia/app/data/local/hash/MessageContentHasher.kt:37`.

#### ROB-02 — P1: acuse y estado no se escriben de forma atómica

**Reproducido con DAO controlado.** `recordDeliveryAck` actualiza primero el contador/flag y luego inserta el evento, mediante operaciones separadas. Si la segunda escritura falla, queda un acuse reflejado en el mensaje sin su evento. La reproducción dejó un incremento y cero eventos.

Corrección: Robert debe llevar la operación completa a una transacción Room que actualice estado y evento conjuntamente. Una anotación en un método ordinario del repositorio no sustituye la transacción real del DAO/base.

Aceptación: forzar el fallo de inserción del evento con Room y comprobar rollback del contador/flag; probar también el caso satisfactorio y reiniciar después del commit.

Fuente: `android/app/src/main/java/com/resilia/app/data/repository/MessageRepository.kt:113`.

#### ROB-03 — P2: el mismo ACK_PEER se cuenta varias veces

**Reproducido.** Dos llamadas con el mismo mensaje, receptor y comprobante producen dos incrementos y dos eventos. `ReceiptEventEntity` solo tiene una clave primaria autogenerada; no impone la identidad lógica del acuse.

Corrección: Robert debe acordar una clave de idempotencia por ámbito y receptor/comprobante, insertar sin duplicar e incrementar únicamente cuando corresponda a una recepción nueva. Distinguir un evento de recepción de un acuse obtenido de otro par.

Aceptación: repetir el mismo acuse, incluso después de reiniciar o concurrentemente, conserva el conteo de pares y el evento lógico. Acuses de dos pares distintos sí se distinguen. Node y central siguen siendo independientes.

Fuentes: `data/repository/MessageRepository.kt:120`, `data/local/dao/MessageDao.kt:68`, `data/local/entity/ReceiptEventEntity.kt:27`, dentro del paquete Android anterior.

### 5. Renzo: correcciones del motor P2P, PR #7

Además de INT-01:

#### REN-02 — P2: la validación de firma difiere del nodo

**Reproducido.** Una firma `Ed25519` con `value: "abc"` pasa el validador P2P y el nodo la rechaza como `INVALID_SIGNATURE`. El motor solo comprueba caracteres Base64URL; el nodo comprueba decodificación, representación canónica y longitud de 64 bytes.

Corrección: Renzo debe alinear la validación de representación y los códigos de rechazo con el nodo. Esto no equivale a implementar todavía toda la gestión criptográfica de claves.

Aceptación: vectores compartidos Android/Python para Base64URL inválido, longitud incorrecta, clave desconocida y firma con representación correcta. Una clave desconocida no se transforma automáticamente en firma inválida.

Fuente: `android/app/src/main/java/com/resilia/app/core/p2p/domain/PacketValidator.kt:157`.

#### REN-03 — P2: contrato de los puertos pendiente de integración real

**Pendiente de integración, no fallo de las pruebas aisladas.** `P2pTransport.send` y `MessageStore` son síncronos, mientras Nearby y Room exponen operaciones suspendidas. El único `MessageStore` implementado es el de memoria; la aplicación no instancia el motor real.

Renzo debe definir y adaptar los puertos del motor a la ejecución asíncrona y serializada acordada. Arnol entrega el adaptador de transporte; Robert, el de persistencia. José conecta las dependencias de la aplicación. Evitar resolverlo bloqueando el hilo de UI o devolviendo éxito antes de conocer el resultado pertinente.

Aceptación: el motor ejecuta el ciclo completo sobre Nearby y Room, conserva pendientes al reiniciar y no emite un ACK satisfactorio cuando la persistencia falla. Las pruebas incluyen el adaptador real.

#### REN-04 — P3: reducir responsabilidades del motor

`P2pEngine.kt` tiene 678 líneas. El README pide refactorizar o justificar archivos de más de 500 líneas. Renzo debe separar responsabilidades claras —por ejemplo, negociación, inventario y entrega— conservando el comportamiento y las pruebas. Esta mejora se programa después de corregir la interoperabilidad; no se persigue dividir líneas artificialmente.

El código actual ya contiene negociación HELLO y ordenamiento de prioridades tras reunir el inventario. Aunque la descripción del PR aún los enumera como pendientes, **no se vuelven a reportar como ausentes**.

### 6. Arnol: correcciones de Nearby, PR #6

#### ARN-01 — P1: UTF-8 inválido se convierte en otro contenido

**Reproducido.** `String(bytes, UTF_8)` sustituye bytes inválidos por el carácter de reemplazo. La trama puede conservar forma JSON y llegar al motor con el texto modificado, aunque los bytes originales debían rechazarse.

Corrección: Arnol debe decodificar UTF-8 estrictamente y conservar los bytes hasta esa validación, evitando una conversión que reemplace caracteres antes de llegar al codec estricto del motor.

Aceptación: enviar una secuencia UTF-8 inválida dentro de una cadena JSON y verificar rechazo; mensajes válidos con tildes, emoji y otros caracteres Unicode conservan su contenido exactamente.

Fuente: `android/app/src/main/java/com/resilia/app/p2p/transport/NearbyTransportModels.kt:45`.

#### ARN-02 — P2: el validador JSON solo comprueba llaves exteriores

**Reproducido.** `{not-json}` se acepta. Esa comprobación no acredita que la trama sea JSON válido. El codec del motor sí tiene validaciones adicionales, pero todavía no está conectado.

Corrección: Arnol debe establecer claramente la frontera: validar sintaxis y UTF-8 en transporte, y entregar al codec del motor la validación de la trama RESILIA, sin duplicar implementaciones incompatibles. Si el transporte promete validar JSON, debe hacerlo realmente.

Aceptación: JSON truncado/corrupto se rechaza; las tramas válidas cumplen el codec compartido y los límites de 4 KiB de mensaje y 32 KiB de trama en las capas correspondientes.

Fuente: `NearbyTransportModels.kt:29`, en el mismo paquete.

#### ARN-03 — P2: se declara activa la malla antes de confirmar el arranque

**Detectado por lectura.** `startMeshTransport` establece `isMeshActive = true` inmediatamente; no maneja el fallo asíncrono de advertising/discovery. Puede anunciar malla activa aunque falte permiso o falle el inicio.

Corrección: Arnol debe derivar el estado de los resultados reales, exponer el fallo y permitir un reintento controlado. Revisar además los rangos del helper de permisos frente al manifest: el helper solicita `ACCESS_COARSE_LOCATION` en API 29/30, pero el manifest la limita a API 28. Ese punto requiere prueba por versión; no se presenta como un fallo ya reproducido en teléfonos.

Aceptación: negar permisos o simular el fallo de inicio no deja la malla como activa; concederlos/reintentar permite recuperarse. Comprobar las versiones Android que tenga el equipo.

Fuentes: `GoogleNearbyTransportManager.kt:91`, `NearbyPermissionsHelper.kt:24` y `AndroidManifest.xml`.

### 7. José: correcciones de autenticación y configuración del nodo

#### JOS-01 — P1: el login deja escapar errores de respuesta inválida

**Reproducido en AuthClient con HTTP temporal de prueba.** HTTP 200 con `{}` genera `kotlinx.serialization.MissingFieldException`, que no es `IOException`. El ViewModel solo captura el error HTTP específico e IO; ese error de deserialización queda sin manejar en su coroutine.

Corrección: José debe traducir errores de formato/respuesta a un error de aplicación controlado, sin ocultar cancelaciones. Validar los datos mínimos de sesión antes de aceptarla.

Aceptación: 200 con JSON inválido o campos faltantes, 401, 429 y pérdida de conexión terminan con carga desactivada y sin sesión falsa ni excepción sin manejar; una respuesta válida mantiene el flujo actual.

Fuentes: `android/app/src/main/java/com/resilia/app/data/auth/AuthClient.kt:50`, `ui/login/LoginViewModel.kt:50`. Features #15/#23.

#### JOS-02 — P1 para el enlace web: falta configurar el acceso entre orígenes

**Reproducido.** Con web y nodo en los orígenes de desarrollo actuales, el preflight de login devuelve 405 y no hay cabecera CORS de autorización. Tampoco hay proxy configurado en Vite que evite ese cruce.

Corrección: José debe configurar y probar los orígenes permitidos del backend si se mantiene el acceso directo. Si se elige un proxy del mismo origen, Romeo debe configurar ese lado de su feature y José verificar el despliegue del nodo. Se elige una solución coherente; no se añaden permisos indiscriminados por defecto.

Aceptación: desde el navegador, login y consultas autenticadas funcionan con el origen aprobado; preflight devuelve las cabeceras pertinentes. Las pruebas del backend siguen pasando.

Fuentes: `nodo-unmsm/app/main.py:19`, `centro-comando-web/vite.config.ts`, `src/services/api.ts:5`.

#### Alcances de José que no se confunden con defectos cerrados

- Persistencia de sesión offline, consultas del nodo y arranque del motor real están documentados como pendientes. Son tareas de cierre/integración, no fallos del ingreso idempotente de lotes.
- El nodo actual devuelve 404 en `/v1/sync/updates`. Implementar esa función corresponde a su tarea pendiente; Romeo debe corregir además el supuesto de que ese flujo sustituye a la API de reportes administrativos.
- La incompatibilidad TypeScript de la web ya fue corregida por José en #27. No se reasigna a Romeo como si siguiera pendiente.
- La revisión no identificó una corrección adicional de interoperabilidad para base/modelos (#2/#3), imagen (#21) o arranque/iconos (#25). No se hizo una nueva auditoría visual de Figma.

### 8. Romeo: correcciones del centro de comando, PR #13/#18

#### ROM-01 — P1: una actualización de un UUID existente se descarta

**Reproducido con la expresión del código actual.** El cliente conserva solo IDs nuevos. Un elemento ya mostrado con `ack_node: false` y estado `NEW` sigue igual aunque el servidor devuelva `ack_node: true` y `RESOLVED`.

Corrección: Romeo debe combinar por identidad, conservar el contenido inmutable y actualizar por separado los metadatos/estado devueltos por la API administrativa. Un mismo ID con contenido inmutable distinto requiere tratamiento de conflicto. La selección debe reflejar el registro actualizado, sin conservar un objeto obsoleto.

Aceptación: dos respuestas para el mismo ID actualizan acuses y atención sin crear otra fila ni modificar el mensaje original.

Fuente: `centro-comando-web/src/App.tsx:80`.

#### ROM-02 — P2: hay duplicados si llegan dentro de la misma página

**Reproducido.** El conjunto de IDs se calcula solo desde la lista anterior. Una página que contiene dos copias del mismo UUID conserva ambas.

Corrección: Romeo debe deduplicar también dentro del lote recibido y tratar coherentemente los conflictos de contenido.

Aceptación: duplicados en una página, en páginas distintas o por reintento conservan una fila lógica; mensajes distintos se mantienen.

Fuente: `App.tsx:82`.

#### ROM-03 — P1: firma presente se presenta con una marca positiva sin verificarla

**Detectado por lectura.** La tabla decide texto y color mediante `message.signature`, sin consultar `local_state.auth_status`. Un mensaje con firma desconocida o no verificada puede recibir una marca verde de firma Ed25519.

Corrección: Romeo debe consumir la autenticidad calculada por backend y distinguir firma presente de autenticidad verificada y autorizada. No corresponde implementar una confianza ficticia en el frontend.

Aceptación: un mensaje firmado con estado `UNVERIFIED_KEY` nunca recibe la indicación de verificado. Un resultado autorizado y validado se representa de acuerdo con el diseño existente.

Fuente: `centro-comando-web/src/components/MessagesTable.tsx:109`.

#### ROM-04 — P2: falla el lint del feature

**Reproducido.** Error en `App.tsx:91`, más advertencia de dependencia del efecto. `npm run build` pasa, pero no sustituye esa comprobación.

Corrección: Romeo debe ordenar la carga y sus actualizaciones de estado, dependencias y cancelación de solicitudes de forma que satisfagan las reglas configuradas. No desactivar la regla para declarar aprobado el resultado.

Aceptación: `npm run lint` y `npm run build` correctos; cargar, sincronizar y desmontar el componente no deja respuestas obsoletas aplicadas.

#### ROM-05 — P2: separar consulta administrativa, simulación y errores

**Pendiente de integración y riesgos confirmados por lectura.** `fetchNodePackages` usa el flujo de avisos/comprobantes como listado general, no envía autorización y convierte cualquier error HTTP en `isOnline: false`. Las modificaciones de atención solo se guardan en memoria. La simulación debe quedar separada del uso operativo.

Corrección: Romeo debe consumir el contrato administrativo que entregue José/Robert, autenticar las solicitudes, validar respuestas y distinguir fallo de red, 401/403 y ruta inexistente. Los cambios de atención se confirman contra la API operativa. Los datos de demostración se habilitan solo en un modo de prueba explícito. Los fixtures de fecha deben respetar el formato acordado: el `toISOString()` actual genera milisegundos, que el esquema v1 de segundos no acepta.

Aceptación: el sistema muestra reportes reales; una sesión vencida no se interpreta como desconexión; recargar recupera el estado persistido; el modo normal no precarga reportes ficticios. Depende de API todavía pendiente, no de modificar el diseño ni su reparto.

Fuentes: `src/services/api.ts:14`, `src/App.tsx:9`, `App.tsx:94`, `App.tsx:138`; contrato, sección 8.4.

#### ROM-06 — P2: no inventar precisión de ubicación

**Detectado por lectura.** Si existe ubicación pero falta `accuracy_m`, el mapa muestra por defecto `±5m`. Es una precisión que el mensaje no proporcionó. Las coordenadas por defecto del campus tampoco son la posición de un reporte sin ubicación.

Corrección: Romeo debe preservar la ausencia de precisión y diferenciar una referencia general del mapa de una ubicación del reporte, respetando la interfaz aprobada.

Aceptación: ubicación con precisión desconocida no adquiere un valor ficticio; un reporte sin GPS no obtiene coordenadas propias inventadas.

Fuente: `centro-comando-web/src/components/MapPanel.tsx:9` y línea 46.

### 9. Erick: situación y siguiente revisión

No se le adjudican fallos de Room ni de los módulos ajenos. En esta base no hay un PR publicado suyo para revisar y la tarea #5 permanece abierta. Cuando publique el feature, se revisará su código y sus criterios originales, manteniendo el reparto de interfaces ya realizado por José.

No se exige completar un feature nuevo para subsanar un defecto introducido por otro integrante.

### 10. Orden para corregir e integrar

1. **Cerrar convenciones comunes.** Un incremento de salto al recibir; hash JCS compartido; representación de firma; distinción entre acuse de transporte y atención. No introducir variantes por componente.
2. **Corregir Room y motor.** Robert resuelve ROB-01/02/03 e implementa su lado del adaptador persistente. Renzo resuelve INT-01/REN-02 y sus puertos. Cada uno cambia y prueba su propio módulo.
3. **Corregir transporte.** Arnol resuelve UTF-8/JSON y estado de arranque; entrega el adaptador asíncrono. Renzo define el contrato compatible y José hace la composición de la aplicación.
4. **Corregir login y acceso web.** José resuelve JOS-01 y el lado de servidor de JOS-02; Romeo entrega el proxy solo si esa es la estrategia acordada.
5. **Corregir web y cerrar sus API.** Romeo resuelve mezcla, confianza y lint; José entrega consultas/actualizaciones y Robert las operaciones pendientes. Los clientes se prueban con respuestas reales del servidor.
6. **Demostrar recuperación y persistencia.** Pérdida de ACK, fallo de SQLite, reinicio, lote HTTP repetido y cambios de red. Después se integra nodo/central según el plan general.

Las correcciones bloqueantes se atienden antes de ampliar funcionalidades dependientes. Las tareas nuevas del plan general se dimensionan junto con la carga de correcciones y con las interfaces ya asignadas; este informe no vuelve a repartirlas.

### 11. Condición de cierre para cada corrección

- Nueva rama `fix/...` desde `main` actualizado y tarea vinculada al feature original. Se conserva el PR histórico integrado; la corrección tiene su propio seguimiento y autor.
- El autor del feature implementa la corrección y añade una prueba que reproduzca el defecto. En errores de integración se prueba también el límite con el módulo vecino.
- Compilación y comprobaciones relevantes pasan; aprobación de otro integrante conforme al README.
- Para declarar integrado un enlace, hay evidencia del flujo real, no solo mocks. Para P2P se requiere la prueba de dispositivos; para persistencia, reinicio y almacenamiento real.
- Un paquete de pruebas pequeño y obligatorio debe incluir el vector JCS compartido, `0/1/2` saltos, acuses idempotentes/atómicos, UTF-8 inválido, respuesta de login malformada y actualización web de un UUID existente.

Se recomienda que las verificaciones pertinentes sean requisitos automáticos de cada PR. Configurarlas es una tarea de infraestructura del plan; no se atribuye retrospectivamente a los autores como un defecto de su lógica.

El cierre significa que el defecto está corregido y que su integración fue probada dentro del alcance descrito. No equivale a una garantía de ausencia de cualquier error futuro.

### 12. Fuentes y evidencia

- [Código de la revisión](https://github.com/JosePeredaCarranza/Resilia/tree/5ad04eb97f8fc244b62fa5868d1a8c28aea839f0).
- [Contrato de integración v1](https://github.com/JosePeredaCarranza/Resilia/blob/5ad04eb97f8fc244b62fa5868d1a8c28aea839f0/docs/protocols/contrato-integracion-v1.md), aún marcado como propuesta; conviene cerrar las decisiones explícitas antes de ampliar la implementación.
- PR e Issue enlazados en el apartado de autoría; historial Git de las líneas indicadas.
- Resultados de verificación y datos de reproducción documentados en este informe. Cada corrección debe incorporar su prueba de regresión versionada en el módulo correspondiente.
