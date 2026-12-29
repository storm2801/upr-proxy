# Capturas de pantalla

Capturas usadas en los README del proyecto. Todas están recortadas al área de
la app, sin barra de estado ni barra de navegación del emulador.

| Archivo | Contenido |
|---|---|
| `logo.png` | Logo oficial de la app (864 × 864, fondo transparente) |
| `demo.gif` | Demostración animada: inicio, conexión, «Acerca de» con los creadores y tema claro (360 × 736, 25 fps) |
| `black-theme.png` | Pantalla principal sin conexión en tema oscuro (720 × 1473) |
| `white-theme.png` | Pantalla principal sin conexión en tema claro (720 × 1473) |
| `connected-dark.png` | Pantalla principal conectada en tema oscuro (720 × 1473), demostración con proxy local simulado |
| `connected-light.png` | Pantalla principal conectada en tema claro (720 × 1473), demostración con proxy local simulado |
| `about-creators.png` | «Acerca de» con las tarjetas de creadores en tema oscuro (720 × 1473) |
| `about-creators-light.png` | «Acerca de» con las tarjetas de creadores en tema claro (720 × 1473) |
| `main-disconnected.png` | Captura anterior de la pantalla principal (tema oscuro) |
| `main-light.png` | Captura anterior de la pantalla principal (tema claro) |
| `onboarding.png` | Primera pantalla de bienvenida |
| `logs.png` | Logs del sistema en tema oscuro |
| `logs-light.png` | Logs del sistema en tema claro |
| `dev-menu.png` | Menú de desarrollador en tema oscuro |
| `dev-menu-light.png` | Menú de desarrollador en tema claro |

## Nota sobre las capturas conectadas

`connected-dark.png` y `connected-light.png` se tomaron en el emulador
`upr_preview` (1080 × 2400, densidad 420) contra un proxy HTTP local simulado
en `10.0.2.2:18080`. Sirven para mostrar la interfaz conectada y no son una
validación de la red de la UPR. La app real muestra ese servidor de prueba
porque se configuró en el menú de desarrollador; el modo desarrollador quedó
desactivado antes de las capturas.

## Recomendaciones

- Formato PNG.
- Ancho entre 720 y 1080 px.
- Fondo de la app, sin marcos ni sombras añadidas.
- Sin datos sensibles: sin credenciales reales, sin SSID, sin operador.

## Cómo tomarlas

1. Instala la app en un dispositivo o emulador.
2. Ajusta el estado que quieras mostrar.
3. Captura con Power + Volume Down o `adb exec-out screencap -p > captura.png`.
4. Recorta las barras del sistema si hace falta (en `upr_preview`, el área de la
   app va de `y=128` a `y=2337`).
