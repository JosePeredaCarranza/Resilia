# RESILIA

**Sistema distribuido de comunicación y coordinación de emergencias para la Universidad Nacional Mayor de San Marcos (UNMSM).**

RESILIA integra una aplicación Android con almacenamiento local y comunicación P2P mediante Nearby Connections, un nodo universitario, un servidor central externo y un centro de comando web. Su objetivo es intercambiar y coordinar información incluso cuando no hay Internet.

## Estado y plan de cierre

La base Android, el login persistente, Inicio/Perfil, SOS/Check-in, Room, motor/Nearby y sincronización HTTP con el nodo están conectados en la [entrega de integración móvil](docs/android/integracion-movil.md). Incluye servicio P2P en segundo plano, descarga de avisos y acuses independientes. Se han probado en emulador y contra el nodo real; Nearby entre teléfonos físicos sigue pendiente. La central real, confianza institucional, operaciones e integración web y otras comprobaciones del MVP todavía requieren trabajo.

El **[plan de cierre e integración](docs/plan-cierre-proyecto.md)** reúne:

- Trabajo pendiente de los seis integrantes, con entregables y dependencias.
- Correcciones de los features publicados, asignadas a sus autores originales.
- Resultados de la revisión del 14 de noviembre de 2026 y sus límites.
- Orden de implementación, contenido de los sprints, decisiones pendientes y criterios de aceptación.
- Pruebas, documentación, despliegue y demostración final.

**El reparto de interfaces móviles y web ya realizado por José se conserva.** El plan distribuye lógica, backend, integración, pruebas y despliegue; las correcciones siguen a cargo de quien implementó cada feature.

La demostración principal del MVP será: **SOS creado offline → móviles intermediarios → nodo universitario → web → sincronización central al recuperar Internet → comprobante o aviso de retorno al móvil**.

Un módulo integrado mediante PR puede seguir pendiente de validación conjunta. Los acuses `ACK_PEER`, `ACK_NODE` y `ACK_CENTRAL` son independientes y no equivalen a atención de la emergencia.

## Equipo y responsabilidades técnicas

| Integrante | Trabajo técnico pendiente |
|---|---|
| José Pereda | Sesión móvil, consultas y actualizaciones del nodo, servicios de sesión web y cola persistente nodo/central. Correcciones de sus features de autenticación y nodo. |
| Renzo Ccente | Motor y puertos P2P, propagación, integración con persistencia y datos de trazabilidad web. Correcciones de su motor. |
| Arnol | Transporte Nearby, adaptador asíncrono, conectividad y sincronización HTTP móvil. Correcciones de su transporte. |
| Erick | Casos de uso de creación local, validaciones, preferencias, confianza móvil y pruebas offline. Sus interfaces mantienen el reparto existente. |
| Robert Paredes | Correcciones y adaptador persistente de su feature Room; servidor central, confianza, API operativa y recuperación de datos. |
| Romeo Trujillo | Correcciones de su centro de comando, servicios de integración web/API, despliegue y entrega reproducible. |

Cada integrante implementa, prueba y documenta su componente. El [plan completo](docs/plan-cierre-proyecto.md) distingue las correcciones prioritarias del desarrollo nuevo y asigna las responsabilidades de cada enlace.

## Estructura

```text
Resilia/
├── android/               # Aplicación Android, persistencia y comunicación P2P
├── nodo-unmsm/            # Backend local universitario
├── servidor-externo/      # Backend central externo, pendiente de implementación
├── centro-comando-web/    # Centro de comando web
├── docs/                  # Plan, contratos, documentación e histórico
└── README.md
```

## Tecnologías

| Componente | Tecnologías del proyecto |
|---|---|
| Android | Kotlin, Jetpack Compose y MVVM |
| Comunicación P2P | Google Nearby Connections |
| Persistencia móvil | Room sobre SQLite |
| Cliente HTTP Android | OkHttp para autenticación y sincronización del nodo |
| Nodo y servidor central | Python, FastAPI y Uvicorn |
| Bases de datos de los servicios | PostgreSQL |
| Centro de comando | React, TypeScript y Vite |
| Comunicación con servicios | API REST y JSON |
| Despliegue | Linux, Docker y Docker Compose |
| Pruebas | JUnit/Android instrumentado, pytest y verificaciones de web |

Las tecnologías deben mantenerse consistentes. Los cambios que afecten la integración se acuerdan y documentan antes de introducir implementaciones incompatibles.

## Flujo de trabajo

