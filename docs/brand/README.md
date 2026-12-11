# Identidad visual

Recursos gráficos del proyecto. Todos usan la paleta de la app y se pueden editar como SVG.

| Archivo | Uso |
|---|---|
| `hero.svg` / `hero-en.svg` | Cabecera animada de los README |
| `flow.svg` / `flow-en.svg` | Diagrama animado del flujo del tráfico |
| `social-preview.svg` / `social-preview.png` | Vista previa social del repositorio (1280 × 640) |
| `logo-512.png` | Logo en PNG para documentación y presentaciones |

## Colores

| Color | Hex | Uso |
|---|---|---|
| Verde UPR | `#107530` | Primario, botones y enlaces |
| Verde profundo | `#0A5A25` | Títulos y cabeceras |
| Verde brillante | `#16843A` | Acentos y estados activos |
| Menta suave | `#EAF4EE` | Fondos de tarjetas |
| Borde verde | `#CFE3D6` | Bordes y separadores |
| Texto fuerte | `#17251B` | Texto principal |

## Vista previa social

GitHub no permite configurar la imagen social desde el repositorio. Para activarla:

1. Abre **Settings → General → Social preview** del repositorio.
2. Sube `docs/brand/social-preview.png`.
3. Guarda los cambios.

## Editar los gráficos

Los SVG son autocontenidos: el logo va incrustado en base64, así que no dependen de otros archivos. Para regenerar los PNG:

```bash
"/Applications/Google Chrome.app/Contents/MacOS/Google Chrome" \
  --headless --disable-gpu --hide-scrollbars \
  --window-size=1280,640 \
  --screenshot=docs/brand/social-preview.png \
  "file://$PWD/docs/brand/social-preview.svg"
```
