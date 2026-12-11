# Contribuir

Gracias por querer mejorar UPR Proxy. Esta guía resume el flujo y las reglas del repositorio.

## Antes de empezar

- Busca un issue existente antes de abrir uno nuevo.
- Para fallos de seguridad, **no uses issues públicos**: sigue [SECURITY.md](SECURITY.md).
- Las ideas y cambios grandes conviene hablarlos primero en un issue.

## Entorno

Requisitos: **JDK 17** y **Android SDK 34**.

```bash
git clone https://github.com/storm2801/upr-proxy.git
cd upr-proxy
./gradlew assembleRelease
```

El APK se genera en `app/build/outputs/apk/release/`.

## Flujo de trabajo

1. Haz un fork del repositorio.
2. Crea una rama desde `develop`:

   ```bash
   git checkout develop
   git pull origin develop
   git checkout -b feature/mi-funcion
   ```

3. Usa nombres de rama descriptivos: `feature/...`, `fix/...` o `docs/...`.
4. Escribe commits con [Conventional Commits](https://www.conventionalcommits.org/es/v1.0.0/):

   | Tipo | Uso |
   |---|---|
   | `feat:` | Nueva función |
   | `fix:` | Corrección |
   | `docs:` | Documentación |
   | `refactor:` | Reorganización sin cambiar comportamiento |
   | `perf:` | Mejora de rendimiento |
   | `test:` | Pruebas |
   | `chore:` | Mantenimiento |

5. Abre un pull request hacia `develop`.

## Reglas del proyecto

- No subas credenciales, keystores ni datos personales.
- Mantén la compatibilidad con **Android 8.0** o superior.
- Respeta la estructura y el estilo del código existente.
- Un PR debe resolver un tema concreto. Evita mezclar cambios no relacionados.
- Actualiza `CHANGELOG.md` si el cambio es visible para el usuario.
- Actualiza la documentación afectada (`README.md`, `docs/`).

## Pull requests

Antes de enviar un PR, comprueba que:

- [ ] El proyecto compila con `./gradlew assembleRelease`.
- [ ] Probaste el cambio en un dispositivo o emulador.
- [ ] No añadiste secretos ni archivos generados.
- [ ] La documentación y el `CHANGELOG.md` están al día.
- [ ] Los commits siguen Conventional Commits.

La plantilla del PR incluye una lista más detallada.

## Reportar bugs

Usa la plantilla de issue e incluye:

- Versión de la app.
- Modelo y versión de Android.
- Pasos para reproducir el fallo.
- Logs relevantes, sin datos sensibles.

## Código de conducta

Al participar aceptas el [Código de conducta](CODE_OF_CONDUCT.md).
