# Avisos de terceros

UPR Proxy para Android es software libre bajo la licencia [MIT](LICENSE) © 2026
storm2801. Además del código propio, el proyecto usa o distribuye los
componentes de terceros que se listan a continuación. Cada uno mantiene su
propia licencia y sus titulares conservan todos los derechos.

## Dependencias incluidas en el APK

| Componente | Uso en el proyecto | Licencia | Texto o referencia |
|---|---|---|---|
| **AndroidX AppCompat** 1.6.1 | Componentes de interfaz y compatibilidad | Apache-2.0 | `https://developer.android.com/jetpack/androidx` |
| **Material Components for Android** 1.11.0 | Diseño Material 3, botones y temas | Apache-2.0 | `https://github.com/material-components/material-components-android` |
| **ConstraintLayout** 2.1.4 | Diseño de pantallas | Apache-2.0 | `https://developer.android.com/jetpack/androidx/releases/constraintlayout` |
| **RecyclerView** 1.3.2 | Lista de registros de sesión | Apache-2.0 | `https://developer.android.com/jetpack/androidx/releases/recyclerview` |
| **AndroidX Security Crypto** 1.1.0-alpha06 | `EncryptedSharedPreferences` y `MasterKey` | Apache-2.0 | `https://developer.android.com/jetpack/androidx/releases/security` |
| **AndroidX Core SplashScreen** 1.0.1 | Pantalla de arranque | Apache-2.0 | `https://developer.android.com/jetpack/androidx/releases/core` |
| **Gson** 2.11.0 | Lectura de manifiestos de actualización | Apache-2.0 | `https://github.com/google/gson` |
| **BouncyCastle** `bcprov-jdk15on` 1.67 | Verificación criptográfica de actualizaciones | Bouncy Castle License (estilo MIT) | `https://www.bouncycastle.org/licence.html` |
| **Kotlin** 2.2.20 (biblioteca estándar y plugin) | Lenguaje y runtime de la app | Apache-2.0 | `https://github.com/JetBrains/kotlin` |
| **AAR local `app/libs/hevtunnel-1.0.1.aar`** | Puente TUN/SOCKS5 (`org.amnezia.awg.hevtunnel.TProxyService` y `libhev-socks5-tunnel.so` en ARMv7, ARM64, x86 y x86_64) | El AAR se atribuye a Amnezia (`org.amnezia.awg`) y su librería nativa procede de **hev-socks5-tunnel** (MIT, © 2022 hev) | El AAR no incluye archivos de licencia internos; referencia de hev-socks5-tunnel: `https://github.com/heiher/hev-socks5-tunnel` |
| **Outfit** (The Outfit Project Authors) | Tipografía de la interfaz | SIL Open Font License 1.1 | [`licenses/Outfit-OFL.txt`](licenses/Outfit-OFL.txt) |

Las dependencias transitivas (Kotlin Coroutines, AndroidX Lifecycle, Annotation,
etc.) se enlazan bajo sus propias licencias Apache-2.0 o compatibles. Se pueden
consultar con `./gradlew app:dependencies`.

## Dependencias solo de pruebas

| Componente | Uso en el proyecto | Licencia |
|---|---|---|
| **JUnit** 4.13.2 | Pruebas unitarias | Eclipse Public License 1.0 |

## Servicios externos

- **GitHub Releases** se usa para publicar y descargar actualizaciones
  firmadas.
- **La red de la UPR** (proxy y portal cautivo) es el destino de la conexión
  configurada por el usuario.

UPR Proxy es un proyecto independiente y no cuenta con patrocinio, respaldo ni
mantenimiento oficial de la Universidad de Pinar del Río. Consulta
[TERMS.md](TERMS.md) y [PRIVACY.md](PRIVACY.md).
