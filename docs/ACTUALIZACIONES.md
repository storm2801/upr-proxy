# Actualizaciones firmadas

UPR Proxy Android incorpora un actualizador firmado desde la versión **2.1.0**.
La app consulta un manifiesto firmado con Ed25519, verifica la firma con una
clave pública embebida, elige el APK compatible con la firma instalada,
descarga el archivo con reanudación y solo lo entrega al instalador tras
comprobar tamaño, SHA-256, `versionCode`, paquete y firma del APK.

La versión **2.1.1** mantiene el mismo esquema firmado, claves y reglas del
manifiesto; solo publica la corrección de acceso directo a la intranet.
La versión **2.2.0** conserva el mismo esquema, manifiesto y claves; añade
diagnóstico sanitizado, tolerancia a cambios de red y ayuda de batería.
La versión **2.2.1** mantiene el mismo esquema, manifiesto y claves; alinea los
botones de «Acerca de», añade documentos legales y actualiza la identidad visual.
La versión **2.2.2** mantiene el mismo esquema, manifiesto y claves; renueva
los banners y las capturas del README y suaviza el aviso de proyecto
independiente. La comprobación de actualizaciones sigue usando el manifiesto
firmado.

Las versiones anteriores (como 2.0.4) no tienen este actualizador: pueden
instalar 2.1.0 manualmente desde la release. A partir de 2.1.0 las versiones
nuevas se avisan y aplican desde la app.

## Aviso al usuario

- Al abrir la app se consulta el manifiesto en segundo plano. Si hay una
  versión nueva se muestra un diálogo con versión, fecha, tamaño, notas y las
  acciones **Actualizar ahora** y **Más tarde**.
- Si la comprobación automática falla (sin red, GitHub no responde, manifiesto
  inválido, etc.) no molesta al usuario.
- En el menú de desarrollo, **Buscar actualizaciones** hace una comprobación
  manual que sí muestra el resultado o el error.
- El diálogo muestra un resumen limpio de 3 líneas de las notas; **Ver todo**
  abre el texto completo en un diálogo desplazable. Si el manifiesto no trae
  notas, la sección se oculta y los botones quedan visibles en pantalla.
- Si el usuario pulsa **Más tarde**, cierra el diálogo o pulsa fuera, se guarda
  el `versionCode` pospuesto. La comprobación automática no vuelve a ofrecer
  esa versión; sí la ofrece una versión con `versionCode` mayor o cuando el
  usuario busca manualmente.
- El campo `mandatory` del manifiesto **no bloquea la actualización**: solo
  cambia el título, el subtítulo y el énfasis del aviso. **Más tarde** sigue
  disponible siempre y el diálogo nunca impide usar la app.
- Mientras se descarga se muestra progreso con porcentaje y bytes. Si falla,
  se ofrece **Reintentar**.

## Manifiesto y firma

Los archivos se publican en la última release de GitHub:

- `https://github.com/storm2801/upr-proxy/releases/latest/download/manifest.json`
- `https://github.com/storm2801/upr-proxy/releases/latest/download/manifest.json.sig`

No se usa la API de GitHub para consultar la versión. El APK se descarga de
`https://github.com/storm2801/upr-proxy/releases/download/<tag>/<name>`.

### `manifest.json`

```json
{
  "schema": 1,
  "product": "upr-proxy-android",
  "version": "2.1.0",
  "tag": "v2.1.0",
  "channel": "stable",
  "published_at": "2026-12-23T00:00:00Z",
  "mandatory": false,
  "notes": "Novedades de la versión...",
  "assets": [
    {
      "os": "android",
      "arch": "universal",
      "kind": "apk",
      "name": "UPRProxy-2.1.0.apk",
      "size": 12345678,
      "sha256": "<64 caracteres hexadecimales en minúscula>",
      "version_code": 70
    },
    {
      "os": "android",
      "arch": "universal",
      "kind": "apk",
      "name": "UPRProxy-key8e637c7c.apk",
      "size": 12345678,
      "sha256": "<64 caracteres hexadecimales en minúscula>",
      "version_code": 70,
      "signature_prefix": "8e637c7c"
    }
  ]
}
```

Reglas que valida el cliente antes de confiar en el manifiesto:

- `schema` debe ser `1`, `product` debe ser `upr-proxy-android`, `channel`
  debe ser `stable`.
- `version` es semántica (`MAYOR.MENOR.PARCHE[-pre]`) y `tag` debe ser
  exactamente `v<version>`.
- `published_at` no vacío (máximo 64 caracteres), `mandatory` booleano y
  `notes` de hasta 32 KiB.
- Cada activo debe tener `os = android`, `arch = universal`, `kind = apk`,
  un `name` terminado en `.apk` sin rutas ni caracteres fuera de
  `[A-Za-z0-9._-]`, tamaño entre 1 byte y 512 MiB, SHA-256 hexadecimal de 64
  caracteres y `version_code` positivo. Todos los APK deben compartir el
  mismo `version_code`.
- `signature_prefix` es opcional: 8 caracteres hexadecimales en minúscula que
  identifican la huella SHA-256 de la firma del APK. El APK principal no lleva
  prefijo y se usa como opción para instalaciones nuevas o con la clave
  principal. Los APK con prefijo permiten actualizar instalaciones firmadas
  con otra clave histórica. No puede haber dos activos con el mismo nombre ni
  con el mismo prefijo.
- La app elige el APK cuyo `signature_prefix` coincide con los 8 primeros
  caracteres hexadecimales de la huella SHA-256 de la firma instalada; si no
  existe, usa el APK principal sin prefijo.
- La actualización solo se ofrece si `version_code` supera al `versionCode`
  instalado. Un manifiesto firmado con una versión igual o anterior se
  considera «al día».

