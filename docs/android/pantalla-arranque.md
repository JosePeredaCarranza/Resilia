# Pantalla de arranque

La actividad principal usa `Theme.RESILIA.Starting` y llama a
`installSplashScreen()` antes de `super.onCreate()`. AndroidX SplashScreen
gestiona el arranque y pasa al contenido existente cuando está listo.
No se añade otra actividad ni una espera artificial.

El fondo está definido una sola vez en `resilia_background`, dentro de
`res/values/colors.xml`. El tema de arranque, el fondo de la ventana y
`ResiliaColors.Background` de Compose utilizan ese recurso.

`drawable/resilia_splash_logo.xml` es la conversión a VectorDrawable del logo
original `raw/login_logo.svg`. Conserva los dos trazados y sus colores.
El margen transparente adapta el recurso a la máscara de Android sin recortar
el logo. No se genera ni se modifica un SVG.

En Android 13 y posteriores se solicita mostrar el icono también en los
arranques iniciados desde herramientas de desarrollo. La pantalla se muestra
durante los arranques en frío o templados; volver a una actividad que ya está
en pantalla sigue el comportamiento nativo de Android.

La comprobación principal es visual: cerrar e iniciar la app en el emulador,
verificar logo y fondo, y comprobar la transición al login. No hay reglas de
negocio nuevas que requieran pruebas unitarias adicionales.

## Icono de aplicación

Los iconos adaptativos normal y redondo, declarados en `mipmap-anydpi`,
comparten `ic_launcher_background` e `ic_launcher_foreground`.
El fondo utiliza `resilia_background` y la figura reutiliza
`resilia_splash_logo`, con un margen del 5 % para la máscara del launcher.
No se duplican los trazados del logo.

La capa `monochrome` reutiliza la misma figura para los iconos temáticos.
Android aplica el color del tema cuando el usuario activa esa opción.

La comprobación del icono se realiza instalando el APK actualizado y
revisando RESILIA en el menú de aplicaciones del emulador.
