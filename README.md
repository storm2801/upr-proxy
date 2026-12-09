<div align="center">

<img src="docs/logo.jpg" alt="UPR Proxy" width="150">

# UPR Proxy

**Navega por Internet desde la WiFi de la UPR sin configurar proxies manuales.**

[![Build](https://github.com/storm2801/upr-proxy/actions/workflows/build.yml/badge.svg)](https://github.com/storm2801/upr-proxy/actions/workflows/build.yml)
[![Release](https://img.shields.io/github/v/release/storm2801/upr-proxy?color=107530)](https://github.com/storm2801/upr-proxy/releases/latest)
[![License](https://img.shields.io/badge/license-MIT-107530.svg)](LICENSE)

[Español](README.md) · [English](README_EN.md)

</div>

---

## ¿Qué es?

UPR Proxy es una app para Android que envía **todo el tráfico del teléfono** a través del proxy de la Universidad de Pinar del Río (`proxy.upr.edu.cu:8080`). Lo hace creando una VPN local en el propio dispositivo: no cambia la configuración del WiFi ni necesitas tocar los ajustes de red del teléfono.

Con la app conectada puedes usar el navegador, WhatsApp, YouTube y el resto de aplicaciones como si estuvieras dentro de la red de la UPR.

## Requisitos

| | |
|---|---|
| ✅ Android | 8.0 o superior |
| ✅ Arquitectura | ARMv7 / ARM64 (móviles y tablets) |
| ✅ Red | WiFi de la UPR |
| ✅ Cuenta | Usuario y contraseña de la UPR |
| ❌ No compatible | iOS, Windows, macOS, Linux, Android TV |

## Instalación

1. Entra en [Releases](https://github.com/storm2801/upr-proxy/releases/latest) y descarga el archivo `UPRProxy-x.x.x.apk`.
2. Abre el APK desde las descargas del teléfono. Si Android lo bloquea, activa **Instalar apps desconocidas** para tu navegador o gestor de archivos:
   - **Ajustes → Aplicaciones → Acceso especial → Instalar apps desconocidas**.
3. Si Play Protect muestra un aviso, elige **Instalar de todos modos**.
4. Abre la app y acepta el aviso de bienvenida.

> La primera vez que pulses **Conectar**, Android pedirá permiso para crear una conexión VPN. Acepta el aviso para que la app pueda funcionar.

## Uso paso a paso

### 1. Conéctate a la WiFi de la UPR

Activa el WiFi del teléfono y conéctate a la red de la universidad.

### 2. Conéctate a la WiFi y autentica la intranet

Conéctate a la red WiFi de la UPR. Al pulsar **Conectar**, la app inicia sesión automáticamente en el portal de la intranet con tu usuario y contraseña. Solo tienes que hacerlo una vez al día: después la red recuerda tu dispositivo.

Si el login automático falla, toca **Abrir intranet UPR**, inicia sesión manualmente en el portal y vuelve a la app.

### 3. Abre UPR Proxy y escribe tus datos

En la pantalla principal escribe:

- **Usuario**: tu usuario de la UPR.
- **Contraseña**: tu contraseña de la UPR.

El servidor y el puerto ya vienen configurados (`proxy.upr.edu.cu:8080`); no tienes que cambiarlos.

### 4. Pulsa Conectar

Toca el botón verde **Conectar**. La app comprobará las credenciales contra el proxy, iniciará sesión en la intranet si hace falta y activará la VPN. Acepta el permiso de VPN si Android lo solicita.

### 5. Comprueba que está conectado

Cuando el estado cambie a **Conectado**, ya puedes navegar. En la tarjeta de estado verás el servidor, las conexiones activas, los datos transferidos, la velocidad y el tiempo de conexión.

Para desconectarte, vuelve a pulsar el botón, que ahora aparece como **Desconectar**.

## Muy importante: desactiva el proxy manual del WiFi

Para que la VPN funcione bien, el WiFi **no debe tener un proxy manual configurado**:

1. Ve a **Ajustes → Conexiones → WiFi**.
2. Toca el engranaje ⚙️ de la red de la UPR.
3. Busca **Proxy** y selecciona **Ninguno**.
4. Guarda los cambios.

> Si el proxy del WiFi está activo, Android intentará usarlo a la vez que la VPN y aparecerán errores de autenticación o de red.

## Actualizaciones

La app comprueba automáticamente si hay una versión nueva al abrirse:

1. Si existe una actualización, muestra el aviso **«Actualización disponible»**.
2. Pulsa **Actualizar ahora**.
3. La app descarga el APK, **verifica que está firmado con la clave oficial** y lanza la instalación.

No hace falta desinstalar ni volver a escribir los datos. Si Android pide permiso para instalar apps desconocidas, concédelo y vuelve a la app.

## Solución de problemas

| Problema | Solución |
|---|---|
| «No se pudo verificar el proxy» | Revisa usuario y contraseña, y que estés en la WiFi de la UPR. También puedes pulsar **Conectar de todos modos**. |
| Error `407` | Las credenciales del proxy son incorrectas. Vuelve a escribirlas. |
| La intranet no abre | Conéctate primero a la WiFi de la UPR y espera al portal cautivo. |
| No navega aunque diga «Conectado» | Comprueba que el proxy manual del WiFi esté en **Ninguno** y reconecta. |
| La app se cierra o se desconecta sola | Desactiva la optimización de batería para UPR Proxy en los ajustes del teléfono. |
| Play Protect bloquea la instalación | Elige **Instalar de todos modos** o desactiva temporalmente el análisis de Play Protect. |

Los logs y el diagnóstico están disponibles desde el **menú de desarrollador**: toca 7 veces la versión en la parte inferior de la pantalla principal.

## Privacidad

- El usuario y la contraseña se guardan **cifrados** en el teléfono mediante el Android Keystore.
- Las credenciales solo se envían al proxy de la UPR para autenticarte.
- La app no recopila estadísticas ni envía datos a terceros.

## Compilar

Requisitos: JDK 17 y Android SDK 34.

```bash
git clone https://github.com/storm2801/upr-proxy.git
cd upr-proxy
./gradlew assembleRelease
```

El APK firmado se genera en `app/build/outputs/apk/release/`.

## Documentación técnica

- [Instalación detallada](docs/INSTALL.md)
- [Arquitectura](docs/ARCHITECTURE.md)
- [Configuración del entorno](docs/SETUP.md)
- [Ramas y versionado](docs/BRANCHES.md)
- [CI/CD](docs/CI-CD.md)

## Créditos

- **Creadores:** [@storm2801](https://github.com/storm2801) y [@m4rc3lex](https://github.com/m4rc3lex)

## Licencia

MIT — consulta [LICENSE](LICENSE).
