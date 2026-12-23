# CI/CD

El repositorio tiene dos workflows separados:

| Workflow | Cuándo se ejecuta | Qué hace |
|---|---|---|
| `.github/workflows/build.yml` (CI) | Push a `main`, pull requests y ejecución manual | Prueba el generador del manifiesto con Node, compila debug, ejecuta `lintDebug` y `testDebugUnitTest`, y guarda el APK debug como artefacto |
| `.github/workflows/release.yml` | Push de etiquetas `v*` o ejecución manual | Comprueba que la etiqueta coincida con `versionName`, firma el APK release, calcula `SHA256SUMS.txt`, genera y firma `manifest.json` + `manifest.json.sig`, publica la release y verifica el manifiesto descargado |

## Flujo de CI

```
PR o push a main → JDK 17 + Node 22 → node --test scripts/update-manifest.test.mjs → Caché Gradle → assembleDebug + lintDebug + testDebugUnitTest → artifact debug
```

La CI no necesita secretos de firma.

## Flujo de release

```
Tag vX.Y.Z → Comprobar versionName → Restaurar keystore → assembleRelease + APK histórico → SHA-256 → notas de CHANGELOG.md ([MANDATORY] opcional) → manifest.json + manifest.json.sig (Ed25519) → Verificar firma → GitHub Release → Verificar manifiesto publicado
```

Duración típica: 2-4 minutos.

## Secrets necesarios

En Settings → Secrets and variables → Actions:

| Secret | Contenido |
|---|---|
| `KEYSTORE_BASE64` | Salida de `base64 -w0 upr-proxy.jks` |
| `KEYSTORE_PASSWORD` | Contraseña del keystore |
| `KEY_ALIAS` | Alias (por ejemplo `upr-proxy`) |
| `KEY_PASSWORD` | Contraseña de la clave |
| `UPDATE_SIGNING_KEY` | Clave privada PKCS#8 Ed25519 de `android-2026-01` en PEM o base64 del PEM; firma `manifest.json` |
| `UPDATE_SIGNING_KEY_NEXT` | Reservada para la rotación a `android-2027-01`; el workflow actual no la usa |
| `KEYSTORE_ALT_BASE64` | Opcional: keystore histórico alternativo |
| `KEYSTORE_ALT_PASSWORD` | Opcional: contraseña del keystore alternativo |
| `KEY_ALIAS_ALT` | Opcional: alias del keystore alternativo |
| `KEY_PASSWORD_ALT` | Opcional: contraseña de la clave alternativa |

## Crear un keystore de prueba

Solo para pruebas locales en una copia desechable; nunca subas el keystore ni
las contraseñas al repositorio:

```bash
keytool -genkeypair -v -keystore upr-proxy.jks -alias upr-proxy -keyalg RSA -keysize 2048 -validity 10000
base64 -w0 upr-proxy.jks > keystore.b64
```

Copia `keystore.b64` al secret `KEYSTORE_BASE64`.

## Resultado

- Sin etiqueta: APK debug como artifact (14 días).
- Con etiqueta `v*`: release público con `UPRProxy-<versión>.apk`, la variante
  de clave histórica si está configurada, `SHA256SUMS.txt`, `manifest.json` y
  `manifest.json.sig`. El workflow descarga ambos archivos de la release
  publicada y vuelve a verificar la firma.
- Si la etiqueta no coincide con `versionName` de `app/build.gradle`, el
  workflow falla antes de firmar.
- `version.json` se actualiza a mano en el PR de release; el workflow no lo
  sobrescribe.
- El manifiesto firmado y su verificación en la app se detallan en
  [ACTUALIZACIONES.md](ACTUALIZACIONES.md).
