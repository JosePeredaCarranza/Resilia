# RESILIA

**Sistema distribuido de comunicación y coordinación de emergencias para la Universidad Nacional Mayor de San Marcos (UNMSM).**

RESILIA es un sistema de comunicación distribuida orientado a mantener el intercambio de información durante situaciones de emergencia, incluso cuando la conectividad a Internet sea limitada o inexistente.

El sistema integra una aplicación Android con comunicación P2P mediante **Nearby Connections**, un **Nodo RESILIA** para la coordinación universitaria y un **servidor central externo** para la consolidación y consulta de información.

Este repositorio contiene el código fuente, la configuración y la documentación técnica del proyecto.

## 1. Objetivo inicial

La primera etapa del desarrollo estará enfocada en implementar y validar la comunicación distribuida entre dispositivos Android.

El objetivo principal es demostrar el intercambio y la retransmisión de mensajes entre múltiples dispositivos mediante **Nearby Connections y Store-and-Forward**, utilizando persistencia local y mecanismos de deduplicación.

Posteriormente, se integrarán el Nodo RESILIA universitario, el servidor externo y los demás componentes del sistema.

Los requisitos funcionales, no funcionales y especificaciones detalladas se encuentran en la documentación correspondiente.

## 2. Organización del equipo

|Integrante|Trabajo técnico principal|Primer entregable verificable|
|---|---|---|
|**José Pereda**|Base de la aplicación Android (Kotlin, Jetpack Compose y MVVM), contratos compartidos y coordinación de integración. Posteriormente, integración Android ↔ Nodo RESILIA.|Proyecto Android ejecutable y modelo inicial de mensajes compartido.|
|**Renzo Ccente**|Protocolo de comunicación P2P, deduplicación, prioridades, TTL, confirmaciones y Store-and-Forward.|Implementación de la lógica de intercambio y retransmisión de mensajes con sus respectivas pruebas.|
|**Arnol**|Transporte mediante Nearby Connections: descubrimiento, conexión, envío y recepción de datos.|Comunicación funcional entre dispositivos Android sin Internet.|
|**Erick**|Desarrollo de interfaces Android con Kotlin y Jetpack Compose.|Interfaces funcionales para la creación y visualización de mensajes.|
|**Robert Erick Paredes**|Persistencia Android mediante Room/SQLite: entidades, DAO, consultas, índices y transacciones.|Almacenamiento y recuperación de mensajes con pruebas de persistencia y deduplicación.|
|**Brayan Chafloque**|Seguimiento de integración y desarrollo del backend del Nodo RESILIA en coordinación con José.|Servicio local de recepción de mensajes y seguimiento de tareas de integración.|
|**Romeo Trujillo**|Desarrollo del centro de comando web e integración con las API correspondientes.|Interfaz web funcional y conexión con el backend.|

Las responsabilidades principales no impiden que los integrantes colaboren en otros componentes cuando sea necesario.

Cada integrante será responsable de implementar, probar y documentar las funcionalidades que desarrolle.

## 3. Estructura del repositorio

El repositorio se organizará por componentes para facilitar el desarrollo independiente, la integración y el mantenimiento.

```
RESILIA/
├── android/             # Aplicación Android y comunicación P2P
├── nodo-unmsm/          # Backend local de la UNMSM
├── servidor-externo/    # Backend central externo
├── docs/                # Documentación técnica
└── README.md
```

Las carpetas y módulos internos se organizarán según las responsabilidades de cada componente.

### 3.1. Tecnologías del proyecto

|Componente|Tecnologías|
|---|---|
|**Aplicación Android**|Kotlin, Jetpack Compose y MVVM|
|**Comunicación P2P**|Google Nearby Connections|
|**Persistencia móvil**|Room sobre SQLite|
|**Cliente HTTP Android**|Retrofit y OkHttp|
|**Nodo RESILIA UNMSM**|Python, FastAPI y Uvicorn|
|**Base de datos universitaria**|PostgreSQL|
|**Servidor central externo**|Python, FastAPI y Uvicorn|
|**Base de datos externa**|PostgreSQL|
|**Centro de comando web**|React y TypeScript|
|**Comunicación con los backends**|API REST y JSON|
|**Despliegue de servicios**|Linux, Docker y Docker Compose|
|**Pruebas**|JUnit para Android y pytest para backend|

Las tecnologías seleccionadas deberán mantenerse consistentes entre componentes. Cualquier cambio que afecte la integración deberá coordinarse previamente y documentarse.

## 4. Reglas de trabajo en GitHub

1. `**main**` **es la rama estable.** No se permiten cambios directos a `main`.
    
2. **Una tarea, una rama temporal.** Utilizar nombres descriptivos según la funcionalidad, como `feature/sos-local`, `feature/nearby-transfer`, `feature/room-messages`, `fix/deduplicacion` o `docs/protocolo-p2p`.
    
3. **No crear ramas permanentes por persona.** Las ramas se crean a partir de `main` actualizado y se eliminan después de integrar su tarea.
    
4. **Registrar la tarea antes de programar.** Cada GitHub Issue deberá incluir responsable, descripción, objetivo y criterio de aceptación.
    
