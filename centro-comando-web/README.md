# React + TypeScript + Vite

## Servicios de sesión RESILIA

Los servicios de login, cuenta, cierre local, restauración de sesión indefinida y consultas autenticadas J2 se componen con `createBrowserServices()` desde `src/services/browser-services.ts`. Configurar `VITE_API_URL` usando `.env.example` como referencia. El [contrato de integración web](../docs/web/sesion-servicios.md) explica el uso, la persistencia, errores y permisos.

Con una cuenta de operador, la bandeja consulta el Nodo configurado. El modo de demostración carga ejemplos locales. El mapa incorpora el perímetro del campus del catálogo geográfico y permite seleccionar los reportes que traen coordenadas dentro de su área.

Para verificar los servicios, ejecutar `npm test`, `npm run check:services`, `npm run build` y, con Python y las dependencias del backend disponibles, `npm run test:integration`. Las pruebas usan Node 24.18 o posterior de la serie 24. La [guía de integración móvil](../docs/android/integracion-movil.md#demostración-sin-teléfonos) incluye la ejecución desde un emulador.

## Referencia de la plantilla

This template provides a minimal setup to get React working in Vite with HMR and some ESLint rules.

Currently, two official plugins are available:

- [@vitejs/plugin-react](https://github.com/vitejs/vite-plugin-react/blob/main/packages/plugin-react) uses [Oxc](https://oxc.rs)
- [@vitejs/plugin-react-swc](https://github.com/vitejs/vite-plugin-react/blob/main/packages/plugin-react-swc) uses [SWC](https://swc.rs/)

## React Compiler

The React Compiler is not enabled on this template because of its impact on dev & build performances. To add it, see [this documentation](https://react.dev/learn/react-compiler/installation).

## Expanding the ESLint configuration

If you are developing a production application, we recommend updating the configuration to enable type-aware lint rules:

```js
export default defineConfig([
  globalIgnores(['dist']),
  {
    files: ['**/*.{ts,tsx}'],
    extends: [
      // Other configs...

      // Remove tseslint.configs.recommended and replace with this
      tseslint.configs.recommendedTypeChecked,
      // Alternatively, use this for stricter rules
      tseslint.configs.strictTypeChecked,
      // Optionally, add this for stylistic rules
      tseslint.configs.stylisticTypeChecked,

      // Other configs...
    ],
    languageOptions: {
      parserOptions: {
        project: ['./tsconfig.node.json', './tsconfig.app.json'],
        tsconfigRootDir: import.meta.dirname,
      },
      // other options...
    },
  },
])

```

You can also install [eslint-plugin-react-x](https://npmx.dev/package/eslint-plugin-react-x) and [eslint-plugin-react-dom](https://npmx.dev/package/eslint-plugin-react-dom) for React-specific lint rules:

```js
// eslint.config.js
import reactX from 'eslint-plugin-react-x'
import reactDom from 'eslint-plugin-react-dom'

export default defineConfig([
  globalIgnores(['dist']),
  {
    files: ['**/*.{ts,tsx}'],
    extends: [
      // Other configs...
      // Enable lint rules for React
      reactX.configs['recommended-typescript'],
      // Enable lint rules for React DOM
      reactDom.configs.recommended,
    ],
    languageOptions: {
      parserOptions: {
        project: ['./tsconfig.node.json', './tsconfig.app.json'],
        tsconfigRootDir: import.meta.dirname,
      },
      // other options...
    },
  },
])

```
