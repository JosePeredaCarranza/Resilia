# RESILIA

RESILIA conecta a la comunidad de la Universidad Nacional Mayor de San Marcos (UNMSM) durante emergencias. Android puede guardar un SOS, un reporte de peligro o un check-in sin Internet. Los teléfonos pueden retransmitir mensajes por Nearby, y el Nodo los recibe por HTTP cuando hay una ruta de red. El Centro de Comando consulta los reportes guardados.

## Componentes y guías

| Componente | Para empezar |
|---|---|
| `android/` · Kotlin, Compose y Room | [Compilar el APK, entender P2P y ejecutar pruebas](docs/android/integracion-movil.md) |
| `nodo-unmsm/` · FastAPI y PostgreSQL | [Levantar el Nodo y crear cuentas](nodo-unmsm/README.md) |
| `centro-comando-web/` · React, TypeScript y Vite | [Ejecutar el Centro de Comando](centro-comando-web/README.md) |
| `servidor-externo/` | [Receptor central y ruta de respaldo](nodo-unmsm/README.md#servidor-externo). |

**Lectura técnica:** [Contrato v1](docs/protocols/contrato-integracion-v1.md), [esquema JSON](docs/protocols/resilia-packet-v1.schema.json) y [rutas que implementa el Nodo](docs/backend/api-nodo.md).

**Seguimiento:** [Backlog, responsables y pendientes de cierre](docs/product-backlog.md). Los acuses describen transporte. El estado de atención de una emergencia es una operación independiente.

## Flujo de trabajo

1. Registra una Issue con responsable, objetivo, dependencias y criterio de aceptación. Crea una rama temporal desde `main` actualizado con prefijo `feature/`, `fix/` o `docs/`.
2. Usa commits con tipo y componente, por ejemplo `fix(p2p): evitar doble incremento de saltos`. Cada autor corrige sus features y prueba también el enlace con el módulo vecino.
3. Abre un PR enfocado que enlace la Issue y describa el cambio y la validación. Antes del merge se requiere una aprobación de otro integrante y pasar las comprobaciones aplicables. Protege el historial de `main` y borra la rama temporal después de integrar.
4. Separa interfaz, lógica, persistencia y comunicación. Reutiliza componentes y recursos. Hasta 300 líneas por archivo es lo recomendado, de 301 a 500 se revisa la separación y por encima de 500 se justifica o refactoriza. Los archivos generados pueden tener excepciones.
5. Prueba cada comportamiento nuevo o modificado con el entorno que corresponda. Actualiza la guía del módulo o el contrato en el mismo PR. Mantén fuera de Git las contraseñas, tokens, claves y datos personales reales.

El reparto de interfaces acordado por el equipo se mantiene. Los criterios de entrega del MVP y las dependencias de cada responsable están en el [backlog](docs/product-backlog.md).

[README histórico del 14 de noviembre](docs/historico/readme-2026-11-14.md) · [Licencia de Inter](docs/licenses/Inter-OFL.txt)
