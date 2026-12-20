# Ramas y versionado

## Ramas

| Rama | Uso |
|---|---|
| `main` | Versión estable; los cambios entran por PR |
| `feat/*` | Una función por rama |
| `fix/*` | Corrección puntual |
| `docs/*` | Documentación |
| `release/*` | Preparación de una release |

## Flujo

1. Crea una rama desde `main`:

   ```bash
   git checkout main
   git pull origin main
   git checkout -b feat/mi-funcion
   ```

2. Haz el cambio y ejecuta las comprobaciones locales:

   ```bash
   ./gradlew assembleDebug lintDebug testDebugUnitTest
   ```

3. Escribe commits con [Conventional Commits](https://www.conventionalcommits.org/es/v1.0.0/):

   ```bash
   git add -A
   git commit -m "feat(ui): nuevo panel de estado"
   git push -u origin feat/mi-funcion
   ```

4. Abre un PR hacia `main` usando la plantilla del repositorio.

No se reescribe historia publicada ni se hace `push --force` sobre `main` ni
sobre ramas de otras personas.

## Publicar una release

1. Actualiza `versionCode`, `versionName` en `app/build.gradle` y los campos de
   `version.json`.
2. Mueve las notas de `CHANGELOG.md` a `[X.Y.Z] - fecha`.
3. Fusiona el PR de release en `main`.
4. Crea y empuja la etiqueta `vX.Y.Z` (debe coincidir con `versionName`):

   ```bash
   git checkout main
   git pull origin main
   git tag -a vX.Y.Z -m "Release X.Y.Z"
   git push origin vX.Y.Z
   ```

5. El workflow `.github/workflows/release.yml` compila, firma, genera
   `SHA256SUMS.txt` y publica la release con los APK.

## Versionado

Formato: `MAJOR.MINOR.PATCH[-betaN|-rcN]`

- `1.0.0-betaN` → Fase de pruebas
- `1.0.0-rcN` → Release candidate
- `1.0.0` → Estable
- `1.0.1` → Corrección
- `1.1.0` → Nueva función
- `2.0.0` → Cambio incompatible (por ejemplo, migración a Kotlin)
