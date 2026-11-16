# Módulo de Pantallas SOS, Trazabilidad y Acerca de RESILIA

**Responsable:** Arnol Condori  
**Paquete:** `com.resilia.app.ui.sos`

## 1. Propósito
Proveer el flujo visual e interactivo para el envío de alertas de emergencia SOS sin conexión a Internet, la confirmación con código de seguimiento, la visualización de trazabilidad P2P y la pantalla informativa Acerca de RESILIA, integrados con la navegación principal (`MainActions`).

## 2. Componentes implementados
- **`PedirSosScreen.kt`**: Contenedor reactivo `SosFlowScreen` con manejo de botón físico Atrás (`BackHandler`) y formulario de solicitud SOS (referencia opcional, tipo de incidente, presencia de heridos, cantidad de personas y grupos vulnerables).
- **`ConfirmacionSosScreen.kt`**: Pantalla de confirmación de envío con resumen del reporte y estado inicial de propagación.
- **`DetalleTrazabilidadScreen.kt`**: Vista de detalle del reporte enviado, tránsito en la malla P2P y línea de tiempo de trazabilidad.
- **`AcercaDeScreen.kt`**: Pantalla informativa sobre la versión y arquitectura offline-first de RESILIA UNMSM.
- **`SosComponents.kt`**: Paleta de colores del módulo y componentes reutilizables (`TarjetaIncidenteItem`, `BotonOpcionRapida`, `TarjetaTransitoMesh`, `TarjetaLineaTiempoTrazabilidad`).
- **`SosViewModel.kt` y `SosLocalDate.kt`**: Gestión de estado reactivo (`StateFlow<SosUiState>`) y modelos de persistencia local para alertas SOS.