5. **Todo cambio deberá realizarse mediante Pull Request (PR).** Se deberá describir qué se modificó, cómo se verificó y vincular el Issue correspondiente.
    
6. **Solicitar revisión a otro integrante.** Cada PR deberá contar con al menos una aprobación de una persona distinta al autor antes de integrarse a `main`.
    
7. **No integrar código que no compile o rompa pruebas existentes.** Las verificaciones automáticas, cuando estén configuradas, deberán completarse correctamente.
    
8. **No subir credenciales, tokens, claves privadas ni información personal real.** Se deberá utilizar `.gitignore` para excluir archivos locales y sensibles.
    
9. **Evitar cambios ajenos a la tarea.** Cada PR deberá concentrarse en una funcionalidad o modificación específica.
    
10. **No borrar ni reescribir** `**main**`**.** Las correcciones deberán realizarse mediante ramas y Pull Requests.
    
11. **Incluir pruebas por funcionalidad.** Los cambios que incorporen o modifiquen lógica de negocio deberán incluir o actualizar las pruebas correspondientes. Las excepciones deberán justificarse en el PR.
    
12. **Actualizar la documentación cuando corresponda.** Los cambios que afecten contratos, arquitectura o comportamiento de componentes deberán acompañarse de las actualizaciones correspondientes.
    

### 4.1. Modularidad y organización del código

Todo el código deberá mantener una estructura **modular, legible, reutilizable, escalable y mantenible**.

Se evitará concentrar múltiples responsabilidades en archivos excesivamente extensos que dificulten la comprensión, revisión y mantenimiento del proyecto.

Se establecen los siguientes criterios:

- **Hasta 300 líneas por archivo:** tamaño recomendado.
    
- **Entre 301 y 500 líneas:** revisar si existen responsabilidades que puedan separarse.
    
- **Más de 500 líneas:** refactorizar o justificar técnicamente su extensión durante la revisión del PR.
    
- **Archivos de miles de líneas:** no se aceptarán cuando puedan dividirse en componentes con responsabilidades independientes.
    

Estos límites son referencias para el código escrito manualmente. Los archivos generados automáticamente y otros casos técnicamente justificados podrán considerarse excepciones.

Además, se deberá:

1. Aplicar el principio de responsabilidad única a clases y componentes.
    
2. Separar interfaz de usuario, lógica de negocio, persistencia y comunicación.
    
3. Evitar funciones excesivamente extensas y código duplicado.
    
4. Utilizar nombres descriptivos para archivos, clases, funciones y variables.
    
5. Organizar el código en paquetes y carpetas según su responsabilidad.
    
6. Priorizar componentes reutilizables y fáciles de probar.
    
7. Evitar dependencias innecesarias entre módulos.
    
8. Mantener separados los modelos de dominio, persistencia y transporte cuando sus responsabilidades sean diferentes.
    
9. Organizar las pruebas por módulo, clase o componente, manteniendo una estructura equivalente a la del código fuente.
    

**Las pruebas no deberán concentrarse en un único archivo.** Cada conjunto de pruebas deberá evaluar responsabilidades específicas, permitiendo ejecutarlas y mantenerlas de forma independiente.

En Android:

- `src/test/`: pruebas unitarias locales.
    
- `src/androidTest/`: pruebas instrumentadas que requieren el entorno Android.
    

Ejemplo de organización:

```
android/app/src/
├── test/java/.../
│   ├── p2p/
│   │   ├── MessageTransferTest.kt
│   │   ├── DeduplicationTest.kt
│   │   └── StoreAndForwardTest.kt
│   ├── data/
│   │   └── MessageRepositoryTest.kt
│   └── ui/
│       └── SosViewModelTest.kt
│
└── androidTest/java/.../
    └── data/
        └── MessageDaoTest.kt
```

En los servicios backend, las pruebas se organizarán por módulo funcional dentro de los directorios `tests/`, utilizando pytest.

**El objetivo no es reducir líneas artificialmente, sino mantener una estructura clara que facilite la colaboración, revisión, escalabilidad y mantenimiento del proyecto.**

### 4.2. Flujo básico de una tarea

```
git checkout main
git pull origin main
git checkout -b feature/sos-local

# Programar, probar y registrar cambios.
git add .
git commit -m "feat(android): crear SOS local"
git push -u origin feature/sos-local
```

Después, abrir un **Pull Request hacia** `**main**`, solicitar una revisión e integrar cuando el cambio esté aprobado.

### 4.3. Convenciones de commits

Los mensajes de commit deberán describir de manera clara los cambios realizados.

Se utilizarán los siguientes prefijos:

|Prefijo|Uso|
|---|---|
|`feat`|Nueva funcionalidad|
|`fix`|Corrección de errores|
|`refactor`|Reorganización del código sin modificar su comportamiento|
|`test`|Incorporación o actualización de pruebas|
|`docs`|Modificaciones de documentación|
|`chore`|Configuración y mantenimiento|

Ejemplos:

