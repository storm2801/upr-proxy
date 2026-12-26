# Preguntas frecuentes (FAQ)

Respuestas rápidas a las dudas más comunes sobre UPR Proxy en Android.
Para los pasos de instalación, consulta [Instalación y uso](INSTALL.md).

## Uso diario

### ¿Qué necesito para usar UPR Proxy?

Android **8.0 o superior**, una cuenta de la UPR y conexión a la WiFi de la
universidad. La app no funciona en datos móviles, iOS, Windows, macOS, Linux
ni Android TV.

### ¿Tengo que configurar el proxy a mano?

No. La app crea una **VPN local** que envía el tráfico del teléfono al proxy de
la UPR con tu usuario y contraseña. No toques los ajustes de proxy de la WiFi.

### ¿Funciona con datos móviles o con otra WiFi?

No. La VPN solo se activa con la WiFi de la UPR. Si se pierde esa WiFi o la red
cambia, la VPN se detiene para no gastar datos móviles sin avisar. Vuelve a
conectarte a la WiFi de la UPR y pulsa **Conectar**.

### ¿Qué hago si aparece «No se pudo verificar el proxy»?

Comprueba que estás en la WiFi de la UPR, revisa tu usuario y contraseña, y
pulsa **Probar conexión**. Si sigue fallando, el detalle técnico queda en
**Logs**; en pantalla solo se muestran pasos útiles.

### Dice «Conectado», pero no navega

Pon el proxy de la WiFi en **Ninguno** y vuelve a conectar. Si el problema
sigue, usa **Probar conexión** y revisa los logs.

### ¿Por qué no carga la intranet de la UPR con la VPN activa?

Actualiza a **2.1.1 o superior**. El tráfico a `*.upr.edu.cu` y a los rangos
IPv4 privados sale directo por la WiFi; el resto usa el proxy.

### ¿Por qué se corta la conexión en segundo plano?

Algunos fabricantes suspenden apps en segundo plano aunque la VPN esté activa.
Abre **Acerca de → Ahorro de batería** y sigue los pasos para tu fabricante
(Samsung, Xiaomi, Huawei, OnePlus, OPPO, vivo, Motorola u otro Android).

### ¿Cómo desconecto?

Pulsa **Desconectar** en la pantalla principal, usa la notificación de la VPN o
el mosaico rápido de UPR Proxy. La desconexión puede tardar hasta 6 s. Si la VPN
sigue activa, reinicia el teléfono.

## Cuenta, privacidad y seguridad

### ¿Dónde se guardan mi usuario y contraseña?

En el teléfono, cifrados con **AES-256-GCM** y una clave de **Android
Keystore**. Las copias de seguridad están desactivadas y la app no tiene
autocompletado.

### ¿La app envía mis datos a terceros?

No. No hay analíticas ni rastreadores. Tus credenciales solo se envían al proxy
y al portal de la UPR para autenticarte. Las actualizaciones se consultan en
GitHub; las credenciales del proxy nunca se envían a GitHub.

### ¿Cómo reporto una vulnerabilidad?

No abras un issue público. Sigue los canales privados de
[SECURITY.md](../SECURITY.md).

## Instalación y actualizaciones

### ¿Por qué Play Protect muestra un aviso?

Es normal en apps distribuidas fuera de Play Store. En **Acerca de → Guía de
Play Protect** tienes los pasos, igual que en [INSTALACIÓN](INSTALL.md#2-gu%C3%ADa-de-play-protect).

### ¿Qué APK debo descargar?

`UPRProxy-<versión>.apk` es la instalación normal. `UPRProxy-key8e637c7c.apk`
es solo para equipos que tengan instalada la variante antigua con esa firma. El
actualizador interno elige el archivo correcto automáticamente.

### ¿Cómo se actualiza la app?

Al abrirla se consulta un manifiesto firmado con **Ed25519**. Si hay una
versión nueva, la app avisa y, antes de instalar, verifica el tamaño, el
SHA-256, el `versionCode` y la firma del APK. También puedes buscar
actualizaciones en **Acerca de → Buscar actualizaciones**.

Si instalas una versión desde GitHub manualmente, la app seguirá avisando de
las actualizaciones posteriores. Más detalles en
[Actualizaciones firmadas](ACTUALIZACIONES.md).

### Aparece «App no instalada»

La versión instalada tiene una firma distinta o es más antigua. Desinstala la
versión anterior e instala el APK correspondiente a tu firma.

### ¿Qué es el modo desarrollador?

Toca 7 veces la versión en **Acerca de** para activarlo. Muestra estado en
vivo, servidor de prueba, diagnóstico, logs y mantenimiento local. El servidor
de prueba sobrescribe el servidor y el puerto normales; cámbialo solo si sabes
lo que haces.

## Diagnóstico y soporte

### ¿Cómo exporto un diagnóstico?

Activa el modo desarrollador, abre **Menú de desarrollador → Reporte de
diagnóstico** y elige copiar o compartir el archivo `.txt`. El reporte está
sanitizado.

### ¿Qué incluye el reporte de diagnóstico?

Versión, modelo del dispositivo, tipo de red, configuración del servidor y las
últimas líneas de log ya redactadas. **No incluye** usuario, contraseña, SSID,
IP local ni DNS. Aun así, revisa el archivo antes de compartirlo.

### ¿Dónde veo los errores técnicos?

En **Menú de desarrollador → Logs en vivo**. Los mensajes se redactan antes de
llegar a Logcat y al búfer de la app. La copia al portapapeles se limpia a los
60 s.

### ¿Funciona en Android 14 y 15?

Sí. La app compila y apunta a **Android 14 (API 34)**; en Android 14 usa
`foregroundServiceType="specialUse"` para la VPN. Android 15 se soporta con
`targetSdk 34`; la verificación manual en dispositivos reales Android 14 y 15
conectados a la WiFi de la UPR está pendiente.

### ¿Dónde pido ayuda?

Abre un [issue](https://github.com/storm2801/upr-proxy/issues/new/choose) con
la versión, el modelo del dispositivo, los pasos y el diagnóstico sanitizado.
No incluyas credenciales ni datos personales.
