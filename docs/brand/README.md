# Identidad visual

Recursos gráficos del proyecto. Todos usan la paleta de la app y se pueden editar como SVG.

| Archivo | Uso |
|---|---|
| `hero.svg` / `hero-en.svg` | Cabecera animada de los README |
| `flow.svg` / `flow-en.svg` | Diagrama animado del flujo del tráfico |
| `social-preview.svg` / `social-preview.png` | Vista previa social del repositorio (1280 × 640) |
| `logo-512.png` | Logo en PNG para documentación y presentaciones |

## Colores

La identidad visual usa la paleta verde oscura de la app de escritorio. Las
capturas reales de la app en `docs/screenshots/` no se recolorean.

| Color | Hex | Uso |
|---|---|---|
| Verde noche | `#04160C` | Fondo más profundo |
| Verde bosque | `#062515` | Fondo superior y degradados |
| Verde pino | `#08301B` | Nodos y superficies |
| Verde basalto | `#0B4024` | Píldoras y etiquetas |
| Verde medio | `#1F9D55` | Secundario y degradados |
| Verde brillante | `#2ECC71` | Acentos, iconos y estados activos |
| Menta clara | `#F3FAF5` | Títulos y texto principal |
| Verde salvia | `#B5D6C1` | Texto de apoyo y bordes |
| Verde atenuado | `#8FAA9B` | Etiquetas y subtítulos |
| Menta de acento | `#A8E8C0` | Texto sobre píldoras verdes |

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