```
feat(android): implementar creación de SOS
feat(p2p): agregar descubrimiento de dispositivos
fix(p2p): corregir deduplicación por UUID
refactor(android): separar lógica de transferencia
test(data): agregar pruebas del repositorio de mensajes
docs(protocol): actualizar contrato de mensajes
```

## 5. Orden de implementación

|Etapa|Objetivo|Responsables principales|
|---|---|---|
|**1. Aplicación Android**|Implementar la base móvil, almacenamiento local y comunicación P2P entre dispositivos.|José, Renzo, Arnol, Erick y Robert Erick.|
|**2. Nodo RESILIA UNMSM**|Implementar el backend universitario y su integración con Android y el centro de comando.|José, Brayan y Romeo.|
|**3. Servidor central externo**|Implementar el backend externo y la sincronización con los demás componentes.|José y Brayan, con apoyo de Renzo.|
|**4. Integración y validación**|Completar las funcionalidades restantes, realizar pruebas de integración, seguridad, rendimiento y recuperación.|Equipo completo.|

Las etapas definen las prioridades generales del desarrollo. Las tareas independientes podrán realizarse en paralelo cuando sus dependencias estén definidas.

Cada etapa deberá contar con criterios de aceptación y pruebas verificables antes de considerarse completada.

## 6. Documentación del proyecto

Toda la documentación técnica de RESILIA deberá mantenerse en archivos **Markdown (**`**.md**`**)**, organizados dentro de la carpeta `docs/`.

La documentación deberá permitir comprender la arquitectura, las decisiones técnicas, los contratos y los componentes del sistema sin depender de explicaciones informales.

### 6.1. Ubicación y estructura

```
docs/
├── README.md                # Índice general de documentación
│
├── arquitectura/            # Arquitectura y diagramas
│
├── protocolos/              # Contratos y protocolos de comunicación
│
├── android/                 # Aplicación móvil
│
├── nodo-unmsm/              # Backend universitario
│
├── servidor-externo/        # Backend externo
│
└── pruebas/                 # Planes y resultados de pruebas
```

### 6.2. Dónde encontrar la documentación

El archivo `**docs/README.md**` **será el índice principal de documentación**.

Deberá contener enlaces relativos a los documentos disponibles, organizados por componente o tema.

El `README.md` de la raíz del repositorio será el punto de entrada general del proyecto e incluirá un enlace hacia dicho índice.

### 6.3. Reglas de documentación

1. **Formato:** utilizar Markdown (`.md`) para la documentación técnica.
    
2. **Ubicación:** guardar cada documento en la carpeta correspondiente.
    
3. **Nombres descriptivos:** utilizar nombres en minúsculas, separados por guiones, como `protocolo-p2p.md` o `estructura-mensajes.md`.
    
4. **Índice actualizado:** registrar los nuevos documentos en `docs/README.md`.
    
5. **Actualización:** modificar la documentación cuando cambie el comportamiento, la arquitectura o los contratos de un componente.
    
6. **Diagramas:** utilizar preferentemente Mermaid para representar arquitecturas, flujos y secuencias.
    
7. **Evitar duplicados:** mantener una única referencia vigente para cada especificación técnica.
    
8. **Revisión:** gestionar los cambios de documentación mediante ramas y Pull Requests.
    
9. **Claridad:** redactar contenido preciso, organizado y sin información redundante.
    
10. **Estado:** distinguir entre funcionalidades implementadas, propuestas y decisiones pendientes.
    

### 6.4. Contratos de integración

Los contratos compartidos entre componentes deberán mantenerse en `docs/protocolos/`.

Las especificaciones deberán definir los formatos, estructuras y reglas de interoperabilidad necesarios para que los distintos componentes puedan comunicarse correctamente.

José, Renzo, Arnol y Robert Erick cuentan con una propuesta inicial de contrato ya elaborada. Cualquier cambio, ajuste o revisión deberá ser comunicado oportunamente a todos los involucrados para su conocimiento y validación.

Los contratos deberán ser independientes del lenguaje de programación utilizado y mantenerse compatibles entre Android y los servicios backend.

Cualquier modificación de un contrato compartido deberá coordinarse con los responsables de los componentes afectados y documentarse antes o en el mismo Pull Request que modifica su implementación.

## 7. Criterios para completar tareas

Una tarea se considerará **terminada** cuando cumpla sus criterios de aceptación, cuente con las pruebas o verificaciones correspondientes y haya sido integrada mediante un Pull Request aprobado.

Según el tipo de tarea:

- **Implementación:** deberá incluir código funcional y las pruebas correspondientes.
    
- **Documentación y arquitectura:** deberá contar con documentos revisados, actualizados y ubicados correctamente.
    
- **Configuración:** deberá demostrar que el entorno o herramienta configurada funciona.
    
- **Integración:** deberá verificar la comunicación entre los componentes involucrados.
    
- **Seguridad y rendimiento:** deberá incluir los resultados de las pruebas aplicables.
    

Las funcionalidades deberán validarse mediante pruebas ejecutables. La documentación y las capturas podrán utilizarse como evidencia complementaria, pero no sustituirán las pruebas requeridas.

Todo cambio integrado deberá respetar las reglas de calidad, modularidad, documentación y revisión establecidas en este repositorio.