### `manifest.json.sig`

```json
{
  "schema": 1,
  "key_id": "android-2026-01",
  "signature": "<64 bytes Ed25519 en base64>"
}
```

La firma cubre **los bytes exactos** de `manifest.json` tal como se publican.
Cualquier cambio en el manifiesto invalida la firma. Si `key_id` no está entre
las claves públicas embebidas en `UpdateManifest.kt`, la actualización se
rechaza.

### Claves

Las claves públicas viven en `UpdateManifest.kt`. El APK incluye dos para
permitir rotación:

| `key_id` | Uso |
| --- | --- |
| `android-2026-01` | Clave activa de firma. |
| `android-2027-01` | Clave de rotación preparada. |

Las claves privadas nunca se guardan en el repositorio. En GitHub Actions se
usan los secretos:

- `UPDATE_SIGNING_KEY`: clave privada PKCS#8 Ed25519 de `android-2026-01`, en
  PEM o en base64 del PEM.
- `UPDATE_SIGNING_KEY_NEXT`: reservada para la futura rotación a
  `android-2027-01`; el workflow actual no la usa.

Procedimiento de rotación:

1. Generar el par nuevo y añadir la clave pública a `ANDROID_KEYS` en
   `UpdateManifest.kt` y a `ANDROID_PUBLIC_KEYS` en
   `scripts/update-manifest.mjs` con un `key_id` nuevo.
2. Publicar una release firmada todavía con la clave activa, para que los
   clientes actualizados reciban la clave nueva embebida.
3. Guardar la clave privada nueva en `UPDATE_SIGNING_KEY_NEXT` y, cuando la
   release anterior lleve tiempo publicada, moverla a `UPDATE_SIGNING_KEY` y
   cambiar el `--key-id` del workflow.

## Descarga y verificación

1. Se descargan `manifest.json` (máximo 64 KiB) y `manifest.json.sig` (máximo
   4 KiB) con timeout de 15 s. Todas las redirecciones deben permanecer en
   `github.com` o subdominios de `githubusercontent.com`; se rechazan URLs sin
   HTTPS, con usuario/contraseña, puertos distintos de 443 o hosts ajenos.
2. Si la red actual es la WiFi de la UPR, se usa el proxy corporativo con las
   credenciales guardadas mediante `CampusHttp`; si no, conexión directa. Las
   credenciales del proxy nunca se envían a GitHub: solo se usan en el
   `CONNECT` hacia el proxy local.
3. El APK se descarga en `cacheDir/updates/UPRProxy-<versión>.apk.part`. Si ya
   hay bytes parciales se pide `Range: bytes=N-` y se continúa solo si el
   servidor responde `206`; si responde `200` se reinicia la descarga. Se
   rechaza cualquier tamaño que no coincida con el del manifiesto.
4. Los fallos de red y los HTTP 408, 429, 5xx se reintentan hasta 4 intentos
   con esperas de 1, 2 y 4 segundos. Un HTTP 4xx definitivo, un host no
   permitido o un fallo de verificación no se reintentan.
5. Al completar se verifica el tamaño, el SHA-256 y, tras renombrar a
   `UPRProxy-<versión>.apk`, que el APK pertenezca a `com.upr.proxy`, tenga el
   `versionCode` del manifiesto y esté firmado con los mismos certificados que
   la app instalada. Si algo falla se borran el `.part` y el archivo final y
   se informa del error.
6. Los archivos de versiones anteriores de la carpeta de caché se eliminan al
   iniciar una descarga. No se ejecutan scripts descargados.

## Publicación

El workflow `.github/workflows/release.yml` construye los APK, calcula
`SHA256SUMS.txt`, extrae las notas de `CHANGELOG.md`, genera `manifest.json` y
`manifest.json.sig` con `scripts/update-manifest.mjs` usando el secreto
`UPDATE_SIGNING_KEY`, verifica la firma con las claves embebidas, publica los
archivos en la release y descarga el manifiesto publicado para comprobarlo de
nuevo.

- Si la sección de la versión en `CHANGELOG.md` empieza por `[MANDATORY]`, el
  workflow genera el manifiesto con `mandatory: true` y elimina el marcador de
  las notas publicadas. La app lee únicamente el campo firmado del manifiesto;
  no interpreta prefijos en las notas.
- Si falta el APK principal `UPRProxy-<versión>.apk`, el manifiesto no se
  genera y el workflow falla. Los APK alternativos `UPRProxy-key<8hex>.apk` se
  incluyen automáticamente con su `signature_prefix`.
- El script `scripts/update-manifest.mjs` usa solo módulos integrados de Node
  y se prueba en CI con `node --test scripts/update-manifest.test.mjs`.

## Pruebas

- `UpdateManifestTest` (JUnit) usa el vector firmado compartido
  `app/src/test/resources/android-vector.json` con el actualizador de
  escritorio (`crates/update/tests/android_vector.rs`). Comprueba firma,
  selección de APK por firma instalada, `versionCode`, rechazo de
  manipulaciones, campos estrictos y que `mandatory` solo depende del campo
  firmado.
- `UpdateNetworkTest` comprueba hosts y redirecciones permitidas, códigos de
  redirección y límites de lectura.
- `DirectRoutePolicyTest` comprueba dominios UPR y señuelos, rangos IPv4
  privados y sus bordes, validación estricta de IPv4, caché con TTL y
  preferencia por IPv4 al ordenar direcciones.
- `scripts/update-manifest.test.mjs` comprueba el mismo vector y la generación,
  firma y verificación del manifiesto.
- La validación real de una descarga e instalación con la VPN y la WiFi de la
  UPR requiere un dispositivo físico; CI verifica compilación, lint y pruebas
  JVM.
