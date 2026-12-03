# Centro de Comando RESILIA

La web consulta reportes, recepciones y resúmenes del Nodo real. El mapa utiliza el perímetro local del campus y muestra los puntos con coordenadas dentro de su cobertura. La bandeja también permite consultar reportes sin ubicación o fuera del mapa.

## Ejecutar

1. [Levanta el Nodo](../nodo-unmsm/README.md#ejecutar-con-docker) y crea una cuenta `OPERATOR` o `ADMIN`.
2. Usa Node 24.18 o una versión posterior de la serie 24. Desde `centro-comando-web/`:

   ```powershell
   npm ci
   Copy-Item .env.example .env.local
   npm run dev -- --host 127.0.0.1
   ```

3. Ajusta `VITE_API_URL` en `.env.local` a la URL del Nodo y abre la dirección que muestra Vite. Si host o puerto de la web y la API difieren, añade el origen de la web a `RESILIA_CORS_ORIGINS` en el Nodo.

Para producción, ejecuta `npm run build` y sirve `dist/`. Vite incorpora `VITE_API_URL` al compilar y expone las variables `VITE_*` al navegador. Usa HTTPS al servir la web fuera del equipo.

## Sesión y consultas

`createBrowserServices()` reúne autenticación y consultas. La web guarda el token y los datos mínimos de cuenta en el almacenamiento local del sitio, vinculados al Nodo configurado. Puede restaurar la sesión sin red. Cerrar sesión retira el acceso local de inmediato y reintenta la revocación al recuperar conexión.

El servidor verifica el rol en cada consulta. [Rutas y respuestas](../docs/backend/api-nodo.md#reportes-del-centro-de-comando).

## Verificar

- `npm test` prueba servicios y reglas de sesión.
- `npm run check:services`, `npm run lint` y `npm run build` verifican los tipos, el código y la compilación.
- `npm run test:integration` arranca FastAPI con una base temporal. Requiere las dependencias de `nodo-unmsm/requirements-dev.txt`. Configura `RESILIA_PYTHON` si necesitas indicar qué Python usar.
