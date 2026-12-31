<div align="center">

<img src="docs/brand/hero.svg" alt="UPR Proxy — Internet en la WiFi del campus" width="100%">

<br>

[![Última versión](https://img.shields.io/github/v/release/storm2801/upr-proxy?style=flat-square&color=1F9D55&label=versi%C3%B3n)](https://github.com/storm2801/upr-proxy/releases/latest)
[![Build](https://img.shields.io/github/actions/workflow/status/storm2801/upr-proxy/build.yml?style=flat-square&color=2ECC71&label=build)](https://github.com/storm2801/upr-proxy/actions/workflows/build.yml)
[![Android](https://img.shields.io/badge/Android-8.0%2B-1F9D55?style=flat-square&logo=android&logoColor=white)](https://developer.android.com)
[![Licencia](https://img.shields.io/github/license/storm2801/upr-proxy?style=flat-square&color=2ECC71)](LICENSE)

[Español](README.md) · [English](README_EN.md) · [Descargar APK](https://github.com/storm2801/upr-proxy/releases/latest) · [Documentación](docs/)

</div>

## ¿Qué es?

**UPR Proxy** conecta tu Android a la WiFi de la Universidad de Pinar del Río y te da Internet sin configurar proxies a mano. La app crea una **VPN local**: todo el tráfico del teléfono sale por el proxy de la UPR con tu cuenta del campus.

> ¿Prefieres computadora? También existe **[UPR Proxy Desktop](https://github.com/storm2801/upr-proxy-desktop)** para Windows, macOS y Linux, con la misma identidad visual.

| | |
|---|---|
| **Un botón** | Escribe usuario y contraseña una vez. Después solo pulsas **Conectar**. |
| **Login automático** | Si el portal cautivo está pendiente, la app inicia sesión sola en la intranet. |
| **Sin proxy manual** | No toques los ajustes de red del teléfono. La VPN se encarga de todo. |
| **Actualizaciones firmadas** | Aviso al abrir, manifiesto firmado Ed25519, SHA-256, `versionCode` y firma del APK verificados antes de instalar. |
| **Intranet directa** | El tráfico a `*.upr.edu.cu` y a los rangos IPv4 privados sale directo por la WiFi; el resto usa el proxy. |
| **Tema claro y oscuro** | Cambia entre modo oscuro y claro desde el botón luna/sol de la cabecera, igual que en la app de escritorio. |

## Capturas

<div align="center">
  <img src="docs/screenshots/demo.gif" alt="Demostración animada: inicio, conexión, «Acerca de» con los creadores y tema claro" width="340">
</div>

| Sin conexión (oscuro) | Sin conexión (claro) |
| --- | --- |
| ![Pantalla principal en modo oscuro sin conexión](docs/screenshots/black-theme.png) | ![Pantalla principal en modo claro sin conexión](docs/screenshots/white-theme.png) |

| Conectado (oscuro) | Conectado (claro) |
| --- | --- |
| ![Pantalla principal conectada en modo oscuro](docs/screenshots/connected-dark.png) | ![Pantalla principal conectada en modo claro](docs/screenshots/connected-light.png) |

| «Acerca de» · Creadores (oscuro) | «Acerca de» · Creadores (claro) |
| --- | --- |
| ![Creadores en Acerca de, modo oscuro](docs/screenshots/about-creators.png) | ![Creadores en Acerca de, modo claro](docs/screenshots/about-creators-light.png) |

<p align="center"><sub>Estado, métricas de tráfico y acceso directo a la intranet en una sola pantalla. Las capturas «Conectado» son una demostración en emulador con un proxy local simulado (<code>10.0.2.2:18080</code>), no una validación de la red de la UPR.</sub></p>

## Cómo funciona

<img src="docs/brand/flow.svg" alt="Flujo: apps, VPN local, puente SOCKS5, proxy UPR e Internet" width="100%">

La app captura el tráfico con una interfaz TUN, lo pasa por un puente SOCKS5 en `127.0.0.1:1080` y lo envía al proxy de la UPR con autenticación Basic. Tus credenciales se guardan en el teléfono cifradas con **AES-256-GCM**.

<details>
<summary><b>Ver el flujo de conexión</b></summary>

<br>

```mermaid
%%{init: {'theme':'base','themeVariables':{'primaryColor':'#0B4024','primaryTextColor':'#F3FAF5','primaryBorderColor':'#2ECC71','lineColor':'#1F9D55','secondaryColor':'#08301B','tertiaryColor':'#04160C','fontFamily':'Segoe UI, Roboto, Helvetica, Arial, sans-serif','actorBkg':'#0B4024','actorBorder':'#2ECC71','actorTextColor':'#F3FAF5','signalColor':'#2ECC71','signalTextColor':'#B5D6C1','noteBkgColor':'#08301B','noteBorderColor':'#B5D6C1'}}}%%
sequenceDiagram
    autonumber
    actor U as Usuario
    participant A as App
    participant P as Portal UPR
    participant V as VPN local
    participant X as Proxy UPR

    U->>A: Pulsa Conectar
    A->>X: Prueba de conexión
    alt Portal cautivo pendiente
        A->>P: Login automático
        P-->>A: Sesión iniciada
        A->>X: Reintenta la prueba
    end
    A->>V: Crea el túnel TUN
    V->>X: Tráfico del teléfono
    X-->>V: Internet
```

</details>

## Instalar

1. Descarga el APK desde **[Releases](https://github.com/storm2801/upr-proxy/releases/latest)**.
2. Abre el archivo desde las descargas del teléfono.
3. Si Play Protect muestra un aviso, elige **Instalar de todos modos**. Es normal en apps distribuidas fuera de Play Store.
4. Abre la app, escribe tu usuario y contraseña de la UPR y pulsa **Conectar**. Acepta el permiso de VPN la primera vez.

> **¿Qué APK descargo?** `UPRProxy-<versión>.apk` es el único APK de cada release. Instálalo en cualquier equipo; el actualizador interno usa ese mismo archivo.

**Requisitos:** Android 8.0 o superior · ARMv7/ARM64 · WiFi de la UPR · cuenta de la UPR.

## Uso diario

1. Conéctate a la WiFi de la UPR.
2. Abre UPR Proxy. Tus datos ya están guardados.
3. Pulsa **Conectar**. La app autentica la intranet si hace falta y activa la VPN.
4. Cuando el estado cambie a **Conectado**, navega con normalidad.

Si el login automático falla, usa **Abrir intranet UPR**, inicia sesión en el portal y vuelve a la app. También puedes elegir **Conectar de todos modos**.

## Problemas frecuentes

| Problema | Solución |
|---|---|
| «No se pudo verificar el proxy» | Revisa usuario y contraseña, y confirma que estás en la WiFi de la UPR. |
| Error `407` | Credenciales incorrectas. Vuelve a escribirlas. |
| Dice «Conectado» pero no navega | Pon el proxy del WiFi en **Ninguno** y reconecta. |
| Play Protect bloquea la instalación | Elige **Instalar de todos modos**. |
| La conexión se corta en segundo plano | Desactiva la optimización de batería para UPR Proxy. |

Más detalles en [Preguntas frecuentes](docs/FAQ.md) y [Solución de problemas](docs/INSTALL.md).

## Privacidad

- Usuario y contraseña se guardan cifrados con **Android Keystore**.
- Las credenciales solo se envían al proxy y al portal de la UPR para autenticarte.
- Sin analíticas, sin rastreadores y sin servidores propios.
- El diagnóstico solo se comparte si tú lo pides.

Más detalles en [PRIVACY.md](PRIVACY.md).

## Compilar

Requisitos: **JDK 17** y **Android SDK 36**.

```bash
git clone https://github.com/storm2801/upr-proxy.git
cd upr-proxy
./gradlew assembleRelease
```

El APK firmado queda en `app/build/outputs/apk/release/`.

## Documentación

| | |
|---|---|
| [Instalación y solución de problemas](docs/INSTALL.md) | Guía completa para usuarios |
| [Preguntas frecuentes (FAQ)](docs/FAQ.md) | Dudas de uso, privacidad, diagnóstico y soporte |
| [Arquitectura](docs/ARCHITECTURE.md) | Componentes y flujo interno |
| [Configuración](docs/SETUP.md) | Entorno de desarrollo |
| [Ramas y versiones](docs/BRANCHES.md) | Flujo de trabajo del repo |
| [CI/CD](docs/CI-CD.md) | Compilación y releases automáticos |
| [Actualizaciones firmadas](docs/ACTUALIZACIONES.md) | Manifiesto Ed25519, claves y verificación de APK |
| [Términos de uso](TERMS.md) | Condiciones de uso y aviso de no afiliación |
| [Privacidad](PRIVACY.md) | Datos que trata la app y permisos |
| [Avisos de terceros](THIRD_PARTY_NOTICES.md) | Licencias de componentes incluidos |

## Créditos

**Creadores:**

- **Héctor Manuel Gutiérrez** — [@storm2801](https://github.com/storm2801).
- **Marcel Expósito del Collado** — [@m4rc3lex](https://github.com/m4rc3lex).

## Licencia

Código bajo licencia [MIT](LICENSE) © 2026 storm2801. Traducción de referencia
en [LICENSE.es.md](LICENSE.es.md).

La tipografía **Outfit** se incluye bajo la SIL Open Font License 1.1; el texto
está en [`licenses/Outfit-OFL.txt`](licenses/Outfit-OFL.txt). El resto de
componentes de terceros y sus licencias están en
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

Al usar, compilar o distribuir el proyecto aceptas [TERMS.md](TERMS.md); el
tratamiento de datos se describe en [PRIVACY.md](PRIVACY.md).