1. **`main` es la rama estable.** Los cambios se integran mediante PR; no se realizan cambios directos.
2. **Una tarea, una rama temporal** desde `main` actualizado: `feature/...`, `fix/...` o `docs/...`. No se crean ramas permanentes por persona.
3. Registrar una Issue con responsable, descripción, objetivo y criterio de aceptación antes de programar.
4. Cada PR describe el cambio, su validación y la Issue correspondiente. Debe concentrarse en una tarea y evitar cambios ajenos.
5. Cada PR requiere al menos una aprobación de otro integrante antes de integrarse. El autor no aprueba su propio trabajo.
6. No integrar código que no compile o rompa pruebas existentes. Las verificaciones automáticas, cuando estén configuradas, deben pasar.
7. Toda lógica de negocio nueva o modificada incorpora o actualiza sus pruebas; las excepciones se justifican en el PR.
8. Las correcciones de un feature las realiza su autor original y prueban también el límite con el módulo vecino cuando corresponda.
9. No subir credenciales, tokens, claves privadas ni datos personales reales. Los archivos locales sensibles se excluyen mediante `.gitignore`.
10. No borrar ni reescribir `main`. Actualizar la documentación cuando cambien contratos, arquitectura o comportamiento.
11. Eliminar la rama temporal después de integrar su tarea. Las dependencias entre tareas deben quedar explícitas.

Ejemplo de inicio de tarea:

```sh
git checkout main
git pull --ff-only origin main
git checkout -b feature/sos-local
```

Los commits usan `feat`, `fix`, `refactor`, `test`, `docs` o `chore`, con componente y descripción concreta; por ejemplo: `fix(p2p): evitar doble incremento de saltos`.

## Mantenibilidad y pruebas

- Separar interfaz, lógica de negocio, persistencia y comunicación. Mantener modelos separados cuando sus responsabilidades sean distintas.
- Usar nombres descriptivos, funciones pequeñas, componentes reutilizables y dependencias necesarias. Evitar duplicación y múltiples responsabilidades en un archivo.
- Hasta 300 líneas por archivo es lo recomendado; entre 301 y 500 se revisa su separación; más de 500 exige refactorización o justificación técnica. Los archivos generados pueden tener excepciones justificadas. Los archivos de miles de líneas no se aceptan si pueden dividirse por responsabilidades.
- Mantener recursos gráficos y colores compartidos fuera de las pantallas, respetando los diseños y recursos proporcionados. No inventar pantallas ni recursos para cubrir faltantes sin acuerdo.
- Organizar las pruebas por módulo y responsabilidad, sin concentrarlas en un único archivo. Android usa `src/test/` y `src/androidTest/`; backend, sus directorios `tests/`.
- Verificar interfaces de integración con almacenamiento y transporte reales. Los mocks, las capturas y la documentación son complementos de las pruebas funcionales pertinentes.

## Documentación

El [índice de documentación](docs/README.md) enlaza los documentos vigentes por componente. La documentación técnica se mantiene en Markdown dentro de `docs/`, con nombres en minúsculas separados por guiones, enlaces relativos y estado explícito de implementación/propuesta/decisión pendiente.

El [contrato v1](docs/protocols/contrato-integracion-v1.md) y su [esquema JSON](docs/protocols/resilia-packet-v1.schema.json) están actualmente en `docs/protocols/`. El contrato sigue marcado como propuesta: sus decisiones técnicas pendientes no se consideran aprobadas por publicar el plan.

José, Renzo, Arnol y Robert participan en la revisión del contrato compartido. Los cambios se coordinan con todos los componentes afectados y se documentan antes o en el mismo PR que modifica la implementación, con pruebas de interoperabilidad Android/Python cuando corresponda.

Se mantiene una referencia vigente por especificación y se actualiza el índice al añadir documentos. Los diagramas técnicos pueden expresarse con Mermaid cuando ayuden a entender la arquitectura.

## Criterio de cierre

Una tarea se considera terminada cuando cumple su aceptación, pasa sus verificaciones, actualiza la documentación pertinente y está integrada mediante un PR aprobado. Una integración debe demostrar comunicación entre sus componentes; configuración y despliegue deben permitir repetir la instalación; seguridad, rendimiento y recuperación incluyen la evidencia aplicable.

El cierre del MVP requiere APK instalable, web de producción, nodo y central configurables, persistencia y sincronización probadas, manuales, informe y demostración conjunta. Los criterios detallados están en el [plan de cierre](docs/plan-cierre-proyecto.md).

## Histórico

El [README anterior al plan de cierre](docs/historico/readme-2026-11-14.md) se conserva íntegro para consultar la organización inicial y sus reglas originales. Las responsabilidades vigentes se consultan en este README y en el plan.
