# Contribuir a UPR Proxy

Gracias por ayudar con **UPR Proxy**. Este proyecto es la aplicación Android
para conectarte a la red de la Universidad de Pinar del Río, escrita en
**Kotlin** con recursos XML y Material 3. Comparte identidad visual y flujo de
trabajo con [UPR Proxy Desktop](https://github.com/storm2801/upr-proxy-desktop).

- Repositorio Android y APK (este): `storm2801/upr-proxy`.
- Aplicación de escritorio: [`storm2801/upr-proxy-desktop`](https://github.com/storm2801/upr-proxy-desktop).
- Arquitectura y componentes: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md).

## Código de conducta

Al participar en el proyecto aceptas el [Código de conducta](CODE_OF_CONDUCT.md).
Sé respetuoso y constructivo. Se aceptan críticas técnicas, no ataques
personales, discriminación ni acoso. Los mantenedores pueden moderar issues,
comentarios y PRs para mantener un espacio colaborativo.

## Proyecto independiente y documentos legales

UPR Proxy es un proyecto independiente mantenido por la comunidad. No cuenta
con afiliación, patrocinio ni respaldo oficial de la Universidad de Pinar del
Río (UPR). Al contribuir aceptas que tu aportación se publique bajo la licencia
MIT del proyecto y los [Términos de uso](TERMS.md).
No incluyas credenciales, datos personales ni material de terceros sin permiso.
Los detalles sobre datos y componentes de terceros están en
[PRIVACY.md](PRIVACY.md) y [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Cómo empezar

### Requisitos

- **JDK 17** (Temurin recomendado).
- **Android SDK 36**: `platforms;android-36` y `build-tools;36.0.0`.
- Un dispositivo o emulador Android 8.0 (API 26) o superior para pruebas de
  interfaz.
- No se necesita keystore para compilar en debug.

### Preparar el entorno

```sh
git clone https://github.com/storm2801/upr-proxy.git
cd upr-proxy
echo "sdk.dir=$ANDROID_HOME" > local.properties
./gradlew assembleDebug
```

Por defecto Gradle usa `google()` y `mavenCentral()`. Si tu red tiene acceso
lento a esos repositorios, activa los espejos de Aliyun con `-PuprMirrors` o
exportando `UPR_USE_MIRRORS=1` antes de ejecutar `./gradlew`.

El APK debug queda en `app/build/outputs/apk/debug/app-debug.apk`. Para
instalarlo en un dispositivo o emulador conectado:

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

La guía ampliada de SDK en Linux está en [`docs/SETUP.md`](docs/SETUP.md).

## Flujo de trabajo

1. Revisa los issues y PRs abiertos antes de tocar archivos compartidos.
2. Abre un issue o comenta en el PR existente si el cambio es grande o afecta
   a varias pantallas.
3. Crea una rama desde `main`. Una tarea por rama.
4. Usa mensajes de commit claros con estilo
   [Conventional Commits](https://www.conventionalcommits.org/es/v1.0.0/): por
   ejemplo `fix(intranet): ...`, `feat(ui): ...`, `docs: ...`,
   `chore(release): ...`.
5. Ejecuta las comprobaciones locales antes de abrir el PR.
6. Explica en el PR el problema, el cambio, las pantallas afectadas y cómo lo
   probaste. Adjunta capturas si cambia la interfaz.

### Ramas

- `main` es la rama estable. Los cambios entran por PR; no se trabaja
  directamente en ella salvo documentación o releases.
- `feat/*`, `fix/*`, `docs/*` y `release/*` son ramas de trabajo.
- No reescribas historia publicada ni hagas `push --force` sobre `main` ni
  ramas de otras personas. No borres ramas, worktrees ni archivos de otros.

## Guía de estilo y arquitectura

- **Lógica en Kotlin, UI en XML:** mantén la lógica de VPN, red y
  actualizaciones separada de las pantallas. Las actividades solo leen estado,
  actualizan vistas y disparan acciones.
- **Núcleo sin UI:** `Socks5HttpBridge`, `ProxyForwarder`, `TestConnection`,
  `UpdateChecker` y `SecurePrefs` no deben depender de vistas ni actividades.
- **No toques la red del usuario en pruebas:** la VPN, las rutas, el llavero,
  las preferencias reales y el keystore histórico no se modifican para «hacer
  pasar» una prueba.
- **Formato y lints:** Kotlin con indentación de 4 espacios, recursos XML con
  nombres en `snake_case` y sin colores hardcodeados nuevos en código si existe
  un recurso en `colors.xml`.
- **Interfaz:** mantén el diseño **bento oscuro**, la **paleta verde**, la
  tipografía **Outfit** embebida y los textos en **español**. No incluyas
  nombres personales en la interfaz ni en artefactos públicos.
- **Animaciones:** deben ser ligeras y respetar preferencias del sistema. Los
  orbes y el gráfico de actividad pausan sus animaciones al salir de pantalla.
- **Mensajes de error:** claros para el usuario, en español y sin filtrar
  credenciales.
- **Logs:** solo en memoria, con buffer acotado; nunca escribas logs en disco ni
  incluyas contraseñas o tokens.
- **Compatibilidad:** no rompas Android 8.0+ ni las arquitecturas
  `arm64-v8a` / `armeabi-v7a`.

## Comprobaciones antes de un PR o release

Desde la raíz del repositorio:

```sh
node scripts/check-version.mjs
node --test scripts/update-manifest.test.mjs
./gradlew assembleDebug
./gradlew lintDebug
./gradlew testDebugUnitTest
```

Además:

- Verifica que la CI pase en `.github/workflows/build.yml`.
- En cambios de interfaz, prueba la app en tu dispositivo o emulador y adjunta
  captura si aplica. Usa datos de ejemplo, nunca credenciales reales.
- Las credenciales reales van siempre a `EncryptedSharedPreferences`; nunca a
  texto plano, logs, fixtures ni capturas.
- No subas `keystore.properties`, `*.jks`, `*.keystore`, `local.properties`,
  `*.apk`, `*.aab` ni `*.hprof`.
- Actualiza `CHANGELOG.md` si el cambio es visible para el usuario.

## Pruebas sin romper la configuración del equipo

La app puede tocar la VPN del sistema, la red o las preferencias si se usa con
credenciales reales. Para evitar dejar el equipo sin conexión:

1. No cambies VPN, rutas, reglas de firewall ni configuración de red para
   «hacer pasar» una prueba.
2. Antes de probar, respalda y anota el SHA-256 de tus preferencias de la app y
   el estado de la VPN del dispositivo/emulador.
3. Usa un emulador desechable, un upstream simulado o datos de ejemplo en vez
   de conectar contra la red real cuando sea posible.
4. No uses el keystore histórico del mantenedor para pruebas locales: para
   verificar la firma de release usa una copia local o un keystore de prueba.
5. Al terminar, comprueba que no quedan procesos de prueba, VPN activas ni
   cambios en la red del dispositivo.
6. Nunca borres credenciales del llavero ni las preferencias reales durante una
   prueba automática.

Atajos útiles de depuración en emulador:

- `adb shell input tap x y`: pulsa un botón por coordenadas.
- `adb shell uiautomator dump /sdcard/ui.xml && adb shell cat /sdcard/ui.xml`:
  consulta textos y `resource-id` visibles.
- `adb shell am force-stop com.upr.proxy`: detiene la app tras una prueba.
- `adb exec-out screencap -p > captura.png`: toma una captura sin credenciales
  reales.

## Releases

- Las versiones se etiquetan como `vX.Y.Z` y se documentan en `CHANGELOG.md`
  (formato Keep a Changelog).
- `versionName` en `app/build.gradle` debe coincidir con la etiqueta y con
  `version.json`.
- Pasos de una release:
  1. Actualizar `versionCode` (entero creciente) y `versionName` en
     `app/build.gradle`.
  2. Mover las notas de `[Unreleased]` a `[X.Y.Z] - fecha` en `CHANGELOG.md`.
  3. Actualizar `version.json` (`versionCode`, `versionName`, `apkUrl`,
     `changelog`, `mandatory`, `publishedAt`).
  4. Actualizar referencias de versión en `README.md`, `README_EN.md` y la
     plantilla de issue si aplica.
  5. Fusionar el PR de release en `main` y crear/empujar la etiqueta `vX.Y.Z`
     (debe coincidir con `versionName` de `app/build.gradle`).
  6. El workflow `.github/workflows/release.yml` comprueba esa coincidencia,
     firma el APK con los secretos del repositorio y publica la release con
     `UPRProxy-<versión>.apk`.
  7. Verificar el APK publicado, el `versionCode` y la actualización desde la
     app.
- No mezcles etiquetas de Android con las de escritorio (`desktop-vX.Y.Z`).
- No incluyas nombres personales en la interfaz ni en artefactos públicos.

## Seguridad

Si encuentras una vulnerabilidad, no publiques credenciales, tokens ni datos
personales en un issue público. Usa el aviso privado de seguridad de GitHub del
repositorio o contacta al mantenedor `@storm2801` con los pasos de reproducción.
Los reportes de errores deben incluir versión, modelo, versión de Android,
pasos y mensajes exactos, con credenciales y datos sensibles tachados. Más
detalles en [`SECURITY.md`](SECURITY.md).

## Colaboradores

- **[@storm2801](https://github.com/storm2801)** — Héctor Manuel: idea,
  desarrollo del núcleo, app Android, empaquetado y CI.
- **[@m4rc3lex](https://github.com/m4rc3lex)** — Marcel: colaborador en
  validación Linux y paridad con la app de escritorio.
